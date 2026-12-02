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

class OllamaAdapter(
    private val httpClient: StreamingHttpClient
) : AiProviderAdapter {

    private val json = Json { ignoreUnknownKeys = true }

    override val supportedProtocols: List<ApiProtocol> = listOf(ApiProtocol.OLLAMA_LOCAL)

    override fun capabilities(provider: ProviderEntity): ProviderCapabilities {
        return ProviderCapabilities(
            supportsText = true,
            supportsStreaming = provider.supportsStreaming,
            supportsImageInput = null,
            supportsToolCalling = provider.supportsToolCalling,
            supportsStructuredOutput = true,
            supportsModelDiscovery = true,
            notes = provider.capabilitiesNotes.ifBlank { ProviderCatalog.findPreset("ollama")?.capabilitiesNotes.orEmpty() }
        )
    }

    private fun buildHeaders(provider: ProviderEntity, apiKey: String?): Map<String, String> {
        val headers = linkedMapOf<String, String>()
        if (!apiKey.isNullOrBlank()) {
            headers["Authorization"] = "Bearer ${apiKey.trim()}"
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
        val endpointCheck = ProviderValidator.validateEndpoint(provider.baseUrl, allowInsecureHttpForRemote = provider.allowInsecureHttp)
        if (!endpointCheck.isValid) {
            val err = ProviderError(ProviderErrorType.ENDPOINT_ERROR, endpointCheck.errorMessage ?: "Invalid Ollama URL")
            return ProviderConnectionResult(ConnectionStatus.ENDPOINT_ERROR, err.message, err)
        }
        val start = System.currentTimeMillis()
        val resp = httpClient.get("${endpointCheck.normalizedUrl}/api/tags", buildHeaders(provider, apiKey)).getOrElse {
            val err = ProviderErrorClassifier.classifyThrowable(it)
            return ProviderConnectionResult(err.type.connectionStatus, err.message, err)
        }
        val latency = System.currentTimeMillis() - start
        if (!resp.isSuccessful) {
            val err = ProviderErrorClassifier.classifyHttpError(resp.code, resp.body, resp.retryAfterHeader, isModelDiscoveryRequest = true)
            return ProviderConnectionResult(err.type.connectionStatus, err.message, err, latencyMs = latency)
        }
        val models = parseTagsResponse(resp.body).getOrElse {
            val err = ProviderError(ProviderErrorType.MALFORMED_JSON, "Connected to Ollama, but /api/tags JSON was invalid.")
            return ProviderConnectionResult(ConnectionStatus.ENDPOINT_ERROR, err.message, err, latencyMs = latency)
        }
        return ProviderConnectionResult(
            status = ConnectionStatus.CONNECTED,
            message = "Connected to Ollama (${models.size} local model${if (models.size == 1) "" else "s"}, ${latency}ms)",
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
        val resp = httpClient.get("${endpointCheck.normalizedUrl}/api/tags", buildHeaders(provider, apiKey)).getOrElse {
            return Result.failure(ProviderException(ProviderErrorClassifier.classifyThrowable(it)))
        }
        if (!resp.isSuccessful) {
            return Result.failure(ProviderException(ProviderErrorClassifier.classifyHttpError(resp.code, resp.body, resp.retryAfterHeader, isModelDiscoveryRequest = true)))
        }
        return parseTagsResponse(resp.body)
    }

    fun parseTagsResponse(bodyText: String): Result<List<DiscoveredModel>> = runCatching {
        val root = json.decodeFromString(JsonObject.serializer(), bodyText)
        val arr = root["models"]?.jsonArray ?: JsonArray(emptyList())
        arr.mapNotNull { el ->
            val obj = el as? JsonObject ?: return@mapNotNull null
            val name = obj["name"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            DiscoveredModel(
                modelId = name,
                displayName = name,
                supportsText = true,
                supportsStreaming = true
            )
        }.sortedBy { it.modelId.lowercase() }
    }.recoverCatching {
        throw ProviderException(
            ProviderError(
                ProviderErrorType.MALFORMED_JSON,
                ProviderErrorClassifier.sanitizeThrowableMessage(it, "Malformed Ollama tags response.")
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
            url = "${endpointCheck.normalizedUrl}/api/chat",
            jsonBody = buildChatBody(provider, request, stream = false),
            headers = buildHeaders(provider, apiKey)
        ).getOrElse {
            return Result.failure(ProviderException(ProviderErrorClassifier.classifyThrowable(it)))
        }
        if (!resp.isSuccessful) {
            return Result.failure(ProviderException(ProviderErrorClassifier.classifyHttpError(resp.code, resp.body, resp.retryAfterHeader)))
        }
        return parseChatFrame(provider.id, request.modelId, resp.body)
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
        val textSb = StringBuilder()
        val calls = mutableListOf<ProviderToolCall>()
        var lastUsage: TokenUsage? = null
        var finishReason: String? = null
        var emittedFailure = false
        var validFrames = 0
        var malformedFrames = 0

        httpClient.streamNdjson(
            url = "${endpointCheck.normalizedUrl}/api/chat",
            jsonBody = buildChatBody(provider, request, stream = true),
            headers = buildHeaders(provider, apiKey)
        ).collect { ev ->
            when (ev) {
                is StreamLineEvent.Failure -> {
                    emittedFailure = true
                    emit(ChatStreamEvent.Error(ev.error))
                }
                is StreamLineEvent.Ndjson -> {
                    val root = runCatching { json.decodeFromString(JsonObject.serializer(), ev.line) }.getOrNull()
                    if (root == null) {
                        malformedFrames++
                        return@collect
                    }
                    validFrames++
                    root["error"]?.jsonPrimitive?.contentOrNull?.let { errMsg ->
                        emittedFailure = true
                        emit(ChatStreamEvent.Error(ProviderError(ProviderErrorType.SERVER_ERROR, errMsg)))
                        return@collect
                    }
                    val frame = parseChatFrame(provider.id, request.modelId, ev.line).getOrNull() ?: return@collect
                    if (frame.fullText.isNotEmpty()) {
                        textSb.append(frame.fullText)
                        emit(ChatStreamEvent.TextDelta(frame.fullText))
                    }
                    if (frame.toolCalls.isNotEmpty()) {
                        calls.addAll(frame.toolCalls)
                        frame.toolCalls.forEachIndexed { idx, tc ->
                            emit(ChatStreamEvent.ToolCallDelta(idx, tc.id, tc.name, tc.argumentsJson))
                        }
                    }
                    frame.usage?.let {
                        lastUsage = it
                        emit(ChatStreamEvent.Usage(it))
                    }
                    finishReason = frame.finishReason ?: finishReason
                }
                is StreamLineEvent.Sse -> Unit
                StreamLineEvent.Completed -> {
                    if (!emittedFailure) {
                        if (validFrames == 0 && malformedFrames > 0) {
                            emit(ChatStreamEvent.Error(ProviderError(ProviderErrorType.MALFORMED_JSON, "Ollama returned malformed streaming JSON.")))
                        } else {
                            emit(ChatStreamEvent.Completed(textSb.toString(), calls, lastUsage, finishReason))
                        }
                    }
                }
            }
        }
    }

    private fun buildChatBody(provider: ProviderEntity, request: ChatCompletionRequest, stream: Boolean): String =
        buildJsonObject {
            put("model", request.modelId)
            put("stream", stream)
            put("messages", buildJsonArray {
                if (!request.systemPrompt.isNullOrBlank()) {
                    add(buildJsonObject {
                        put("role", "system")
                        put("content", request.systemPrompt)
                    })
                }
                request.messages.forEach { msg ->
                    add(buildJsonObject {
                        put("role", msg.role)
                        put("content", msg.content)
                        if (msg.role == "assistant" && msg.toolCalls.isNotEmpty()) {
                            put("tool_calls", buildJsonArray {
                                msg.toolCalls.forEach { tc ->
                                    val argsObj = runCatching {
                                        json.decodeFromString(JsonObject.serializer(), tc.argumentsJson.ifBlank { "{}" })
                                    }.getOrElse { buildJsonObject {} }
                                    add(buildJsonObject {
                                        put("function", buildJsonObject {
                                            put("name", tc.name)
                                            put("arguments", argsObj)
                                        })
                                    })
                                }
                            })
                        }
                        if (msg.attachments.isNotEmpty()) {
                            put("images", buildJsonArray {
                                msg.attachments.forEach { att -> add(kotlinx.serialization.json.JsonPrimitive(att.base64Data)) }
                            })
                        }
                    })
                }
            })
            if (request.tools.isNotEmpty() && provider.supportsToolCalling) {
                put("tools", buildJsonArray {
                    request.tools.forEach { tool ->
                        add(buildJsonObject {
                            put("type", "function")
                            put("function", buildJsonObject {
                                put("name", tool.name)
                                put("description", tool.description)
                                put("parameters", tool.parametersSchema)
                            })
                        })
                    }
                })
            }
        }.toString()

    fun parseChatFrame(providerId: String, modelId: String, bodyText: String): Result<ChatStreamEvent.Completed> = runCatching {
        val root = json.decodeFromString(JsonObject.serializer(), bodyText)
        val msg = root["message"] as? JsonObject
        val text = msg?.get("content")?.jsonPrimitive?.contentOrNull.orEmpty()
        val calls = (msg?.get("tool_calls") as? JsonArray)?.mapIndexedNotNull { idx, el ->
            val obj = el as? JsonObject ?: return@mapIndexedNotNull null
            val fn = obj["function"] as? JsonObject ?: return@mapIndexedNotNull null
            ProviderToolCall(
                id = "ollama_call_$idx",
                name = fn["name"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                argumentsJson = fn["arguments"]?.toString() ?: "{}"
            )
        }.orEmpty()
        val promptTokens = root["prompt_eval_count"]?.jsonPrimitive?.intOrNull
        val evalTokens = root["eval_count"]?.jsonPrimitive?.intOrNull
        val usage = if (promptTokens != null || evalTokens != null) {
            val inp = promptTokens ?: 0
            val out = evalTokens ?: 0
            TokenUsage(inp, out, inp + out, modelId, providerId)
        } else null
        val done = root["done"]?.jsonPrimitive?.contentOrNull == "true"
        ChatStreamEvent.Completed(
            fullText = text,
            toolCalls = calls,
            usage = usage,
            finishReason = if (done) root["done_reason"]?.jsonPrimitive?.contentOrNull ?: "stop" else null
        )
    }.recoverCatching {
        throw ProviderException(
            ProviderError(
                ProviderErrorType.MALFORMED_JSON,
                ProviderErrorClassifier.sanitizeThrowableMessage(it, "Malformed Ollama JSON.")
            )
        )
    }
}
