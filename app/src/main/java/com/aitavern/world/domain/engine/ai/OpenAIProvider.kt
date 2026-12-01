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
 * OPENAI PROVIDER - Handles OpenAI and OpenAI-compatible API endpoints.
 *
 * Supports:
 * - OpenAI official API (api.openai.com)
 * - OpenAI-compatible APIs (OpenRouter, LM Studio, Ollama, vLLM, text-generation-webui, etc.)
 *
 * Streaming: Real SSE via chunked transfer encoding.
 *   Server sends: data: {"choices":[{"delta":{"content":"token"}}]}
 *   Stream ends: data: [DONE]
 *
 * @param baseUrl The API base URL (e.g. "https://api.openai.com" or "http://localhost:1234").
 * @param customHeaders Optional additional headers (e.g. for OpenRouter's HTTP-Referer).
 * @param extraParams Optional provider-specific parameters merged into the request body.
 * @param providerType The provider type identifier; defaults to OPENAI.
 */
class OpenAIProvider(
    private val baseUrl: String,
    private val customHeaders: Map<String, String> = emptyMap(),
    private val extraParams: JsonObject? = null,
    private val providerType: String = PROVIDER_TYPE_OPENAI
) : AIProvider {

    companion object {
        const val PROVIDER_TYPE_OPENAI = "OPENAI"
        const val PROVIDER_TYPE_OPENAI_COMPATIBLE = "OPENAI_COMPATIBLE"
        private const val CONNECT_TIMEOUT_SECONDS = 30L
        private const val READ_TIMEOUT_SECONDS = 120L
        private const val WRITE_TIMEOUT_SECONDS = 30L
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
        private const val SSE_DONE_MARKER = "[DONE]"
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

            // Emit stream start
            trySend(AIStreamEvent.StreamStart)

            val accumulatedContent = StringBuilder()
            var finishReason: String? = null
            var promptTokens: Int? = null
            var completionTokens: Int? = null
            var responseModel: String? = null
            var hasError = false

            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (call.isCanceled()) {
                        // User cancellation - clean close
                        channel.close()
                        return
                    }
                    val errorMessage = mapNetworkError(e)
                    trySend(AIStreamEvent.Error(errorMessage, "network_error"))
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

                            while (reader.readLine().also { line = it } != null) {
                                if (call.isCanceled()) break

                                val currentLine = line ?: continue

                                // SSE format: "data: {...}" or "data: [DONE]"
                                if (!currentLine.startsWith("data: ")) continue

                                val data = currentLine.removePrefix("data: ").trim()

                                // Check for stream end marker
                                if (data == SSE_DONE_MARKER) {
                                    break
                                }

                                // Skip empty data lines
                                if (data.isEmpty()) continue

                                try {
                                    val chunk = json.decodeFromString<JsonObject>(data)

                                    // Extract model info from first chunk
                                    if (responseModel == null) {
                                        responseModel = chunk["model"]?.jsonPrimitive?.contentOrNull
                                    }

                                    // Extract content delta
                                    val choices = chunk["choices"]?.jsonArray
                                    if (choices != null && choices.isNotEmpty()) {
                                        val choice = choices[0].jsonObject
                                        val delta = choice["delta"]?.jsonObject

                                        if (delta != null) {
                                            val content = delta["content"]?.jsonPrimitive?.contentOrNull
                                            if (content != null && content.isNotEmpty()) {
                                                accumulatedContent.append(content)
                                                trySend(AIStreamEvent.ContentDelta(content))
                                            }
                                        }

                                        // Check finish reason
                                        choice["finish_reason"]?.jsonPrimitive?.contentOrNull?.let {
                                            finishReason = it
                                        }
                                    }

                                    // Extract usage if present (some providers send it in the last chunk)
                                    chunk["usage"]?.jsonObject?.let { usage ->
                                        promptTokens = usage["prompt_tokens"]?.jsonPrimitive?.intOrNull
                                        completionTokens = usage["completion_tokens"]?.jsonPrimitive?.intOrNull
                                    }
                                } catch (e: Exception) {
                                    // Skip malformed chunks - some providers send non-JSON lines
                                    continue
                                }
                            }

                            // Emit completion events
                            if (!call.isCanceled()) {
                                val fullText = accumulatedContent.toString()
                                if (fullText.isNotEmpty()) {
                                    trySend(AIStreamEvent.ContentComplete(fullText))
                                } else {
                                    trySend(AIStreamEvent.Error(
                                        if (finishReason == "length") "模型达到回复长度上限，尚未返回正文。请增加回复长度，或使用非思考模式。" else "模型没有返回正文，请检查模型与回复长度后重试。",
                                        if (finishReason == "length") "OUTPUT_LIMIT_NO_BODY" else "EMPTY_RESPONSE"))
                                }
                                trySend(AIStreamEvent.StreamEnd)
                            }
                        } catch (e: IOException) {
                            if (!call.isCanceled()) {
                                trySend(AIStreamEvent.Error(
                                    "Stream read error: ${e.message}",
                                    "stream_error"
                                ))
                                trySend(AIStreamEvent.StreamEnd)
                            }
                        }

                        channel.close()
                    }
                }
            })

            awaitClose {
                // Called when the flow collector cancels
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
                        isRetryable = resp.code in listOf(429, 500, 502, 503, 504)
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
        val body = buildJsonObject {
            put("model", request.model)
            put("stream", stream)
            put("temperature", request.temperature)
            put("max_tokens", request.maxTokens)

            if (request.topP != 1.0f) {
                put("top_p", request.topP)
            }
            if (request.frequencyPenalty != 0.0f) {
                put("frequency_penalty", request.frequencyPenalty)
            }
            if (request.presencePenalty != 0.0f) {
                put("presence_penalty", request.presencePenalty)
            }
            if (request.stopSequences.isNotEmpty()) {
                put("stop", JsonArray(request.stopSequences.map { JsonPrimitive(it) }))
            }

            // Include stream_options for usage in streaming (OpenAI supports this)
            if (stream) {
                put("stream_options", buildJsonObject {
                    put("include_usage", true)
                })
            }

            // Build messages array
            val messages = SystemMessageAdapter.finishGeminiTurn(request.model, request.messages)
            put("messages", JsonArray(messages.map { message ->
                buildJsonObject {
                    put("role", mapRole(message.role))
                    put("content", message.content)
                    message.name?.let { put("name", it) }
                }
            }))

            // Merge extra params (provider-specific overrides)
            extraParams?.forEach { (key, value) ->
                put(key, value)
            }
        }

        return json.encodeToString(JsonObject.serializer(), body)
            .toRequestBody(JSON_MEDIA_TYPE)
    }

    private fun buildHttpRequest(apiKey: String, body: RequestBody): Request {
        val url = ProviderUrls.endpoint(providerType, baseUrl, "chat/completions")

        val builder = Request.Builder()
            .url(url)
            .post(body)
            .header("Authorization", "Bearer $apiKey")
            .header("Content-Type", "application/json")
            .header("Accept", "text/event-stream")

        // Apply custom headers (e.g. HTTP-Referer for OpenRouter)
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

            val choices = responseJson["choices"]?.jsonArray
            val content = choices?.firstOrNull()?.jsonObject
                ?.get("message")?.jsonObject
                ?.get("content")?.jsonPrimitive?.contentOrNull ?: ""

            val finishReason = choices?.firstOrNull()?.jsonObject
                ?.get("finish_reason")?.jsonPrimitive?.contentOrNull

            val usage = responseJson["usage"]?.jsonObject
            val model = responseJson["model"]?.jsonPrimitive?.contentOrNull

            AIResponse(
                content = content,
                finishReason = mapFinishReason(finishReason),
                promptTokens = usage?.get("prompt_tokens")?.jsonPrimitive?.intOrNull,
                completionTokens = usage?.get("completion_tokens")?.jsonPrimitive?.intOrNull,
                totalTokens = usage?.get("total_tokens")?.jsonPrimitive?.intOrNull,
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
            PromptRole.SYSTEM -> "system"
            PromptRole.USER -> "user"
            PromptRole.ASSISTANT -> "assistant"
        }
    }

    // ==========================================
    // ERROR HANDLING
    // ==========================================

    /**
     * Parse an API error response into a human-readable message and machine-readable code.
     */
    private fun parseApiError(httpStatus: Int, body: String): Pair<String, String> {
        return try {
            val errorJson = json.decodeFromString<JsonObject>(body)
            val error = errorJson["error"] as? JsonObject

            val message = error?.get("message")?.jsonPrimitive?.contentOrNull
                ?: (errorJson["error"] as? JsonPrimitive)?.contentOrNull
                ?: "Unknown API error"
            val type = error?.get("type")?.jsonPrimitive?.contentOrNull
            val code = error?.get("code")?.jsonPrimitive?.contentOrNull

            val errorCode = when (httpStatus) {
                400, 422 -> "invalid_request"
                401 -> "invalid_api_key"
                402 -> "insufficient_balance"
                403 -> "forbidden"
                404 -> "model_not_found"
                429 -> "rate_limit"
                500, 502, 503, 504 -> "server_error"
                else -> "api_error"
            }

            val displayMessage = when (httpStatus) {
                401 -> "Invalid API key. Please check your provider settings."
                402 -> "模型账户余额不足，请检查测试密钥的额度。"
                403 -> "Access denied. Your API key may lack permissions for this model."
                404 -> "Model not found: ${message}"
                429 -> "Rate limit exceeded. Please wait and try again."
                500 -> "Server error at the AI provider. Try again later."
                502, 503 -> "AI provider is temporarily unavailable. Try again later."
                504 -> "AI provider request timed out. Try again."
                else -> message
            }

            Pair(displayMessage, "HTTP_${httpStatus}_${errorCode.uppercase()}")
        } catch (e: Exception) {
            // Body isn't valid JSON - use HTTP status
            val fallbackMessage = "模型服务返回 HTTP $httpStatus，未能解析错误说明。"
            val fallbackCode = when (httpStatus) {
                in 400..499 -> "client_error"
                in 500..599 -> "server_error"
                else -> "unknown_error"
            }
            Pair(fallbackMessage, "HTTP_${httpStatus}_${fallbackCode.uppercase()}")
        }
    }

    private fun mapNetworkError(e: IOException): String {
        return when {
            e is java.net.SocketTimeoutException -> "Connection timed out. Check your network or try a shorter prompt."
            e is java.net.UnknownHostException -> "Cannot reach the AI provider. Check your internet connection and base URL."
            e is java.net.ConnectException -> "Connection refused. Check the provider URL: $baseUrl"
            e is javax.net.ssl.SSLException -> "SSL/TLS error connecting to the provider. Check the URL scheme (https vs http)."
            e.message?.contains("canceled", ignoreCase = true) == true -> "Request cancelled."
            else -> "Network error: ${e.message}"
        }
    }

    private fun isRetryableNetworkError(e: IOException): Boolean {
        return e is java.net.SocketTimeoutException || e is java.net.ConnectException
    }

    /**
     * Normalize finish reason strings across providers.
     */
    private fun mapFinishReason(reason: String?): String? {
        return when (reason) {
            "stop" -> "stop"
            "length" -> "length"
            "content_filter" -> "content_filter"
            "function_call", "tool_calls" -> "tool_calls"
            else -> reason
        }
    }
}
