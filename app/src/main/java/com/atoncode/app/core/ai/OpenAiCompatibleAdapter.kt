package com.atoncode.app.core.ai

import com.atoncode.app.core.database.ProviderEntity
import com.atoncode.app.domain.model.ApiProtocol
import com.atoncode.app.domain.model.ConnectionStatus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

class OpenAiCompatibleAdapter(
    private val httpClient: StreamingHttpClient
) : AiProviderAdapter {

    private val json = Json { ignoreUnknownKeys = true }

    override val supportedProtocols: List<ApiProtocol> = listOf(
        ApiProtocol.OPENAI_CHAT_COMPLETIONS,
        ApiProtocol.OPENAI_RESPONSES
    )

    override fun capabilities(provider: ProviderEntity): ProviderCapabilities {
        val preset = ProviderCatalog.findPreset(provider.id)
        return ProviderCapabilities(
            supportsText = true,
            supportsStreaming = provider.supportsStreaming,
            supportsImageInput = null,
            supportsToolCalling = provider.supportsToolCalling,
            supportsStructuredOutput = null,
            supportsModelDiscovery = provider.supportsModelDiscovery,
            notes = provider.capabilitiesNotes.ifBlank { preset?.capabilitiesNotes.orEmpty() }
        )
    }

    private fun buildHeaders(provider: ProviderEntity, apiKey: String?): Map<String, String> {
        val headers = linkedMapOf<String, String>()
        if (!apiKey.isNullOrBlank()) {
            headers["Authorization"] = "Bearer ${apiKey.trim()}"
        }
        if (provider.id == "openrouter") {
            headers["HTTP-Referer"] = "https://atoncode.app"
            headers["X-Title"] = "ATON CODE"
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
            return ProviderConnectionResult(
                status = ConnectionStatus.ENDPOINT_ERROR,
                message = endpointCheck.errorMessage ?: "Invalid endpoint URL",
                error = ProviderError(ProviderErrorType.ENDPOINT_ERROR, endpointCheck.errorMessage ?: "Invalid endpoint URL")
            )
        }
        val protocol = runCatching { ApiProtocol.valueOf(provider.protocol) }.getOrNull()
        if (protocol !in supportedProtocols) {
            val err = ProviderError(ProviderErrorType.UNSUPPORTED_PROTOCOL, "Protocol '${provider.protocol}' is not handled by OpenAI adapter.")
            return ProviderConnectionResult(ConnectionStatus.UNSUPPORTED_PROTOCOL, err.message, err)
        }
        if (!provider.isLocal && !provider.isCustom && apiKey.isNullOrBlank()) {
            val err = ProviderError(ProviderErrorType.INVALID_API_KEY, "Add an enabled API key before testing ${provider.name}.")
            return ProviderConnectionResult(ConnectionStatus.UNCONFIGURED, err.message, err)
        }

        val base = endpointCheck.normalizedUrl
        val headers = buildHeaders(provider, apiKey)
        val start = System.currentTimeMillis()

        if (provider.supportsModelDiscovery) {
            val res = httpClient.get("$base/models", headers)
            val latency = System.currentTimeMillis() - start
            res.fold(
                onSuccess = { resp ->
                    if (resp.isSuccessful) {
                        val models = parseModelsResponse(resp.body).getOrElse {
                            val err = ProviderError(ProviderErrorType.MALFORMED_JSON, "Connected, but model catalog JSON was malformed.")
                            return ProviderConnectionResult(ConnectionStatus.ENDPOINT_ERROR, err.message, err, latencyMs = latency)
                        }
                        return ProviderConnectionResult(
                            status = ConnectionStatus.CONNECTED,
                            message = "Connected (${models.size} model${if (models.size == 1) "" else "s"} discovered, ${latency}ms)",
                            discoveredModelsCount = models.size,
                            latencyMs = latency,
                            detectedCapabilities = capabilities(provider)
                        )
                    }
                    // Custom endpoints might omit /models (404) while supporting chat completions
                    if (resp.code != 404 || (provider.defaultModelId.isBlank() && provider.customModelId.isBlank())) {
                        val err = ProviderErrorClassifier.classifyHttpError(
                            httpCode = resp.code,
                            bodyText = resp.body,
                            retryAfterHeader = resp.retryAfterHeader,
                            isModelDiscoveryRequest = true
                        )
                        return ProviderConnectionResult(err.type.connectionStatus, err.message, err, latencyMs = latency)
                    }
                },
                onFailure = { throwable ->
                    val err = ProviderErrorClassifier.classifyThrowable(throwable)
                    return ProviderConnectionResult(err.type.connectionStatus, err.message, err)
                }
            )
        }

        // Probe minimal completion for providers without /models (e.g. Perplexity) or custom endpoints without /models
        val probeModel = provider.customModelId.ifBlank { provider.defaultModelId }.ifBlank {
            val err = ProviderError(ProviderErrorType.MODEL_UNAVAILABLE, "Specify a model ID to verify connection for ${provider.name}.")
            return ProviderConnectionResult(ConnectionStatus.MODEL_UNAVAILABLE, err.message, err)
        }

        val probeResult = completeChat(
            provider = provider,
            apiKey = apiKey,
            request = ChatCompletionRequest(
                modelId = probeModel,
                messages = listOf(ProviderChatMessage("user", "ping")),
                stream = false,
                maxTokens = 1
            )
        )
        val latency = System.currentTimeMillis() - start
        return probeResult.fold(
            onSuccess = {
                ProviderConnectionResult(
                    status = ConnectionStatus.CONNECTED,
                    message = "Connected using '$probeModel' (${latency}ms)",
                    latencyMs = latency,
                    detectedCapabilities = capabilities(provider)
                )
            },
            onFailure = { err ->
                val pe = (err as? ProviderException)?.error ?: ProviderErrorClassifier.classifyThrowable(err)
                ProviderConnectionResult(pe.type.connectionStatus, pe.message, pe, latencyMs = latency)
            }
        )
    }

    override suspend fun discoverModels(
        provider: ProviderEntity,
        apiKey: String?
    ): Result<List<DiscoveredModel>> {
        if (!provider.supportsModelDiscovery) {
            return Result.failure(ProviderException(ProviderError(ProviderErrorType.UNSUPPORTED_PROTOCOL, "${provider.name} does not expose a model discovery endpoint. Enter model IDs manually.")))
        }
        val endpointCheck = ProviderValidator.validateEndpoint(provider.baseUrl, provider.allowInsecureHttp)
        if (!endpointCheck.isValid) {
            return Result.failure(ProviderException(ProviderError(ProviderErrorType.ENDPOINT_ERROR, endpointCheck.errorMessage ?: "Invalid endpoint")))
        }
        val headers = buildHeaders(provider, apiKey)
        val resp = httpClient.get("${endpointCheck.normalizedUrl}/models", headers).getOrElse {
            return Result.failure(ProviderException(ProviderErrorClassifier.classifyThrowable(it)))
        }
        if (!resp.isSuccessful) {
            return Result.failure(
                ProviderException(
                    ProviderErrorClassifier.classifyHttpError(
                        httpCode = resp.code,
                        bodyText = resp.body,
                        retryAfterHeader = resp.retryAfterHeader,
                        isModelDiscoveryRequest = true
                    )
                )
            )
        }
        return parseModelsResponse(resp.body).recoverCatching {
            throw ProviderException(
                ProviderError(
                    ProviderErrorType.MALFORMED_JSON,
                    ProviderErrorClassifier.sanitizeThrowableMessage(it, "Failed to parse models JSON.")
                )
            )
        }
    }

    fun parseModelsResponse(bodyText: String): Result<List<DiscoveredModel>> = runCatching {
        val root = json.decodeFromString(JsonObject.serializer(), bodyText)
        val arr = root["data"]?.jsonArray ?: root["models"]?.jsonArray ?: JsonArray(emptyList())
        arr.mapNotNull { elem ->
            val obj = elem as? JsonObject ?: return@mapNotNull null
            val id = obj["id"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val display = obj["name"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: id
            val ctx = obj["context_length"]?.jsonPrimitive?.intOrNull
                ?: obj["max_model_len"]?.jsonPrimitive?.intOrNull
                ?: obj["context_window"]?.jsonPrimitive?.intOrNull
            val modality = obj["architecture"]?.let { it as? JsonObject }?.get("modality")?.jsonPrimitive?.contentOrNull
            val supportedParams = (obj["supported_parameters"] as? JsonArray)
                ?.mapNotNull { it.jsonPrimitive.contentOrNull }
                ?.toSet()
            DiscoveredModel(
                modelId = id,
                displayName = display,
                contextWindow = ctx,
                supportsText = true,
                supportsStreaming = true,
                supportsImageInput = modality?.contains("image", ignoreCase = true),
                supportsToolCalling = supportedParams?.let { "tools" in it },
                supportsStructuredOutput = supportedParams?.let { "response_format" in it || "structured_outputs" in it }
            )
        }.sortedBy { it.modelId.lowercase() }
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
        val protocol = runCatching { ApiProtocol.valueOf(provider.protocol) }.getOrDefault(ApiProtocol.OPENAI_CHAT_COMPLETIONS)
        val url = if (protocol == ApiProtocol.OPENAI_RESPONSES) {
            "${endpointCheck.normalizedUrl}/responses"
        } else {
            "${endpointCheck.normalizedUrl}/chat/completions"
        }
        val payload = if (protocol == ApiProtocol.OPENAI_RESPONSES) {
            buildResponsesBody(request, stream = false)
        } else {
            buildChatCompletionsBody(provider, request, stream = false)
        }
        val headers = buildHeaders(provider, apiKey)
        val resp = httpClient.postJson(url, payload, headers).getOrElse {
            return Result.failure(ProviderException(ProviderErrorClassifier.classifyThrowable(it)))
        }
        if (!resp.isSuccessful) {
            return Result.failure(
                ProviderException(
                    ProviderErrorClassifier.classifyHttpError(resp.code, resp.body, resp.retryAfterHeader)
                )
            )
        }
        return if (protocol == ApiProtocol.OPENAI_RESPONSES) {
            parseResponsesCompletion(provider.id, request.modelId, resp.body)
        } else {
            parseChatCompletion(provider.id, request.modelId, resp.body)
        }
    }

    override fun streamChat(
        provider: ProviderEntity,
        apiKey: String?,
        request: ChatCompletionRequest
    ): Flow<ChatStreamEvent> = flow {
        if (!provider.supportsStreaming || !request.stream) {
            completeChat(provider, apiKey, request.copy(stream = false)).fold(
                onSuccess = { completed ->
                    if (completed.fullText.isNotEmpty()) emit(ChatStreamEvent.TextDelta(completed.fullText))
                    completed.usage?.let { emit(ChatStreamEvent.Usage(it)) }
                    emit(completed)
                },
                onFailure = { err ->
                    val pe = (err as? ProviderException)?.error ?: ProviderErrorClassifier.classifyThrowable(err)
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

        val protocol = runCatching { ApiProtocol.valueOf(provider.protocol) }.getOrDefault(ApiProtocol.OPENAI_CHAT_COMPLETIONS)
        val url = if (protocol == ApiProtocol.OPENAI_RESPONSES) {
            "${endpointCheck.normalizedUrl}/responses"
        } else {
            "${endpointCheck.normalizedUrl}/chat/completions"
        }
        val body = if (protocol == ApiProtocol.OPENAI_RESPONSES) {
            buildResponsesBody(request, stream = true)
        } else {
            buildChatCompletionsBody(provider, request, stream = true)
        }
        val headers = buildHeaders(provider, apiKey)

        val textAccum = StringBuilder()
        var lastUsage: TokenUsage? = null
        var finishReason: String? = null
        val toolCallBuilders = linkedMapOf<Int, MutableToolCall>()
        var emittedFailure = false
        var validFrames = 0
        var malformedFrames = 0

        httpClient.streamSse(url, body, headers).collect { event ->
            when (event) {
                is StreamLineEvent.Failure -> {
                    emittedFailure = true
                    emit(ChatStreamEvent.Error(event.error))
                }
                is StreamLineEvent.Sse -> {
                    val data = event.frame.data.trim()
                    if (data == "[DONE]" || data.isEmpty()) return@collect

                    val rootObj = runCatching { json.decodeFromString(JsonObject.serializer(), data) }.getOrNull()
                    if (rootObj == null) {
                        malformedFrames++
                        return@collect
                    }
                    validFrames++

                    val parsedEvents = if (protocol == ApiProtocol.OPENAI_RESPONSES) {
                        parseResponsesSse(provider.id, request.modelId, event.frame.event, rootObj, textAccum, toolCallBuilders)
                    } else {
                        parseChatCompletionsSse(provider.id, request.modelId, rootObj, textAccum, toolCallBuilders)
                    }
                    parsedEvents.forEach { ev ->
                        when (ev) {
                            is ChatStreamEvent.Usage -> lastUsage = ev.usage
                            is ChatStreamEvent.Completed -> finishReason = ev.finishReason
                            is ChatStreamEvent.Error -> emittedFailure = true
                            else -> Unit
                        }
                        emit(ev)
                    }
                }
                is StreamLineEvent.Ndjson -> Unit
                StreamLineEvent.Completed -> {
                    if (!emittedFailure) {
                        if (validFrames == 0 && malformedFrames > 0) {
                            emit(ChatStreamEvent.Error(ProviderError(ProviderErrorType.MALFORMED_JSON, "Provider returned malformed streaming data.")))
                        } else {
                            val calls = toolCallBuilders.entries.map { (idx, tc) ->
                                ProviderToolCall(
                                    id = tc.id.ifBlank { "call_$idx" },
                                    name = tc.name,
                                    argumentsJson = tc.arguments.toString().ifBlank { "{}" }
                                )
                            }.filter { it.name.isNotBlank() }
                            emit(
                                ChatStreamEvent.Completed(
                                    fullText = textAccum.toString(),
                                    toolCalls = calls,
                                    usage = lastUsage,
                                    finishReason = finishReason
                                )
                            )
                        }
                    }
                }
            }
        }
    }

    private fun buildChatCompletionsBody(
        provider: ProviderEntity,
        request: ChatCompletionRequest,
        stream: Boolean
    ): String {
        val obj = buildJsonObject {
            put("model", request.modelId)
            put("stream", stream)
            if (stream && provider.id in setOf("openai", "openrouter", "groq", "deepseek", "together", "fireworks", "xai", "cerebras")) {
                put("stream_options", buildJsonObject { put("include_usage", true) })
            }
            request.temperature?.let { put("temperature", it) }
            request.maxTokens?.let { put("max_tokens", it) }
            // OpenAI reasoning models expect a lowercase effort string; plain models reject it.
            request.effectiveReasoningEffort?.let { effort ->
                put("reasoning_effort", effort.name.lowercase())
            }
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
                        if (msg.role == "assistant" && msg.toolCalls.isNotEmpty()) {
                            if (msg.content.isNotBlank()) {
                                put("content", msg.content)
                            } else {
                                put("content", kotlinx.serialization.json.JsonNull)
                            }
                            put("tool_calls", buildJsonArray {
                                msg.toolCalls.forEach { tc ->
                                    add(buildJsonObject {
                                        put("id", tc.id)
                                        put("type", "function")
                                        put("function", buildJsonObject {
                                            put("name", tc.name)
                                            put("arguments", tc.argumentsJson)
                                        })
                                    })
                                }
                            })
                        } else if (msg.attachments.isEmpty()) {
                            put("content", msg.content)
                        } else {
                            put("content", buildJsonArray {
                                if (msg.content.isNotBlank()) {
                                    add(buildJsonObject {
                                        put("type", "text")
                                        put("text", msg.content)
                                    })
                                }
                                msg.attachments.forEach { att ->
                                    add(buildJsonObject {
                                        put("type", "image_url")
                                        put("image_url", buildJsonObject {
                                            put("url", "data:${att.mimeType};base64,${att.base64Data}")
                                        })
                                    })
                                }
                            })
                        }
                        msg.toolCallId?.let { put("tool_call_id", it) }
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
        }
        return obj.toString()
    }

    private fun buildResponsesBody(request: ChatCompletionRequest, stream: Boolean): String {
        val obj = buildJsonObject {
            put("model", request.modelId)
            put("stream", stream)
            if (!request.systemPrompt.isNullOrBlank()) {
                put("instructions", request.systemPrompt)
            }
            request.maxTokens?.let { put("max_output_tokens", it) }
            request.effectiveReasoningEffort?.let { effort ->
                put("reasoning", buildJsonObject { put("effort", effort.name.lowercase()) })
            }
            put("input", buildJsonArray {
                request.messages.forEach { msg ->
                    when {
                        msg.role == "tool" -> {
                            add(buildJsonObject {
                                put("type", "function_call_output")
                                put("call_id", msg.toolCallId ?: "")
                                put("output", msg.content)
                            })
                        }
                        msg.role == "assistant" && msg.toolCalls.isNotEmpty() -> {
                            if (msg.content.isNotBlank()) {
                                add(buildJsonObject {
                                    put("role", "assistant")
                                    put("content", msg.content)
                                })
                            }
                            msg.toolCalls.forEach { tc ->
                                add(buildJsonObject {
                                    put("type", "function_call")
                                    put("call_id", tc.id)
                                    put("name", tc.name)
                                    put("arguments", tc.argumentsJson)
                                })
                            }
                        }
                        else -> {
                            add(buildJsonObject {
                                put("role", msg.role)
                                if (msg.attachments.isEmpty()) {
                                    put("content", msg.content)
                                } else {
                                    put("content", buildJsonArray {
                                        if (msg.content.isNotBlank()) {
                                            add(buildJsonObject {
                                                put("type", "input_text")
                                                put("text", msg.content)
                                            })
                                        }
                                        msg.attachments.forEach { att ->
                                            add(buildJsonObject {
                                                put("type", "input_image")
                                                put("image_url", "data:${att.mimeType};base64,${att.base64Data}")
                                            })
                                        }
                                    })
                                }
                            })
                        }
                    }
                }
            })
            if (request.tools.isNotEmpty()) {
                put("tools", buildJsonArray {
                    request.tools.forEach { tool ->
                        add(buildJsonObject {
                            put("type", "function")
                            put("name", tool.name)
                            put("description", tool.description)
                            put("parameters", tool.parametersSchema)
                        })
                    }
                })
            }
        }
        return obj.toString()
    }

    fun parseChatCompletion(providerId: String, modelId: String, bodyText: String): Result<ChatStreamEvent.Completed> = runCatching {
        val root = json.decodeFromString(JsonObject.serializer(), bodyText)
        val choices = root["choices"]?.jsonArray ?: JsonArray(emptyList())
        val first = choices.firstOrNull()?.jsonObject
        val msg = first?.get("message")?.jsonObject
        val content = msg?.get("content")?.jsonPrimitive?.contentOrNull.orEmpty()
        val finish = first?.get("finish_reason")?.jsonPrimitive?.contentOrNull
        val calls = (msg?.get("tool_calls") as? JsonArray)?.mapNotNull { el ->
            val tc = el as? JsonObject ?: return@mapNotNull null
            val fn = tc["function"] as? JsonObject ?: return@mapNotNull null
            ProviderToolCall(
                id = tc["id"]?.jsonPrimitive?.contentOrNull ?: "",
                name = fn["name"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null,
                argumentsJson = fn["arguments"]?.jsonPrimitive?.contentOrNull ?: "{}"
            )
        }.orEmpty()
        val usage = parseOpenAiUsage(root["usage"] as? JsonObject, providerId, modelId)
        ChatStreamEvent.Completed(fullText = content, toolCalls = calls, usage = usage, finishReason = finish)
    }.recoverCatching {
        throw ProviderException(
            ProviderError(
                ProviderErrorType.MALFORMED_JSON,
                ProviderErrorClassifier.sanitizeThrowableMessage(it, "Malformed OpenAI response JSON.")
            )
        )
    }

    fun parseResponsesCompletion(providerId: String, modelId: String, bodyText: String): Result<ChatStreamEvent.Completed> = runCatching {
        val root = json.decodeFromString(JsonObject.serializer(), bodyText)
        val outputText = root["output_text"]?.jsonPrimitive?.contentOrNull
        val outputItems = (root["output"] as? JsonArray).orEmpty()
        val textSb = StringBuilder(outputText.orEmpty())
        val calls = mutableListOf<ProviderToolCall>()
        if (outputText == null) {
            outputItems.forEach { el ->
                val item = el as? JsonObject ?: return@forEach
                when (item["type"]?.jsonPrimitive?.contentOrNull) {
                    "message" -> {
                        (item["content"] as? JsonArray)?.forEach { part ->
                            val p = part as? JsonObject ?: return@forEach
                            p["text"]?.jsonPrimitive?.contentOrNull?.let { textSb.append(it) }
                        }
                    }
                    "function_call" -> {
                        calls.add(
                            ProviderToolCall(
                                id = item["call_id"]?.jsonPrimitive?.contentOrNull ?: item["id"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                                name = item["name"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                                argumentsJson = item["arguments"]?.jsonPrimitive?.contentOrNull ?: "{}"
                            )
                        )
                    }
                }
            }
        }
        val usageObj = root["usage"] as? JsonObject
        val usage = usageObj?.let {
            val input = it["input_tokens"]?.jsonPrimitive?.intOrNull ?: 0
            val output = it["output_tokens"]?.jsonPrimitive?.intOrNull ?: 0
            val total = it["total_tokens"]?.jsonPrimitive?.intOrNull ?: (input + output)
            TokenUsage(input, output, total, modelId, providerId)
        }
        ChatStreamEvent.Completed(
            fullText = textSb.toString(),
            toolCalls = calls,
            usage = usage,
            finishReason = root["status"]?.jsonPrimitive?.contentOrNull
        )
    }.recoverCatching {
        throw ProviderException(
            ProviderError(
                ProviderErrorType.MALFORMED_JSON,
                ProviderErrorClassifier.sanitizeThrowableMessage(it, "Malformed Responses API JSON.")
            )
        )
    }

    private fun parseChatCompletionsSse(
        providerId: String,
        modelId: String,
        root: JsonObject,
        textAccum: StringBuilder,
        toolCalls: MutableMap<Int, MutableToolCall>
    ): List<ChatStreamEvent> {
        val events = mutableListOf<ChatStreamEvent>()
        (root["error"] as? JsonObject)?.let { errObj ->
            val msg = errObj["message"]?.jsonPrimitive?.contentOrNull ?: "Provider streaming error"
            events.add(ChatStreamEvent.Error(ProviderError(ProviderErrorType.SERVER_ERROR, msg)))
            return events
        }

        (root["usage"] as? JsonObject)?.let { u ->
            parseOpenAiUsage(u, providerId, modelId)?.let { events.add(ChatStreamEvent.Usage(it)) }
        }

        val choices = root["choices"] as? JsonArray ?: return events
        val first = choices.firstOrNull() as? JsonObject ?: return events
        val delta = first["delta"] as? JsonObject

        delta?.get("reasoning_content")?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotEmpty() }?.let {
            events.add(ChatStreamEvent.ReasoningDelta(it))
        }
        delta?.get("content")?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotEmpty() }?.let { chunk ->
            textAccum.append(chunk)
            events.add(ChatStreamEvent.TextDelta(chunk))
        }
        (delta?.get("tool_calls") as? JsonArray)?.forEach { item ->
            val tc = item as? JsonObject ?: return@forEach
            val idx = tc["index"]?.jsonPrimitive?.intOrNull ?: 0
            val builder = toolCalls.getOrPut(idx) { MutableToolCall() }
            tc["id"]?.jsonPrimitive?.contentOrNull?.let { builder.id = it }
            val fn = tc["function"] as? JsonObject
            fn?.get("name")?.jsonPrimitive?.contentOrNull?.let { builder.name = it }
            val argsDelta = fn?.get("arguments")?.jsonPrimitive?.contentOrNull.orEmpty()
            if (argsDelta.isNotEmpty()) builder.arguments.append(argsDelta)
            events.add(ChatStreamEvent.ToolCallDelta(idx, builder.id.ifBlank { null }, builder.name.ifBlank { null }, argsDelta))
        }
        return events
    }

    private fun parseResponsesSse(
        providerId: String,
        modelId: String,
        eventName: String?,
        root: JsonObject,
        textAccum: StringBuilder,
        toolCalls: MutableMap<Int, MutableToolCall>
    ): List<ChatStreamEvent> {
        val type = eventName ?: root["type"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val events = mutableListOf<ChatStreamEvent>()
        (root["error"] as? JsonObject)?.let { errObj ->
            val msg = errObj["message"]?.jsonPrimitive?.contentOrNull ?: "Responses streaming error"
            events.add(ChatStreamEvent.Error(ProviderError(ProviderErrorType.SERVER_ERROR, msg)))
            return events
        }
        when (type) {
            "response.output_text.delta" -> {
                root["delta"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotEmpty() }?.let { chunk ->
                    textAccum.append(chunk)
                    events.add(ChatStreamEvent.TextDelta(chunk))
                }
            }
            "response.output_item.added", "response.output_item.done" -> {
                val idx = root["output_index"]?.jsonPrimitive?.intOrNull ?: 0
                val item = root["item"] as? JsonObject
                if (item?.get("type")?.jsonPrimitive?.contentOrNull == "function_call") {
                    val builder = toolCalls.getOrPut(idx) { MutableToolCall() }
                    item["call_id"]?.jsonPrimitive?.contentOrNull?.let { builder.id = it }
                    if (builder.id.isBlank()) {
                        item["id"]?.jsonPrimitive?.contentOrNull?.let { builder.id = it }
                    }
                    item["name"]?.jsonPrimitive?.contentOrNull?.let { builder.name = it }
                    item["arguments"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() && builder.arguments.isEmpty() }?.let {
                        builder.arguments.append(it)
                    }
                    events.add(ChatStreamEvent.ToolCallDelta(idx, builder.id.ifBlank { null }, builder.name.ifBlank { null }, ""))
                }
            }
            "response.function_call_arguments.delta" -> {
                val idx = root["output_index"]?.jsonPrimitive?.intOrNull ?: 0
                val builder = toolCalls.getOrPut(idx) { MutableToolCall() }
                val delta = root["delta"]?.jsonPrimitive?.contentOrNull.orEmpty()
                builder.arguments.append(delta)
                events.add(ChatStreamEvent.ToolCallDelta(idx, builder.id.ifBlank { null }, builder.name.ifBlank { null }, delta))
            }
            "response.completed" -> {
                val respObj = root["response"] as? JsonObject
                val usageObj = respObj?.get("usage") as? JsonObject
                if (usageObj != null) {
                    val input = usageObj["input_tokens"]?.jsonPrimitive?.intOrNull ?: 0
                    val output = usageObj["output_tokens"]?.jsonPrimitive?.intOrNull ?: 0
                    val total = usageObj["total_tokens"]?.jsonPrimitive?.intOrNull ?: (input + output)
                    events.add(ChatStreamEvent.Usage(TokenUsage(input, output, total, modelId, providerId)))
                }
            }
        }
        return events
    }

    private fun parseOpenAiUsage(obj: JsonObject?, providerId: String, modelId: String): TokenUsage? {
        if (obj == null) return null
        val input = obj["prompt_tokens"]?.jsonPrimitive?.intOrNull ?: obj["input_tokens"]?.jsonPrimitive?.intOrNull ?: return null
        val output = obj["completion_tokens"]?.jsonPrimitive?.intOrNull ?: obj["output_tokens"]?.jsonPrimitive?.intOrNull ?: 0
        val total = obj["total_tokens"]?.jsonPrimitive?.intOrNull ?: (input + output)
        val cost = obj["cost"]?.jsonPrimitive?.doubleOrNull ?: obj["total_cost"]?.jsonPrimitive?.doubleOrNull
        return TokenUsage(input, output, total, modelId, providerId, costUsd = cost)
    }

    private data class MutableToolCall(
        var id: String = "",
        var name: String = "",
        val arguments: StringBuilder = StringBuilder()
    )
}

class ProviderException(val error: ProviderError) : Exception(error.message)
{­r‡^