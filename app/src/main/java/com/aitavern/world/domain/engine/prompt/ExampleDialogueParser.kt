package com.aitavern.world.domain.engine.prompt

import com.aitavern.world.domain.model.PromptMessage
import com.aitavern.world.domain.model.PromptRole

/** Port of ST 1.18.0 parseMesExamples/parseExampleIntoIndividual, single-character mode.
 * Source commit 8172dcd, public/script.js and public/scripts/openai.js.
 * OpenAI examples are system messages with example_user/example_assistant names. */
object ExampleDialogueParser {
    fun parse(text: String, userName: String, characterName: String): List<List<PromptMessage>> {
        if (text.isBlank()) return emptyList()
        return text.split(Regex("<START>", RegexOption.IGNORE_CASE)).mapNotNull { block ->
            val result = mutableListOf<PromptMessage>()
            val lines = mutableListOf<String>()
            var speaker: String? = null
            var isUser = false
            fun flush() {
                val name = speaker ?: return
                val content = lines.joinToString("\n").replaceFirst("$name:", "").trim()
                result += PromptMessage(PromptRole.SYSTEM, content,
                    if (isUser) "example_user" else "example_assistant", name)
                lines.clear()
            }
            for (line in block.trim().lines()) {
                val next = when {
                    line.startsWith("$userName:") -> userName
                    line.startsWith("$characterName:") -> characterName
                    else -> null
                }
                if (next != null) {
                    val nextIsUser = next == userName
                    if (speaker != null && nextIsUser != isUser) flush()
                    speaker = next; isUser = nextIsUser
                }
                lines += line
            }
            flush()
            result.takeIf { it.isNotEmpty() }
        }
    }
}
