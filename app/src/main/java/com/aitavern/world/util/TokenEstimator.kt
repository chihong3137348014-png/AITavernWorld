package com.aitavern.world.util

/**
 * Token count estimation for prompt budget management.
 *
 * Uses a heuristic approach since exact tokenization
 * depends on the specific model's tokenizer.
 *
 * Rough rules:
 * - English: ~4 characters per token, ~1.3 tokens per word
 * - CJK (Chinese/Japanese/Korean): ~2 characters per token
 * - Mixed content: blended estimate
 */
object TokenEstimator {

    /**
     * Estimate token count for a text string.
     */
    fun estimate(text: String): Int {
        if (text.isBlank()) return 0

        var cjkChars = 0
        var otherChars = 0

        for (char in text) {
            if (isCJK(char)) {
                cjkChars++
            } else {
                otherChars++
            }
        }

        // CJK: ~1.5 tokens per character (conservative)
        // Latin/other: ~4 characters per token
        val cjkTokens = (cjkChars * 1.5).toInt()
        val otherTokens = otherChars / 4

        return maxOf(1, cjkTokens + otherTokens)
    }

    /**
     * Check if a character is CJK (Chinese/Japanese/Korean).
     */
    private fun isCJK(char: Char): Boolean {
        val code = char.code
        return (code in 0x4E00..0x9FFF) ||   // CJK Unified Ideographs
               (code in 0x3400..0x4DBF) ||   // CJK Unified Ideographs Extension A
               (code in 0x3000..0x303F) ||   // CJK Symbols and Punctuation
               (code in 0x3040..0x309F) ||   // Hiragana
               (code in 0x30A0..0x30FF) ||   // Katakana
               (code in 0xAC00..0xD7AF)      // Hangul Syllables
    }

    /**
     * Truncate text to fit within a token budget.
     */
    fun truncateToFit(text: String, maxTokens: Int): String {
        if (estimate(text) <= maxTokens) return text

        // Binary search for the right length
        var low = 0
        var high = text.length
        while (low < high) {
            val mid = (low + high + 1) / 2
            if (estimate(text.substring(0, mid)) <= maxTokens) {
                low = mid
            } else {
                high = mid - 1
            }
        }

        return if (low < text.length) {
            text.substring(0, low).trimEnd() + "..."
        } else {
            text
        }
    }
}
