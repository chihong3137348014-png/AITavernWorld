package com.aitavern.world.domain.engine.regex

import com.aitavern.world.domain.engine.prompt.PresetMacroSession
import com.aitavern.world.domain.model.ChatMessage
import com.aitavern.world.domain.model.MessageRole
import com.aitavern.world.domain.model.StRegexScript

/**
 * Applies SillyTavern regex rules to chat content at the two points where
 * SillyTavern applies them.
 *
 * Mirrors D:/SillyTavern/public/script.js:
 *  - prompt path  (script.js:4445)  { isPrompt: true, depth }
 *  - display path (script.js:1809)  { isMarkdown: true, depth }
 *
 * Depth semantics follow SillyTavern exactly: depth counts backwards from the
 * newest message, so the newest message has depth 0. A message at index i of n
 * therefore has depth (n - i - 1).
 */
object StRegexApplier {

    /** Which side of the conversation the text is travelling towards. */
    enum class Channel { PROMPT, DISPLAY }

    /**
     * Rewrites a single message for the prompt channel.
     *
     * @param scripts      Rules that apply to the world.
     * @param content      Raw message text.
     * @param depth        Distance from the newest message (0 = newest).
     * @param role         Who sent the message; decides the placement value.
     */
    fun forPrompt(
        scripts: List<StRegexScript>,
        content: String,
        depth: Int,
        role: MessageRole,
        macros: PresetMacroSession? = null,
    ): String {
        if (role != MessageRole.USER && role != MessageRole.ASSISTANT) return content
        val placement = when (role) {
            MessageRole.USER -> StRegexEngine.Placement.USER_INPUT
            else -> StRegexEngine.Placement.AI_OUTPUT
        }
        val ctx = StRegexEngine.Context(placement, isPrompt = true, depth = depth, macros = macros)
        val source = StRegexEngine.apply(scripts, content, StRegexEngine.Context(placement, macros = macros)).text
        return StRegexEngine.apply(scripts, source, ctx).text
    }

    /** Replays ordinary rules on the stored original, then applies display rules. */
    fun forDisplay(
        scripts: List<StRegexScript>,
        content: String,
        depth: Int?,
        role: MessageRole
    ): String {
        if (role != MessageRole.USER && role != MessageRole.ASSISTANT) return content
        val placement = when (role) {
            MessageRole.USER -> StRegexEngine.Placement.USER_INPUT
            else -> StRegexEngine.Placement.AI_OUTPUT
        }
        val ctx = StRegexEngine.Context(placement, isMarkdown = true, depth = depth)
        val source = StRegexEngine.apply(scripts, content, StRegexEngine.Context(placement)).text
        return StRegexEngine.apply(scripts, source, ctx).text
    }

    /**
     * Rewrites a whole history for the prompt channel.
     *
     * The list must be oldest-first, which is how ChatEngine.getChatHistory
     * returns it (messageDao.getLatest is newest-first and gets reversed).
     */
    fun historyForPrompt(
        scripts: List<StRegexScript>,
        history: List<ChatMessage>,
        depthOffset: Int = 0,
        macros: PresetMacroSession? = null,
    ): List<ChatMessage> {
        if (scripts.isEmpty() || history.isEmpty()) return history
        var depth = history.count { it.role == MessageRole.USER || it.role == MessageRole.ASSISTANT } - 1 + depthOffset
        return history.map { message ->
            if (message.role != MessageRole.USER && message.role != MessageRole.ASSISTANT) return@map message
            val rewritten = forPrompt(scripts, message.content, depth--, message.role, macros)
            if (rewritten == message.content) message else message.copy(content = rewritten)
        }
    }

    /**
     * Rewrites the user's own input before it enters the prompt.
     * User input is the newest item, so its depth is 0.
     */
    fun userInput(scripts: List<StRegexScript>, content: String, macros: PresetMacroSession? = null): String {
        if (scripts.isEmpty()) return content
        return forPrompt(scripts, content, 0, MessageRole.USER, macros)
    }

    /** World-info rules run after entry activation, using insertion depth only. */
    fun worldInfo(scripts: List<StRegexScript>, content: String, depth: Int?, macros: PresetMacroSession? = null): String {
        val ctx = StRegexEngine.Context(StRegexEngine.Placement.WORLD_INFO, isPrompt = true, depth = depth, macros = macros)
        return StRegexEngine.apply(scripts, content, ctx).text
    }
}
