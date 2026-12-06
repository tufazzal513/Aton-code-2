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
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

class GeminiAdapter(
    private val httpClient: StreamingHttpClient
) : AiProviderAdapter {

    private val json = Json { ignoreUnknownKeys = true }

    override val supportedProtocols: List<ApiProtocol> = listOf(ApiProtocol.GOOGLE_GEMINI)

    override fun capabilities(provider: ProviderEntity): ProviderCapabilities {
        val preset = ProviderCatalog.findPreset(provider.id)
        return ProviderCapabilities(
            supportsText = true,
            supportsStreaming = provider.supportsStreaming,
            supportsImageInput = true,
            supportsToolCalling = provider.supportsToolCalling,
            supportsStructuredOutput = true,
            supportsModelDiscovery = true,
            notes = provider.capabilitiesNotes.ifBlank { preset?.capabilitiesNotes.orEmpty() }
        )
    }

    private fun buildHeaders(provider: ProviderEntity, apiKey: String?): Map<String, String> {
        val headers = linkedMapOf<String, String>()
        if (!apiKey.isNullOrBlank()) {
            headers["x-goog-api-key"] = apiKey.trim()
        }
        ProviderValidator.parseCustomHeaders(provider.customHeadersJson).getOrNull()?.let {
            headers.putAll(it)
        }
        return headers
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
        if (apiKey.isNullOrBlank()) {
            val err = ProviderError(ProviderErrorType.INVALID_API_KEY, "Add a Google Gemini API key first.")
            return ProviderConnectionResult(ConnectionStatus.UNCONFIGURED, err.message, err)
        }

        val start = System.currentTimeMillis()
        val resp = httpClient.get(
            url = "${endpointCheck.normalizedUrl}/v1beta/models",
            headers = buildHeaders(provider, apiKey)
        ).getOrElse {
            val err = ProviderErrorClassifier.classifyThrowable(it)
            return ProviderConnectionResult(err.type.connectionStatus, err.message, err)
        }
        val latency = System.currentTimeMillis() - start
        if (!resp.isSuccessful) {
            val err = ProviderErrorClassifier.classifyHttpError(resp.code, resp.body, resp.retryAfterHeader, isModelDiscoveryRequest = true)
            return ProviderConnectionResult(err.type.connectionStatus, err.message, err, latencyMs = latency)
        }
        val models = parseModelsResponse(resp.body).getOrElse {
            val err = ProviderError(ProviderErrorType.MALFORMED_JSON, "Connected, but Gemini models JSON could not be parsed.")
            return ProviderConnectionResult(ConnectionStatus.ENDPOINT_ERROR, err.message, err, latencyMs = latency)
        }
        return ProviderConnectionResult(
            status = ConnectionStatus.CONNECTED,
            message = "Connected (${models.size} Gemini model${if (models.size == 1) "" else "s"} discovered, ${latency}ms)",
            discoveredModelsCount = models.size,
            latencyMs = latency,
            detectedCapabilities = capabilities(provider)
        )
    }

    override suspend fun discoverModels(
        provider: ProviderEntity,
        apiKey: String?
    ): Result<List<DiscoveredModel>> {
        val endpointCheck = ProviderValidator.validateEndpoint(provider.baseUrl, provider.allowInsecureHttp)
        if (!endpointCheck.isValid) {
            return Result.failure(ProviderException(ProviderError(ProviderErrorType.ENDPOINT_ERROR, endpointCheck.errorMessage ?: "Invalid endpoint")))
        }
        val resp = httpClient.get("${endpointCheck.normalizedUrl}/v1beta/models", buildHeaders(provider, apiKey)).getOrElse {
            return Result.failure(ProviderException(ProviderErrorClassifier.classifyThrowable(it)))
        }
        if (!resp.isSuccessful) {
            return Result.failure(ProviderException(ProviderErrorClassifier.classifyHttpError(resp.code, resp.body, resp.retryAfterHeader, isModelDiscoveryRequest = true)))
        }
        return parseModelsResponse(resp.body)
    }

    fun parseModelsResponse(bodyText: String): Result<List<DiscoveredModel>> = runCatching {
        val root = json.decodeFromString(JsonObject.serializer(), bodyText)
        val arr = root["models"]?.jsonArray ?: JsonArray(emptyList())
        arr.mapNotNull { el ->
            val obj = el as? JsonObject ?: return@mapNotNull null
            val rawName = obj["name"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val modelId = rawName.removePrefix("models/")
            val methods = (obj["supportedGenerationMethods"] as? JsonArray)
                ?.mapNotNull { it.jsonPrimitive.contentOrNull }
                ?.toSet().orEmpty()
            if (methods.isNotEmpty() && "generateContent" !in methods) return@mapNotNull null
            val display = obj["displayName"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: modelId
            val ctx = obj["inputTokenLimit"]?.jsonPrimitive?.intOrNull
            DiscoveredModel(
                modelId = modelId,
                displayName = display,
                contextWindow = ctx,
                supportsText = true,
                supportsStreaming = "streamGenerateContent" in methods || methods.isEmpty(),
                supportsImageInput = modelId.lowercase().contains("gemini"),
                supportsToolCalling = true,
                supportsStructuredOutput = true
            )
        }.sortedBy { it.modelId.lowercase() }
    }.recoverCatching {
        throw ProviderException(
            ProviderError(
                ProviderErrorType.MALFORMED_JSON,
                ProviderErrorClassifier.sanitizeThrowableMessage(it, "Malformed Gemini models response.")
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
        val cleanModel = request.modelId.removePrefix("models/")
        val url = "${endpointCheck.normalizedUrl}/v1beta/models/$cleanModel:generateContent"
        val resp = httpClient.postJson(url, buildGenerateBody(provider, request), buildHeaders(provider, apiKey)).getOrElse {
            return Result.failure(ProviderException(ProviderErrorClassifier.classifyThrowable(it)))
        }
        if (!resp.isSuccessful) {
            return Result.failure(ProviderException(ProviderErrorClassifier.classifyHttpError(resp.code, resp.body, resp.retryAfterHeader)))
        }
        return parseGenerateResponse(provider.id, cleanModel, resp.body)
    }

    override fun streamChat(
        provider: ProviderEntity,
        apiKey: String?,
        request: ChatCompletionRequest
    ): Flow<ChatStreamEvent> = flow {
        val endpointCheck = ProviderValidator.validateEndpoint(provider.baseUrl, provider.allowInsecureHttp)
        if (!endpointCheck.isValid) {
            emit(ChatStreamEvent.Error(ProviderError(ProviderErrorType.ENDPOINT_ERROR, endpointCheck.errorMessage ?: "Invalid endpoint")))
            return@flow
        }
        val cleanModel = request.modelId.removePrefix("models/")
        val url = "${endpointCheck.normalizedUrl}/v1beta/models/$cleanModel:streamGenerateContent?alt=sse"
        val textSb = StringBuilder()
        val calls = mutableListOf<ProviderToolCall>()
        var lastUsage: TokenUsage? = null
        var finishReason: String? = null
        var emittedFailure = false
        var validFrames = 0
        var malformedFrames = 0

        httpClient.streamSse(url, buildGenerateBody(provider, request), buildHeaders(provider, apiKey)).collect { ev ->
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
                    (root["error"] as? JsonObject)?.let { errObj ->
                        val msg = errObj["message"]?.jsonPrimitive?.contentOrNull ?: "Gemini stream error"
                        emittedFailure = true
                        emit(ChatStreamEvent.Error(ProviderError(ProviderErrorType.SERVER_ERROR, msg)))
                        return@collect
                    }
                    val parsed = parseGenerateResponse(provider.id, cleanModel, ev.frame.data).getOrNull() ?: return@collect
                    if (parsed.fullText.isNotEmpty()) {
                        textSb.append(parsed.fullText)
                        emit(ChatStreamEvent.TextDelta(parsed.fullText))
                    }
                    if (parsed.toolCalls.isNotEmpty()) {
                        calls.addAll(parsed.toolCalls)
                        parsed.toolCalls.forEachIndexed { idx, tc ->
                            emit(ChatStreamEvent.ToolCallDelta(idx, tc.id, tc.name, tc.argumentsJson))
                        }
                    }
                    parsed.usage?.let {
                        lastUsage = it
                        emit(ChatStreamEvent.Usage(it))
                    }
                    finishReason = parsed.finishReason ?: finishReason
                }
                is StreamLineEvent.Ndjson -> Unit
                StreamLineEvent.Completed -> {
                    if (!emittedFailure) {
                        if (validFrames == 0 && malformedFrames > 0) {
                            emit(ChatStreamEvent.Error(ProviderError(ProviderErrorType.MALFORMED_JSON, "Gemini returned malformed streaming data.")))
                        } else {
                            emit(ChatStreamEvent.Completed(textSb.toString(), calls, lastUsage, finishReason))
                        }
                    }
                }
            }
        }
    }

    private fun buildGenerateBody(provider: ProviderEntity, request: ChatCompletionRequest): String = buildJsonObject {
        if (!request.systemPrompt.isNullOrBlank()) {
            put("systemInstruction", buildJsonObject {
                put("parts", buildJsonArray {
                    add(buildJsonObject { put("text", request.systemPrompt) })
                })
            })
        }
        put("contents", buildJsonArray {
            request.messages.filter { it.role != "system" }.forEach { msg ->
                when {
                    msg.role == "tool" -> {
                        add(buildJsonObject {
                            put("role", "user")
                            put("parts", buildJsonArray {
                                add(buildJsonObject {
                                    put("functionResponse", buildJsonObject {
                                        put("name", msg.toolName ?: msg.toolCallId ?: "tool")
                                        put("response", buildJsonObject {
                                            put("result", msg.content)
                                        })
                                    })
                                })
                            })
                        })
                    }
                    msg.role == "assistant" && msg.toolCalls.isNotEmpty() -> {
                        add(buildJsonObject {
                            put("role", "model")
                            put("parts", buildJsonArray {
                                if (msg.content.isNotBlank()) {
                                    add(buildJsonObject { put("text", msg.content) })
                                }
                                msg.toolCalls.forEach { tc ->
                                    val argsObj = runCatching {
                                        json.decodeFromString(JsonObject.serializer(), tc.argumentsJson.ifBlank { "{}" })
                                    }.getOrElse { buildJsonObject {} }
                                    add(buildJsonObject {
                                        put("functionCall", buildJsonObject {
                                            put("name", tc.name)
                                            put("args", argsObj)
                                        })
                                    })
                                }
                            })
                        })
                    }
                    else -> {
                        val role = if (msg.role == "assistant") "model" else "user"
                        add(buildJsonObject {
                            put("role", role)
                            put("parts", buildJsonArray {
                                msg.attachments.forEach { att ->
                                    add(buildJsonObject {
                                        put("inlineData", buildJsonObject {
                                            put("mimeType", att.mimeType)
                                            put("data", att.base64Data)
                                        })
                                    })
                                }
                                if (msg.content.isNotBlank() || msg.attachments.isEmpty()) {
                                    add(buildJsonObject { put("text", msg.content) })
                                }
                            })
                        })
                    }
                }
            }
        })
        if (request.tools.isNotEmpty() && provider.supportsToolCalling) {
            put("tools", buildJsonArray {
                add(buildJsonObject {
                    put("functionDeclarations", buildJsonArray {
                        request.tools.forEach { tool ->
                            add(buildJsonObject {
                                put("name", tool.name)
                                put("description", tool.description)
                                put("parameters", tool.parametersSchema)
                            })
                        }
                    })
                })
            })
        }
        if (request.temperature != null || request.maxTokens != null || request.effectiveReasoningEffort != null) {
            put("generationConfig", buildJsonObject {
                request.temperature?.let { put("temperature", it) }
                request.maxTokens?.let { put("maxOutputTokens", it) }
                // thinkingConfig is a Gemini 2.5+ feature; older models reject the whole config.
                request.thinkingBudgetTokens?.takeIf { supportsThinking(request.modelId) }?.let { budget ->
                    put("thinkingConfig", buildJsonObject {
                        put("thinkingBudget", budget)
                        put("includeThoughts", true)
                    })
                }
            })
        }
    }.toString()

    /** `thinkingConfig` is only understood by Gemini 2.5 and newer. */
    private fun supportsThinking(modelId: String): Boolean =
        modelId.lowercase().let { it.contains("gemini-2.5") || it.contains("gemini-3") }

    fun parseGenerateResponse(providerId: String, modelId: String, bodyText: String): Result<ChatStreamEvent.Completed> = runCatching {
        val root = json.decodeFromString(JsonObject.serializer(), bodyText)
        val candidates = root["candidates"] as? JsonArray
        val first = candidates?.firstOrNull() as? JsonObject
        val content = first?.get("content") as? JsonObject
        val parts = content?.get("parts") as? JsonArray ?: JsonArray(emptyList())
        val sb = StringBuilder()
        val calls = mutableListOf<ProviderToolCall>()

        parts.forEachIndexed { idx, el ->
            val part = el as? JsonObject ?: return@forEachIndexed
            val isThought = part["thought"]?.jsonPrimitive?.contentOrNull?.toBooleanStrictOrNull()
                ?: (part["thought"]?.toString() == "true")
            if (isThought) return@forEachIndexed
            part["text"]?.jsonPrimitive?.contentOrNull?.let { sb.append(it) }
            (part["functionCall"] as? JsonObject)?.let { fc ->
                calls.add(
                    ProviderToolCall(
                        id = "gemini_call_$idx",
                        name = fc["name"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                        argumentsJson = fc["args"]?.toString() ?: "{}"
                    )
                )
            }
        }
        val usageObj = root["usageMetadata"] as? JsonObject
        val usage = usageObj?.let {
            val inp = it["promptTokenCount"]?.jsonPrimitive?.intOrNull ?: 0
            val out = it["candidatesTokenCount"]?.jsonPrimitive?.intOrNull ?: 0
            val total = it["totalTokenCount"]?.jsonPrimitive?.intOrNull ?: (inp + out)
            TokenUsage(inp, out, total, modelId, providerId)
        }
        ChatStreamEvent.Completed(
            fullText = sb.toString(),
            toolCalls = calls,
            usage = usage,
            finishReason = first?.get("finishReason")?.jsonPrimitive?.contentOrNull
        )
    }.recoverCatching {
        throw ProviderException(
            ProviderError(
                ProviderErrorType.MALFORMED_JSON,
                ProviderErrorClassifier.sanitizeThrowableMessage(it, "Malformed Gemini response JSON.")
            )
        )
    }
}
{­r‡^