package com.aitavern.world.domain.engine.ai

import com.aitavern.world.domain.model.AIRequest
import com.aitavern.world.domain.model.AIResponse
import com.aitavern.world.domain.model.AIStreamEvent
import kotlinx.coroutines.flow.Flow

/**
 * AI PROVIDER - Abstract interface for all AI provider implementations.
 *
 * Each provider handles:
 * - API request formatting (prompt structure, headers, auth)
 * - SSE stream parsing (provider-specific event formats)
 * - Error mapping (API errors → AIStreamEvent.Error)
 * - Token counting from API responses
 *
 * Providers do NOT:
 * - Store API keys (received per-call, already decrypted)
 * - Manage provider configuration (that's AIEngine's job via AIProviderEntity)
 * - Handle retries or fallback (that's AIEngine's responsibility)
 *
 * Flow:
 *   AIEngine → resolves provider + decrypts key → AIProvider.generate(request, apiKey)
 */
interface AIProvider {

    /**
     * Generate a streaming response from the AI provider.
     *
     * Emits [AIStreamEvent] items in order:
     *   StreamStart → ContentDelta* → ContentComplete → StreamEnd
     *
     * On error at any point:
     *   StreamStart? → ContentDelta* → Error → StreamEnd
     *
     * The flow is cancellable - cancelling the collecting coroutine will
     * close the underlying HTTP connection and stop the stream.
     *
     * @param request The AI generation request with messages, model, and parameters.
     * @param apiKey The decrypted API key for authentication.
     * @return A cold Flow of stream events. Collection starts the HTTP request.
     */
    suspend fun generate(request: AIRequest, apiKey: String): Flow<AIStreamEvent>

    /**
     * Generate a blocking (non-streaming) response from the AI provider.
     *
     * Makes a single HTTP request with stream=false and returns the complete response.
     * This is more efficient for short responses where streaming overhead isn't needed.
     *
     * @param request The AI generation request (stream flag is overridden to false).
     * @param apiKey The decrypted API key for authentication.
     * @return The complete AI response with content and token usage.
     * @throws AIProviderException on network, API, or parsing errors.
     */
    suspend fun generateBlocking(request: AIRequest, apiKey: String): AIResponse

    /**
     * Get the provider type identifier.
     *
     * @return One of: OPENAI, ANTHROPIC, GEMINI, OPENAI_COMPATIBLE, CUSTOM
     */
    fun getProviderType(): String
}

/**
 * Exception thrown by AI providers for recoverable and non-recoverable errors.
 *
 * @param message Human-readable error description.
 * @param code Machine-readable error code (e.g., "rate_limit", "invalid_api_key", "model_not_found").
 * @param httpStatus The HTTP status code from the API, if available.
 * @param isRetryable Whether the caller should attempt a retry.
 * @param cause The underlying exception, if any.
 */
class AIProviderException(
    override val message: String,
    val code: String? = null,
    val httpStatus: Int? = null,
    val isRetryable: Boolean = false,
    override val cause: Throwable? = null
) : Exception(message, cause)
