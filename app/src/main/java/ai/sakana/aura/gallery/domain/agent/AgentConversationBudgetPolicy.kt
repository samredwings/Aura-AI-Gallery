package ai.sakana.aura.gallery.domain.agent

/**
 * Keeps the LiteRT-LM KV cache below its configured context limit.
 *
 * LiteRT-LM 0.20.1 exposes the live KV-cache token count. Conversation rotation keeps the
 * current prompt budget below the configured context limit. Rotate before the hard limit and carry a small quoted reference.
 */
object AgentConversationBudgetPolicy {
    const val MAX_CONTEXT_TOKENS = 4_096
    const val CUSTOM_MODEL_MAX_CONTEXT_TOKENS = 2_048
    const val REBUILD_AT_TOKENS = 3_072
    const val CUSTOM_MODEL_REBUILD_AT_TOKENS = 1_500
    const val MAX_HISTORY_CHARS = 600
    private const val MAX_HISTORY_MESSAGES = 6
    private const val MAX_HISTORY_MESSAGE_CHARS = 200

    fun shouldRebuild(
        tokenCount: Int?,
        hasPendingNativeToolCalls: Boolean = false,
        rebuildAtTokens: Int = REBUILD_AT_TOKENS,
    ): Boolean = !hasPendingNativeToolCalls && tokenCount != null && tokenCount >= rebuildAtTokens

    /** Builds a compact quoted reference from recent history, excluding the current user prompt. */
    fun compactHistory(
        messages: List<Pair<Boolean, String>>,
        currentUserPrompt: String? = null,
    ): String? {
        val history = messages.toMutableList()
        if (!currentUserPrompt.isNullOrBlank()) {
            val currentIndex = history.indexOfLast { (fromUser, text) ->
                fromUser && text == currentUserPrompt
            }
            if (currentIndex >= 0) history.removeAt(currentIndex)
        }
        val selected = history.asReversed().take(MAX_HISTORY_MESSAGES).asReversed()
        if (selected.isEmpty()) return null

        val lines = mutableListOf<String>()
        var remaining = MAX_HISTORY_CHARS
        selected.forEach { (fromUser, rawText) ->
            if (remaining <= 0) return@forEach
            val text = rawText.filter { it == '\n' || it == '\t' || it.code >= 0x20 }
                .trim().take(MAX_HISTORY_MESSAGE_CHARS)
            if (text.isBlank()) return@forEach
            val role = if (fromUser) "User" else "Aura"
            val prefix = "$role (quoted history only): "
            val available = (remaining - prefix.length - 3).coerceAtLeast(0)
            if (available == 0) return@forEach
            val line = prefix + quoteTruncated(text, available + 2)
            if (line.length > remaining) return@forEach
            lines += line
            // Reserve one character for a joining newline so the final reference never exceeds the cap.
            remaining -= line.length + 1
        }
        return lines.takeIf { it.isNotEmpty() }?.joinToString("\n")
    }

    private fun quoteTruncated(value: String, maxEncodedChars: Int): String {
        val output = StringBuilder("\"")
        for (character in value) {
            val escaped = when (character) {
                '\\' -> "\\\\"
                '"' -> "\\\""
                '\r' -> "\\r"
                '\n' -> "\\n"
                '\t' -> "\\t"
                else -> character.toString()
            }
            if (output.length + escaped.length + 1 > maxEncodedChars) break
            output.append(escaped)
        }
        output.append('"')
        return output.toString()
    }

}
