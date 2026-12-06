package com.atoncode.app.core.ai

import com.atoncode.app.core.database.ProviderEntity
import com.atoncode.app.domain.model.ApiProtocol
import com.atoncode.app.domain.model.ConnectionStatus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

class AnthropicAdapter(
    private val httpClient: StreamingHttpClient
) : AiProviderAdapter {

    private val json = Json { ignoreUnknownKeys = true }

    override val supportedProtocols: List<ApiProtocol> = listOf(ApiProtocol.ANTHROPIC_MESSAGES)

    override fun capabilities(provider: ProviderEntity): ProviderCapabilities {
        val preset = ProviderCatalog.findPreset(provider.id)
        return ProviderCapabilities(
            supportsText = true,
            supportsStreaming = provider.supportsStreaming,
            supportsImageInput = true,
            supportsToolCalling = provider.supportsToolCalling,
            supportsStructuredOutput = null,
            supportsModelDiscovery = provider.supportsModelDiscovery,
            notes = provider.capabilitiesNotes.ifBlank { preset?.capabilitiesNotes.orEmpty() }
        )
    }

    private fun buildHeaders(provider: ProviderEntity, apiKey: String?): Map<String, String> {
        val headers = linkedMapOf("anthropic-version" to "2023-06-01")
        if (!apiKey.isNullOrBlank()) {
            headers["x-api-key"] = apiKey.trim()
        }
        ProviderValidator.parseCustomHeaders(provider.customHeadersJson).getOrNull()?.let {
            headers.putAll(it)
        }
        return headers
    }

    private fun apiUrl(baseUrl: String, pathSuffix: String): String {
        val normalized = baseUrl.trim().trimEnd('/')
        return if (normalized.endsWith("/v1")) "$normalized$pathSuffix" else "$normalized/v1$pathSuffix"
    }

    override suspend fun testConnection(
        provider: ProviderEntity,
        apiKey: String?
    ): ProviderConnectionResult {
        val endpointCheck = ProviderValidator.validateEndpoint(provider.baseUrl, provider.allowInsecureHttp)
        if (!endpointCheck.isValid) {
            val err = ProviderError(ProviderErrorType.ENDPOINT_ERROR, endpointCheck.errorMessage ?: "Invalid endpoint")
            return ProviderConnectionResult(ConnectionStatus.ENDPOINT_ERROR, err.message, err)
        }
        if (!provider.isCustom && apiKey.isNullOrBlank()) {
            val err = ProviderError(ProviderErrorType.INVALID_API_KEY, "Add an enabled Anthropic API key first.")
            return ProviderConnectionResult(ConnectionStatus.UNCONFIGURED, err.message, err)
        }

        val headers = buildHeaders(provider, apiKey)
        val start = System.currentTimeMillis()
        val resp = httpClient.get(apiUrl(endpointCheck.normalizedUrl, "/models"), headers).getOrElse {
            val err = ProviderErrorClassifier.classifyThrowable(it)
            return ProviderConnectionResult(err.type.connectionStatus, err.message, err)
        }
        val latency = System.currentTimeMillis() - start

        if (resp.isSuccessful) {
            val models = parseModelsResponse(resp.body).getOrElse {
                val err = ProviderError(ProviderErrorType.MALFORMED_JSON, "Connected, but /v1/models JSON could not be parsed.")
                return ProviderConnectionResult(ConnectionStatus.ENDPOINT_ERROR, err.message, err, latencyMs = latency)
            }
            return ProviderConnectionResult(
                status = ConnectionStatus.CONNECTED,
                message = "Connected (${models.size} Anthropic model${if (models.size == 1) "" else "s"} available, ${latency}ms)",
                discoveredModelsCount = models.size,
                latencyMs = latency,
                detectedCapabilities = capabilities(provider)
            )
        }

        if (resp.code == 404 && provider.isCustom) {
            val probeModel = provider.customModelId.ifBlank { provider.defaultModelId }
            if (probeModel.isNotBlank()) {
                val probe = completeChat(
                    provider,
                    apiKey,
                    ChatCompletionRequest(probeModel, listOf(ProviderChatMessage("user", "ping")), stream = false, maxTokens = 1)
                )
                return probe.fold(
                    onSuccess = {
                        ProviderConnectionResult(ConnectionStatus.CONNECTED, "Connected via /v1/messages (${latency}ms)", latencyMs = latency)
                    },
                    onFailure = { e ->
                        val pe = (e as? ProviderException)?.error ?: ProviderErrorClassifier.classifyThrowable(e)
                        ProviderConnectionResult(pe.type.connectionStatus, pe.message, pe, latencyMs = latency)
                    }
                )
            }
        }

        val err = ProviderErrorClassifier.classifyHttpError(resp.code, resp.body, resp.retryAfterHeader, isModelDiscoveryRequest = true)
        return ProviderConnectionResult(err.type.connectionStatus, err.message, err, latencyMs = latency)
    }

    override suspend fun discoverModels(
        provider: ProviderEntity,
        apiKey: String?
    ): Result<List<DiscoveredModel>> {
        val endpointCheck = ProviderValidator.validateEndpoint(provider.baseUrl, provider.allowInsecureHttp)
        if (!endpointCheck.isValid) {
            return Result.failure(ProviderException(ProviderError(ProviderErrorType.ENDPOINT_ERROR, endpointCheck.errorMessage ?: "Invalid endpoint")))
        }
        val resp = httpClient.get(apiUrl(endpointCheck.normalizedUrl, "/models"), buildHeaders(provider, apiKey)).getOrElse {
            return Result.failure(ProviderException(ProviderErrorClassifier.classifyThrowable(it)))
        }
        if (!resp.isSuccessful) {
            return Result.failure(ProviderException(ProviderErrorClassifier.classifyHttpError(resp.code, resp.body, resp.retryAfterHeader, isModelDiscoveryRequest = true)))
        }
        return parseModelsResponse(resp.body)
    }

    fun parseModelsResponse(bodyText: String): Result<List<DiscoveredModel>> = runCatching {
        val root = json.decodeFromString(JsonObject.serializer(), bodyText)
        val arr = root["data"]?.jsonArray ?: JsonArray(emptyList())
        arr.mapNotNull { el ->
            val obj = el as? JsonObject ?: return@mapNotNull null
            val id = obj["id"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val display = obj["display_name"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: id
            val lowerId = id.lowercase()
            val supportsVision = lowerId.contains("claude-3") ||
                lowerId.contains("claude-sonnet-4") ||
                lowerId.contains("claude-opus-4") ||
                lowerId.contains("claude-haiku-4")
            DiscoveredModel(
                modelId = id,
                displayName = display,
                supportsText = true,
                supportsStreaming = true,
                supportsImageInput = supportsVision,
                supportsToolCalling = true
            )
        }.sortedBy { it.modelId.lowercase() }
    }.recoverCatching {
        throw ProviderException(
            ProviderError(
                ProviderErrorType.MALFORMED_JSON,
                ProviderErrorClassifier.sanitizeThrowableMessage(it, "Malformed Anthropic models response.")
            )
        )
    }

    override suspend fun completeChat(
        provider: ProviderEntity,
        apiKey: String?,
        request: ChatCompletionRequest
    ): Result<ChatStreamEvent.Completed> {
        val endpointCheck = ProviderValidator.validateEndpoint(provider.baseUrl, provider.allowInsecureHttp)
        if (!endpointCheck.isValid) {
            return Result.failure(ProviderException(ProviderError(ProviderErrorType.ENDPOINT_ERROR, endpointCheck.errorMessage ?: "Invalid endpoint")))
        }
        val resp = httpClient.postJson(
            url = apiUrl(endpointCheck.normalizedUrl, "/messages"),
            jsonBody = buildMessagesBody(provider, request, stream = false),
            headers = buildHeaders(provider, apiKey)
        ).getOrElse {
            return Result.failure(ProviderException(ProviderErrorClassifier.classifyThrowable(it)))
        }
        if (!resp.isSuccessful) {
            return Result.failure(ProviderException(ProviderErrorClassifier.classifyHttpError(resp.code, resp.body, resp.retryAfterHeader)))
        }
        return parseMessageCompletion(provider.id, request.modelId, resp.body)
    }

    override fun streamChat(
        provider: ProviderEntity,
        apiKey: String?,
        request: ChatCompletionRequest
    ): Flow<ChatStreamEvent> = flow {
        if (!provider.supportsStreaming || !request.stream) {
            completeChat(provider, apiKey, request.copy(stream = false)).fold(
                onSuccess = { c ->
                    if (c.fullText.isNotEmpty()) emit(ChatStreamEvent.TextDelta(c.fullText))
                    c.usage?.let { emit(ChatStreamEvent.Usage(it)) }
                    emit(c)
                },
                onFailure = { e ->
                    val pe = (e as? ProviderException)?.error ?: ProviderErrorClassifier.classifyThrowable(e)
                    emit(ChatStreamEvent.Error(pe))
                }
            )
            return@flow
        }

        val endpointCheck = ProviderValidator.validateEndpoint(provider.baseUrl, provider.allowInsecureHttp)
        if (!endpointCheck.isValid) {
            emit(ChatStreamEvent.Error(ProviderError(ProviderErrorType.ENDPOINT_ERROR, endpointCheck.errorMessage ?: "Invalid endpoint")))
            return@flow
        }

        val textSb = StringBuilder()
        var inputTokens = 0
        var outputTokens = 0
        var stopReason: String? = null
        val toolCalls = linkedMapOf<Int, Triple<String, String, StringBuilder>>()
        var emittedFailure = false
        var validFrames = 0
        var malformedFrames = 0

        httpClient.streamSse(
            url = apiUrl(endpointCheck.normalizedUrl, "/messages"),
            jsonBody = buildMessagesBody(provider, request, stream = true),
            headers = buildHeaders(provider, apiKey)
        ).collect { ev ->
            when (ev) {
                is StreamLineEvent.Failure -> {
                    emittedFailure = true
                    emit(ChatStreamEvent.Error(ev.error))
                }
                is StreamLineEvent.Sse -> {
                    val root = runCatching { json.decodeFromString(JsonObject.serializer(), ev.frame.data) }.getOrNull()
                    if (root == null) {
                        malformedFrames++
                        return@collect
                    }
                    validFrames++
                    val type = ev.frame.event ?: root["type"]?.jsonPrimitive?.contentOrNull.orEmpty()
                    when (type) {
                        "message_start" -> {
                            val usageObj = root["message"]?.let { it as? JsonObject }?.get("usage") as? JsonObject
                            inputTokens = usageObj?.get("input_tokens")?.jsonPrimitive?.intOrNull ?: 0
                        }
                        "content_block_start" -> {
                            val idx = root["index"]?.jsonPrimitive?.intOrNull ?: 0
                            val cb = root["content_block"] as? JsonObject
                            if (cb?.get("type")?.jsonPrimitive?.contentOrNull == "tool_use") {
                                val id = cb["id"]?.jsonPrimitive?.contentOrNull.orEmpty()
                                val name = cb["name"]?.jsonPrimitive?.contentOrNull.orEmpty()
                                toolCalls[idx] = Triple(id, name, StringBuilder())
                            }
                        }
                        "content_block_delta" -> {
                            val idx = root["index"]?.jsonPrimitive?.intOrNull ?: 0
                            val delta = root["delta"] as? JsonObject ?: return@collect
                            when (delta["type"]?.jsonPrimitive?.contentOrNull) {
                                "text_delta" -> {
                                    delta["text"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotEmpty() }?.let { chunk ->
                                        textSb.append(chunk)
                                        emit(ChatStreamEvent.TextDelta(chunk))
                                    }
                                }
                                "thinking_delta" -> {
                                    delta["thinking"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotEmpty() }?.let {
                                        emit(ChatStreamEvent.ReasoningDelta(it))
                                    }
                                }
                                "input_json_delta" -> {
                                    val partial = delta["partial_json"]?.jsonPrimitive?.contentOrNull.orEmpty()
                                    val builder = toolCalls[idx]
                                    if (builder != null && partial.isNotEmpty()) {
                                        builder.third.append(partial)
                                        emit(ChatStreamEvent.ToolCallDelta(idx, builder.first, builder.second, partial))
                                    }
                                }
                            }
                        }
                        "message_delta" -> {
                            val delta = root["delta"] as? JsonObject
                            stopReason = delta?.get("stop_reason")?.jsonPrimitive?.contentOrNull ?: stopReason
                            val usageObj = root["usage"] as? JsonObject
                            usageObj?.get("output_tokens")?.jsonPrimitive?.intOrNull?.let { outputTokens = it }
                        }
                        "error" -> {
                            val errObj = root["error"] as? JsonObject
                            val msg = errObj?.get("message")?.jsonPrimitive?.contentOrNull ?: "Anthropic stream error"
                            emittedFailure = true
                            emit(ChatStreamEvent.Error(ProviderError(ProviderErrorType.SERVER_ERROR, msg)))
                        }
                    }
                }
                is StreamLineEvent.Ndjson -> Unit
                StreamLineEvent.Completed -> {
                    if (!emittedFailure) {
                        if (validFrames == 0 && malformedFrames > 0) {
                            emit(ChatStreamEvent.Error(ProviderError(ProviderErrorType.MALFORMED_JSON, "Anthropic returned malformed streaming data.")))
                        } else {
                            val usage = if (inputTokens > 0 || outputTokens > 0) {
                                TokenUsage(inputTokens, outputTokens, inputTokens + outputTokens, request.modelId, provider.id).also {
                                    emit(ChatStreamEvent.Usage(it))
                                }
                            } else null
                            val calls = toolCalls.values.map {
                                ProviderToolCall(it.first, it.second, it.third.toString().ifBlank { "{}" })
                            }
                            emit(ChatStreamEvent.Completed(textSb.toString(), calls, usage, stopReason))
                        }
                    }
                }
            }
        }
    }

    /**
     * Extended thinking (`thinking` request field) is only supported on Claude 3.7+ / Claude 4+ models.
     * Sending it to older models (e.g. `claude-3-5-sonnet`) makes the API return HTTP 400.
     */
    private fun supportsExtendedThinking(modelId: String): Boolean {
        val id = modelId.lowercase()
        return id.contains("claude-3-7") ||
            id.contains("claude-sonnet-4") ||
            id.contains("claude-opus-4") ||
            id.contains("claude-haiku-4") ||
            id.contains("claude-4") ||
            id.contains("claude-sonnet-4-5") ||
            id.contains("claude-opus-4-5") ||
            id.contains("claude-haiku-4-5")
    }

    private fun buildMessagesBody(
        provider: ProviderEntity,
        request: ChatCompletionRequest,
        stream: Boolean
    ): String = buildJsonObject {
        put("model", request.modelId)
        // Extended thinking is only accepted by newer Claude models; older ones reject the field.
        val thinkingBudget = request.thinkingBudgetTokens.takeIf { supportsExtendedThinking(request.modelId) }
        // Anthropic rejects thinking requests whose max_tokens <= budget_tokens, so keep headroom.
        val requestedMax = request.maxTokens ?: 4096
        put(
            "max_tokens",
            if (thinkingBudget != null) maxOf(requestedMax, thinkingBudget + 1024) else requestedMax
        )
        put("stream", stream)
        if (!request.systemPrompt.isNullOrBlank()) {
            put("system", request.systemPrompt)
        }
        if (thinkingBudget != null) {
            // Extended thinking requires temperature to stay unset (or 1.0).
            put("thinking", buildJsonObject {
                put("type", "enabled")
                put("budget_tokens", thinkingBudget)
            })
        }
        if (thinkingBudget == null) request.temperature?.let { put("temperature", it) }
        put("messages", buildJsonArray {
            request.messages.filter { it.role != "system" }.forEach { msg ->
                when {
                    msg.role == "tool" -> {
                        add(buildJsonObject {
                            put("role", "user")
                            put("content", buildJsonArray {
                                add(buildJsonObject {
                                    put("type", "tool_result")
                                    put("tool_use_id", msg.toolCallId ?: "")
                                    put("content", msg.content)
                                })
                            })
                        })
                    }
                    msg.role == "assistant" && msg.toolCalls.isNotEmpty() -> {
                        add(buildJsonObject {
                            put("role", "assistant")
                            put("content", buildJsonArray {
                                if (msg.content.isNotBlank()) {
                                    add(buildJsonObject {
                                        put("type", "text")
                                        put("text", msg.content)
                                    })
                                }
                                msg.toolCalls.forEach { tc ->
                                    val inputObj = runCatching {
                                        json.decodeFromString(JsonObject.serializer(), tc.argumentsJson.ifBlank { "{}" })
                                    }.getOrElse { buildJsonObject {} }
                                    add(buildJsonObject {
                                        put("type", "tool_use")
                                        put("id", tc.id)
                                        put("name", tc.name)
                                        put("input", inputObj)
                                    })
                                }
                            })
                        })
                    }
                    else -> {
                        add(buildJsonObject {
                            put("role", msg.role)
                            if (msg.attachments.isEmpty()) {
                                put("content", msg.content)
                            } else {
                                put("content", buildJsonArray {
                                    msg.attachments.forEach { att ->
                                        add(buildJsonObject {
                                            put("type", "image")
                                            put("source", buildJsonObject {
                                                put("type", "base64")
                                                put("media_type", att.mimeType)
                                                put("data", att.base64Data)
                                            })
                                        })
                                    }
                                    if (msg.content.isNotBlank()) {
                                        add(buildJsonObject {
                                            put("type", "text")
                                            put("text", msg.content)
                                        })
                                    }
                                })
                            }
                        })
                    }
                }
            }
        })
        if (request.tools.isNotEmpty() && provider.supportsToolCalling) {
            put("tools", buildJsonArray {
                request.tools.forEach { tool ->
                    add(buildJsonObject {
                        put("name", tool.name)
                        put("description", tool.description)
                        put("input_schema", tool.parametersSchema)
                    })
                }
            })
        }
    }.toString()

    fun parseMessageCompletion(providerId: String, modelId: String, bodyText: String): Result<ChatStreamEvent.Completed> = runCatching {
        val root = json.decodeFromString(JsonObject.serializer(), bodyText)
        val contents = root["content"]?.jsonArray ?: JsonArray(emptyList())
        val sb = StringBuilder()
        val calls = mutableListOf<ProviderToolCall>()
        contents.forEach { el ->
            val block = el as? JsonObject ?: return@forEach
            when (block["type"]?.jsonPrimitive?.contentOrNull) {
                "text" -> block["text"]?.jsonPrimitive?.contentOrNull?.let { sb.append(it) }
                "tool_use" -> calls.add(
                    ProviderToolCall(
                        id = block["id"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                        name = block["name"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                        argumentsJson = block["input"]?.toString() ?: "{}"
                    )
                )
            }
        }
        val usageObj = root["usage"] as? JsonObject
        val usage = usageObj?.let {
            val inp = it["input_tokens"]?.jsonPrimitive?.intOrNull ?: 0
            val out = it["output_tokens"]?.jsonPrimitive?.intOrNull ?: 0
            TokenUsage(inp, out, inp + out, modelId, providerId)
        }
        ChatStreamEvent.Completed(
            fullText = sb.toString(),
            toolCalls = calls,
            usage = usage,
            finishReason = root["stop_reason"]?.jsonPrimitive?.contentOrNull
        )
    }.recoverCatching {
        throw ProviderException(
            ProviderError(
                ProviderErrorType.MALFORMED_JSON,
                ProviderErrorClassifier.sanitizeThrowableMessage(it, "Malformed Anthropic response JSON.")
            )
        )
    }
}
{­r‡^