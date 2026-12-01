package com.aitavern.world.domain.engine.ai

import com.aitavern.world.domain.model.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.BufferedReader
import java.io.IOException
import java.io.InputStreamReader
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resumeWithException

/**
 * ANTHROPIC PROVIDER - Handles the Anthropic Claude Messages API.
 *
 * Key differences from OpenAI:
 * - System prompts go in a top-level "system" field, NOT in the messages array.
 * - Auth uses the x-api-key header (not Authorization: Bearer).
 * - Requires the anthropic-version header.
 * - "max_tokens" is REQUIRED.
 * - Streaming uses named SSE events (message_start, content_block_delta, message_delta,
 *   message_stop) rather than OpenAI-style anonymous data chunks.
 *
 * @param baseUrl The API base URL (e.g. "https://api.anthropic.com").
 * @param customHeaders Optional additional headers.
 * @param extraParams Optional provider-specific parameters merged into the request body.
 * @param providerType The provider type identifier; defaults to ANTHROPIC.
 */
class AnthropicProvider(
    private val baseUrl: String,
    private val customHeaders: Map<String, String> = emptyMap(),
    private val extraParams: JsonObject? = null,
    private val providerType: String = PROVIDER_TYPE_ANTHROPIC
) : AIProvider {

    companion object {
        const val PROVIDER_TYPE_ANTHROPIC = "ANTHROPIC"
        private const val ANTHROPIC_VERSION = "2023-06-01"
        private const val CONNECT_TIMEOUT_SECONDS = 30L
        private const val READ_TIMEOUT_SECONDS = 180L
        private const val WRITE_TIMEOUT_SECONDS = 30L
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    }

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = false
        explicitNulls = false
    }

    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(CONNECT_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .readTimeout(READ_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .writeTimeout(WRITE_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .retryOnConnectionFailure(false)
        .build()

    override fun getProviderType(): String = providerType

    // ==========================================
    // STREAMING GENERATION
    // ==========================================

    override suspend fun generate(request: AIRequest, apiKey: String): Flow<AIStreamEvent> {
        return callbackFlow {
            val requestBody = buildRequestBody(request, stream = true)
            val httpRequest = buildHttpRequest(apiKey, requestBody)

            val call = httpClient.newCall(httpRequest)

            trySend(AIStreamEvent.StreamStart)

            val accumulatedContent = StringBuilder()
            var finishReason: String? = null
            var inputTokens: Int? = null
            var outputTokens: Int? = null
            var responseModel: String? = null

            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (call.isCanceled()) {
                        channel.close()
                        return
                    }
                    trySend(AIStreamEvent.Error(mapNetworkError(e), "network_error"))
                    trySend(AIStreamEvent.StreamEnd)
                    channel.close()
                }

                override fun onResponse(call: Call, response: Response) {
                    response.use { resp ->
                        if (!resp.isSuccessful) {
                            val errorBody = resp.body?.string() ?: ""
                            val (errorMessage, errorCode) = parseApiError(resp.code, errorBody)
                            trySend(AIStreamEvent.Error(errorMessage, errorCode))
                            trySend(AIStreamEvent.StreamEnd)
                            channel.close()
                            return
                        }

                        val body = resp.body
                        if (body == null) {
                            trySend(AIStreamEvent.Error("Empty response body", "empty_response"))
                            trySend(AIStreamEvent.StreamEnd)
                            channel.close()
                            return
                        }

                        try {
                            val reader = BufferedReader(InputStreamReader(body.byteStream(), Charsets.UTF_8))
                            var line: String?
                            // Anthropic sends "event: <type>" then "data: <json>" pairs.
                            // We track the event type but can also derive it from the JSON "type" field.
                            var currentEventType: String? = null

                            while (reader.readLine().also { line = it } != null) {
                                if (call.isCanceled()) break

                                val currentLine = line ?: continue

                                when {
                                    currentLine.startsWith("event: ") -> {
                                        currentEventType = currentLine.removePrefix("event: ").trim()
                                    }

                                    currentLine.startsWith("data: ") -> {
                                        val data = currentLine.removePrefix("data: ").trim()
                                        if (data.isEmpty()) continue

                                        try {
                                            val chunk = json.decodeFromString<JsonObject>(data)
                                            val eventType = chunk["type"]?.jsonPrimitive?.contentOrNull
                                                ?: currentEventType
                                                ?: continue

                                            when (eventType) {
                                                "message_start" -> {
                                                    val message = chunk["message"]?.jsonObject
                                                    responseModel = message?.get("model")?.jsonPrimitive?.contentOrNull
                                                    message?.get("usage")?.jsonObject?.let { usage ->
                                                        inputTokens = usage["input_tokens"]?.jsonPrimitive?.intOrNull
                                                        outputTokens = usage["output_tokens"]?.jsonPrimitive?.intOrNull
                                                    }
                                                }

                                                "content_block_delta" -> {
                                                    val delta = chunk["delta"]?.jsonObject
                                                    val deltaType = delta?.get("type")?.jsonPrimitive?.contentOrNull

                                                    if (deltaType == "text_delta") {
                                                        val text = delta["text"]?.jsonPrimitive?.contentOrNull
                                                        if (!text.isNullOrEmpty()) {
                                                            accumulatedContent.append(text)
                                                            trySend(AIStreamEvent.ContentDelta(text))
                                                        }
                                                    }
                                                    // thinking_delta / input_json_delta are intentionally ignored:
                                                    // they carry extended-thinking and tool-use payloads, not visible text.
                                                }

                                                "message_delta" -> {
                                                    val delta = chunk["delta"]?.jsonObject
                                                    delta?.get("stop_reason")?.jsonPrimitive?.contentOrNull?.let {
                                                        finishReason = it
                                                    }
                                                    chunk["usage"]?.jsonObject?.let { usage ->
                                                        usage["output_tokens"]?.jsonPrimitive?.intOrNull?.let {
                                                            outputTokens = it
                                                        }
                                                        usage["input_tokens"]?.jsonPrimitive?.intOrNull?.let {
                                                            inputTokens = it
                                                        }
                                                    }
                                                }

                                                "message_stop" -> {
                                                    // Stream is done
                                                    break
                                                }

                                                "error" -> {
                                                    val error = chunk["error"]?.jsonObject
                                                    val message = error?.get("message")?.jsonPrimitive?.contentOrNull
                                                        ?: "Unknown streaming error"
                                                    val type = error?.get("type")?.jsonPrimitive?.contentOrNull
                                                    trySend(AIStreamEvent.Error(message, type ?: "stream_error"))
                                                }

                                                "ping", "content_block_start", "content_block_stop" -> {
                                                    // Keepalive / block boundaries - no content to emit
                                                }
                                            }
                                        } catch (e: Exception) {
                                            // Malformed chunk - skip rather than abort the stream
                                            continue
                                        }
                                    }
                                }
                            }

                            if (!call.isCanceled()) {
                                val fullText = accumulatedContent.toString()
                                if (fullText.isNotEmpty()) {
                                    trySend(AIStreamEvent.ContentComplete(fullText))
                                }
                                trySend(AIStreamEvent.StreamEnd)
                            }
                        } catch (e: IOException) {
                            if (!call.isCanceled()) {
                                trySend(AIStreamEvent.Error("Stream read error: ${e.message}", "stream_error"))
                                trySend(AIStreamEvent.StreamEnd)
                            }
                        }

                        channel.close()
                    }
                }
            })

            awaitClose {
                if (!call.isCanceled()) {
                    call.cancel()
                }
            }
        }
    }

    // ==========================================
    // BLOCKING GENERATION
    // ==========================================

    override suspend fun generateBlocking(request: AIRequest, apiKey: String): AIResponse {
        return withContext(Dispatchers.IO) {
            val requestBody = buildRequestBody(request, stream = false)
            val httpRequest = buildHttpRequest(apiKey, requestBody)

            val response = try {
                suspendCancellableCoroutine<Response> { continuation ->
                    val call = httpClient.newCall(httpRequest)
                    continuation.invokeOnCancellation { call.cancel() }

                    call.enqueue(object : Callback {
                        override fun onFailure(call: Call, e: IOException) {
                            if (!continuation.isCancelled) {
                                continuation.resumeWithException(
                                    AIProviderException(
                                        message = mapNetworkError(e),
                                        code = "network_error",
                                        isRetryable = isRetryableNetworkError(e),
                                        cause = e
                                    )
                                )
                            }
                        }

                        override fun onResponse(call: Call, response: Response) {
                            continuation.resumeWith(Result.success(response))
                        }
                    })
                }
            } catch (e: CancellationException) {
                throw e
            }

            response.use { resp ->
                val responseBody = resp.body?.string() ?: ""

                if (!resp.isSuccessful) {
                    val (errorMessage, errorCode) = parseApiError(resp.code, responseBody)
                    throw AIProviderException(
                        message = errorMessage,
                        code = errorCode,
                        httpStatus = resp.code,
                        isRetryable = resp.code in listOf(429, 500, 502, 503, 504, 529)
                    )
                }

                parseBlockingResponse(responseBody)
            }
        }
    }

    // ==========================================
    // REQUEST BUILDING
    // ==========================================

    private fun buildRequestBody(request: AIRequest, stream: Boolean): RequestBody {
        // Anthropic separates the system prompt from the conversation messages.
        val (leadingSystem, conversation) = SystemMessageAdapter.split(request.messages, mergeAdjacent = true)
        val systemPrompts = leadingSystem
            .joinToString("\n\n") { it.namedContent }
            .trim()

        val conversationMessages = conversation
            .map { message ->
                buildJsonObject {
                    put("role", mapRole(message.role))
                    put("content", message.content)
                }
            }

        val body = buildJsonObject {
            put("model", request.model)
            put("max_tokens", request.maxTokens)
            put("stream", stream)

            if (systemPrompts.isNotEmpty()) {
                put("system", systemPrompts)
            }

            if (conversationMessages.isNotEmpty()) {
                put("messages", JsonArray(conversationMessages))
            }

            // Anthropic supports temperature in 0.0..1.0
            put("temperature", request.temperature.coerceIn(0.0f, 1.0f))

            if (request.topP < 1.0f) {
                put("top_p", request.topP)
            }
            if (request.topK != null && request.topK > 0) {
                put("top_k", request.topK)
            }
            if (request.stopSequences.isNotEmpty()) {
                put("stop_sequences", JsonArray(request.stopSequences.map { JsonPrimitive(it) }))
            }

            extraParams?.forEach { (key, value) ->
                put(key, value)
            }
        }

        return json.encodeToString(JsonObject.serializer(), body).toRequestBody(JSON_MEDIA_TYPE)
    }

    private fun buildHttpRequest(apiKey: String, body: RequestBody): Request {
        val url = ProviderUrls.endpoint("ANTHROPIC", baseUrl, "messages")

        val builder = Request.Builder()
            .url(url)
            .post(body)
            .header("x-api-key", apiKey)
            .header("anthropic-version", ANTHROPIC_VERSION)
            .header("Content-Type", "application/json")
            .header("Accept", "text/event-stream")

        customHeaders.forEach { (key, value) ->
            builder.header(key, value)
        }

        return builder.build()
    }

    // ==========================================
    // RESPONSE PARSING
    // ==========================================

    private fun parseBlockingResponse(responseBody: String): AIResponse {
        return try {
            val responseJson = json.decodeFromString<JsonObject>(responseBody)

            // Content is an array of blocks; concatenate all text blocks.
            val content = responseJson["content"]?.jsonArray
                ?.mapNotNull { block ->
                    val blockObj = block.jsonObject
                    if (blockObj["type"]?.jsonPrimitive?.contentOrNull == "text") {
                        blockObj["text"]?.jsonPrimitive?.contentOrNull
                    } else null
                }
                ?.joinToString("")
                ?: ""

            val finishReason = responseJson["stop_reason"]?.jsonPrimitive?.contentOrNull
            val usage = responseJson["usage"]?.jsonObject
            val model = responseJson["model"]?.jsonPrimitive?.contentOrNull

            val promptTokens = usage?.get("input_tokens")?.jsonPrimitive?.intOrNull
            val completionTokens = usage?.get("output_tokens")?.jsonPrimitive?.intOrNull

            AIResponse(
                content = content,
                finishReason = mapFinishReason(finishReason),
                promptTokens = promptTokens,
                completionTokens = completionTokens,
                totalTokens = if (promptTokens != null && completionTokens != null) {
                    promptTokens + completionTokens
                } else null,
                model = model
            )
        } catch (e: Exception) {
            throw AIProviderException(
                message = "Failed to parse response: ${e.message}",
                code = "parse_error",
                cause = e
            )
        }
    }

    // ==========================================
    // ROLE MAPPING
    // ==========================================

    private fun mapRole(role: PromptRole): String {
        return when (role) {
            PromptRole.SYSTEM -> "user"   // Defensive: system is filtered out before this call
            PromptRole.USER -> "user"
            PromptRole.ASSISTANT -> "assistant"
        }
    }

    // ==========================================
    // ERROR HANDLING
    // ==========================================

    private fun parseApiError(httpStatus: Int, body: String): Pair<String, String> {
        return try {
            val errorJson = json.decodeFromString<JsonObject>(body)
            val error = errorJson["error"]?.jsonObject

            val message = error?.get("message")?.jsonPrimitive?.contentOrNull
                ?: "Unknown API error"
            val type = error?.get("type")?.jsonPrimitive?.contentOrNull

            val errorCode = when (httpStatus) {
                401 -> "invalid_api_key"
                403 -> "forbidden"
                404 -> "model_not_found"
                413 -> "request_too_large"
                429 -> "rate_limit"
                529 -> "overloaded"
                500, 502, 503, 504 -> "server_error"
                else -> type ?: "api_error"
            }

            val displayMessage = when (httpStatus) {
                401 -> "Invalid API key. Please check your Anthropic provider settings."
                403 -> "Access denied. Your API key may lack permissions for this model."
                404 -> "Model not found: ${message}"
                413 -> "Prompt too large for this model. Reduce the context size."
                429 -> "Rate limit exceeded. Please wait and try again."
                529 -> "Anthropic API is overloaded. Try again shortly."
                500, 502, 503 -> "Anthropic API is temporarily unavailable. Try again later."
                504 -> "Anthropic API request timed out. Try again."
                else -> message
            }

            Pair(displayMessage, errorCode)
        } catch (e: Exception) {
            val fallbackCode = when (httpStatus) {
                in 400..499 -> "client_error"
                in 500..599 -> "server_error"
                else -> "unknown_error"
            }
            Pair("HTTP $httpStatus: ${body.take(200)}", fallbackCode)
        }
    }

    private fun mapNetworkError(e: IOException): String {
        return when {
            e is java.net.SocketTimeoutException -> "Connection timed out. Check your network or try a shorter prompt."
            e is java.net.UnknownHostException -> "Cannot reach Anthropic. Check your internet connection."
            e is java.net.ConnectException -> "Connection refused. Check the provider URL: $baseUrl"
            e is javax.net.ssl.SSLException -> "SSL/TLS error connecting to Anthropic."
            e.message?.contains("canceled", ignoreCase = true) == true -> "Request cancelled."
            else -> "Network error: ${e.message}"
        }
    }

    private fun isRetryableNetworkError(e: IOException): Boolean {
        return e is java.net.SocketTimeoutException || e is java.net.ConnectException
    }

    private fun mapFinishReason(reason: String?): String? {
        return when (reason) {
            "end_turn" -> "stop"
            "max_tokens" -> "length"
            "stop_sequence" -> "stop"
            "tool_use" -> "tool_calls"
            else -> reason
        }
    }
}
