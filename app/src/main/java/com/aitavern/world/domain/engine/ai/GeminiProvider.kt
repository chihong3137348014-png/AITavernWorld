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
 * GEMINI PROVIDER - Handles the Google Gemini (Generative AI) API.
 *
 * Key differences from OpenAI/Anthropic:
 * - API key is passed as a query parameter (?key=...), not in a header.
 * - System instruction goes in a top-level "system_instruction" field.
 * - Messages use "parts" array with "text" objects, not a flat "content" string.
 * - Roles are "user" and "model" (not "assistant").
 * - Streaming endpoint: POST {baseUrl}/v1beta/models/{model}:streamGenerateContent?alt=sse
 * - Blocking endpoint: POST {baseUrl}/v1beta/models/{model}:generateContent
 * - Response content is in candidates[0].content.parts[0].text
 *
 * @param baseUrl The API base URL (default: "https://generativelanguage.googleapis.com").
 * @param customHeaders Optional additional headers.
 * @param extraParams Optional provider-specific parameters merged into the request body.
 */
class GeminiProvider(
    private val baseUrl: String = "https://generativelanguage.googleapis.com",
    private val customHeaders: Map<String, String> = emptyMap(),
    private val extraParams: JsonObject? = null
) : AIProvider {

    companion object {
        const val PROVIDER_TYPE_GEMINI = "GEMINI"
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

    override fun getProviderType(): String = PROVIDER_TYPE_GEMINI

    // ==========================================
    // STREAMING GENERATION
    // ==========================================

    override suspend fun generate(request: AIRequest, apiKey: String): Flow<AIStreamEvent> {
        return callbackFlow {
            val requestBody = buildRequestBody(request)
            val httpRequest = buildHttpRequest(request.model, apiKey, requestBody, stream = true)

            val call = httpClient.newCall(httpRequest)

            trySend(AIStreamEvent.StreamStart)

            val accumulatedContent = StringBuilder()
            var finishReason: String? = null
            var promptTokens: Int? = null
            var completionTokens: Int? = null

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

                            while (reader.readLine().also { line = it } != null) {
                                if (call.isCanceled()) break

                                val currentLine = line ?: continue

                                // Gemini streaming with alt=sse sends "data: {...}" lines
                                if (!currentLine.startsWith("data: ")) continue

                                val data = currentLine.removePrefix("data: ").trim()
                                if (data.isEmpty()) continue

                                try {
                                    val chunk = json.decodeFromString<JsonObject>(data)

                                    // Check for errors in the chunk
                                    chunk["error"]?.jsonObject?.let { error ->
                                        val message = error["message"]?.jsonPrimitive?.contentOrNull
                                            ?: "Unknown Gemini error"
                                        val code = error["code"]?.jsonPrimitive?.intOrNull
                                        trySend(AIStreamEvent.Error(
                                            message,
                                            code?.toString() ?: "gemini_error"
                                        ))
                                        return@use
                                    }

                                    // Extract text content from candidates
                                    val candidates = chunk["candidates"]?.jsonArray
                                    if (candidates != null && candidates.isNotEmpty()) {
                                        val candidate = candidates[0].jsonObject
                                        val content = candidate["content"]?.jsonObject
                                        val parts = content?.get("parts")?.jsonArray

                                        parts?.forEach { part ->
                                            val text = part.jsonObject["text"]?.jsonPrimitive?.contentOrNull
                                            if (!text.isNullOrEmpty()) {
                                                accumulatedContent.append(text)
                                                trySend(AIStreamEvent.ContentDelta(text))
                                            }
                                        }

                                        // Check finish reason
                                        candidate["finishReason"]?.jsonPrimitive?.contentOrNull?.let {
                                            finishReason = it
                                        }

                                        // Check for safety ratings that block content
                                        val safetyRatings = candidate["safetyRatings"]?.jsonArray
                                        safetyRatings?.forEach { rating ->
                                            val ratingObj = rating.jsonObject
                                            val blocked = ratingObj["blocked"]?.jsonPrimitive?.booleanOrNull
                                            if (blocked == true) {
                                                val category = ratingObj["category"]?.jsonPrimitive?.contentOrNull
                                                    ?: "unknown"
                                                trySend(AIStreamEvent.Error(
                                                    "Content blocked by safety filter: $category",
                                                    "content_filter"
                                                ))
                                            }
                                        }
                                    }

                                    // Extract usage metadata
                                    chunk["usageMetadata"]?.jsonObject?.let { usage ->
                                        promptTokens = usage["promptTokenCount"]?.jsonPrimitive?.intOrNull
                                        completionTokens = usage["candidatesTokenCount"]?.jsonPrimitive?.intOrNull
                                    }
                                } catch (e: Exception) {
                                    // Skip malformed chunks
                                    continue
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
            val requestBody = buildRequestBody(request)
            val httpRequest = buildHttpRequest(request.model, apiKey, requestBody, stream = false)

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

    private fun buildRequestBody(request: AIRequest): RequestBody {
        // Gemini separates the system instruction from the conversation contents.
        val (leadingSystem, conversation) = SystemMessageAdapter.split(request.messages)
        val conversationMessages = SystemMessageAdapter.finishGeminiTurn(request.model, conversation)
        val systemParts = leadingSystem
            .map { it.namedContent }


        val body = buildJsonObject {
            // System instruction (top-level)
            if (systemParts.isNotEmpty()) {
                put("system_instruction", buildJsonObject {
                    put("parts", JsonArray(systemParts.map { text ->
                        buildJsonObject { put("text", text) }
                    }))
                })
            }

            // Contents array (user/model turns)
            put("contents", JsonArray(conversationMessages.map { message ->
                buildJsonObject {
                    put("role", mapRole(message.role))
                    put("parts", JsonArray(listOf(
                        buildJsonObject { put("text", message.content) }
                    )))
                }
            }))

            // Generation config
            put("generationConfig", buildJsonObject {
                put("temperature", request.temperature)
                put("maxOutputTokens", request.maxTokens)

                if (request.topP < 1.0f) {
                    put("topP", request.topP)
                }
                if (request.topK != null && request.topK > 0) {
                    put("topK", request.topK)
                }
                if (request.stopSequences.isNotEmpty()) {
                    put("stopSequences", JsonArray(request.stopSequences.map { JsonPrimitive(it) }))
                }
                if (request.frequencyPenalty != 0.0f) {
                    put("frequencyPenalty", request.frequencyPenalty)
                }
                if (request.presencePenalty != 0.0f) {
                    put("presencePenalty", request.presencePenalty)
                }
            })

            // Safety settings - default to BLOCK_NONE for creative fiction use
            put("safetySettings", JsonArray(listOf(
                "HARM_CATEGORY_HARASSMENT",
                "HARM_CATEGORY_HATE_SPEECH",
                "HARM_CATEGORY_SEXUALLY_EXPLICIT",
                "HARM_CATEGORY_DANGEROUS_CONTENT"
            ).map { category ->
                buildJsonObject {
                    put("category", category)
                    put("threshold", "BLOCK_NONE")
                }
            }))

            // Merge extra params
            extraParams?.forEach { (key, value) ->
                put(key, value)
            }
        }

        return json.encodeToString(JsonObject.serializer(), body).toRequestBody(JSON_MEDIA_TYPE)
    }

    private fun buildHttpRequest(
        model: String,
        apiKey: String,
        body: RequestBody,
        stream: Boolean
    ): Request {
        val sanitizedBase = ProviderUrls.root("GEMINI", baseUrl).toString().trimEnd('/')
        val encodedModel = model.trim()

        val url = if (stream) {
            "$sanitizedBase/models/$encodedModel:streamGenerateContent?alt=sse"
        } else {
            "$sanitizedBase/models/$encodedModel:generateContent"
        }

        val builder = Request.Builder()
            .url(url)
            .post(body)
            .header("Content-Type", "application/json")
            .header("x-goog-api-key", apiKey)

        if (stream) {
            builder.header("Accept", "text/event-stream")
        }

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

            // Check for API-level error
            responseJson["error"]?.jsonObject?.let { error ->
                val message = error["message"]?.jsonPrimitive?.contentOrNull ?: "Unknown Gemini error"
                val code = error["code"]?.jsonPrimitive?.intOrNull
                throw AIProviderException(
                    message = message,
                    code = code?.toString() ?: "gemini_error",
                    httpStatus = code
                )
            }

            val candidates = responseJson["candidates"]?.jsonArray
            if (candidates.isNullOrEmpty()) {
                // Check if blocked by prompt feedback
                val promptFeedback = responseJson["promptFeedback"]?.jsonObject
                val blockReason = promptFeedback?.get("blockReason")?.jsonPrimitive?.contentOrNull
                if (blockReason != null) {
                    throw AIProviderException(
                        message = "Prompt blocked by Gemini safety filter: $blockReason",
                        code = "content_filter"
                    )
                }
                return AIResponse(
                    content = "",
                    finishReason = "error",
                    promptTokens = null,
                    completionTokens = null,
                    totalTokens = null,
                    model = null
                )
            }

            val candidate = candidates[0].jsonObject
            val content = candidate["content"]?.jsonObject
            val parts = content?.get("parts")?.jsonArray

            val textContent = parts
                ?.mapNotNull { it.jsonObject["text"]?.jsonPrimitive?.contentOrNull }
                ?.joinToString("")
                ?: ""

            val finishReason = candidate["finishReason"]?.jsonPrimitive?.contentOrNull

            // Check safety ratings for blocking
            candidate["safetyRatings"]?.jsonArray?.forEach { rating ->
                val ratingObj = rating.jsonObject
                if (ratingObj["blocked"]?.jsonPrimitive?.booleanOrNull == true) {
                    val category = ratingObj["category"]?.jsonPrimitive?.contentOrNull ?: "unknown"
                    throw AIProviderException(
                        message = "Response blocked by safety filter: $category",
                        code = "content_filter"
                    )
                }
            }

            val usage = responseJson["usageMetadata"]?.jsonObject
            val promptTokens = usage?.get("promptTokenCount")?.jsonPrimitive?.intOrNull
            val completionTokens = usage?.get("candidatesTokenCount")?.jsonPrimitive?.intOrNull

            AIResponse(
                content = textContent,
                finishReason = mapFinishReason(finishReason),
                promptTokens = promptTokens,
                completionTokens = completionTokens,
                totalTokens = if (promptTokens != null && completionTokens != null) {
                    promptTokens + completionTokens
                } else {
                    usage?.get("totalTokenCount")?.jsonPrimitive?.intOrNull
                },
                model = null // Gemini doesn't echo back the model in the response body
            )
        } catch (e: AIProviderException) {
            throw e
        } catch (e: Exception) {
            throw AIProviderException(
                message = "Failed to parse Gemini response: ${e.message}",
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
            PromptRole.ASSISTANT -> "model"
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
            val status = error?.get("status")?.jsonPrimitive?.contentOrNull

            val errorCode = when (httpStatus) {
                400 -> "bad_request"
                401, 403 -> "invalid_api_key"
                404 -> "model_not_found"
                429 -> "rate_limit"
                500, 502, 503, 504 -> "server_error"
                else -> status ?: "api_error"
            }

            val displayMessage = when (httpStatus) {
                400 -> "Bad request: $message"
                401, 403 -> "Invalid API key. Please check your Gemini provider settings."
                404 -> "Model not found. Check the model name: $message"
                429 -> "Rate limit exceeded. Please wait and try again."
                500, 502, 503 -> "Gemini API is temporarily unavailable. Try again later."
                504 -> "Gemini API request timed out. Try again."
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
            e is java.net.UnknownHostException -> "Cannot reach Gemini API. Check your internet connection."
            e is java.net.ConnectException -> "Connection refused. Check the provider URL: $baseUrl"
            e is javax.net.ssl.SSLException -> "SSL/TLS error connecting to Gemini API."
            e.message?.contains("canceled", ignoreCase = true) == true -> "Request cancelled."
            else -> "Network error: ${e.message}"
        }
    }

    private fun isRetryableNetworkError(e: IOException): Boolean {
        return e is java.net.SocketTimeoutException || e is java.net.ConnectException
    }

    private fun mapFinishReason(reason: String?): String? {
        return when (reason) {
            "STOP" -> "stop"
            "MAX_TOKENS" -> "length"
            "SAFETY" -> "content_filter"
            "RECITATION" -> "content_filter"
            "OTHER" -> "other"
            else -> reason
        }
    }
}
