package ai.sakana.aura.gallery.domain.agent

import java.util.Locale

enum class AgentResponseStyle(val promptGuidance: String) {
    CONCISE("Keep the explanation brief and direct. Prefer short paragraphs and omit unnecessary detail."),
    BALANCED("Use clear, practical detail. Explain important caveats without being unnecessarily long."),
    DETAILED("Give a thorough, well-structured explanation with useful steps and relevant caveats.");

    companion object {
        fun fromStoredValue(value: String?): AgentResponseStyle =
            entries.firstOrNull { it.name == value?.uppercase(Locale.ROOT) } ?: BALANCED
    }
}

/** Bounds and sanitizes user-authored notes before they are included in a model request. */
object AgentMemoryPolicy {
    const val MAX_SAVED_MEMORIES = 30
    const val MAX_MEMORY_LENGTH = 400
    const val MAX_MEMORIES_PER_TURN = 8
    const val MAX_TOTAL_MEMORY_CHARS = 1_800
    const val BEGIN_REFERENCE = "<<<BEGIN_USER_MEMORY_REFERENCE>>>"
    const val END_REFERENCE = "<<<END_USER_MEMORY_REFERENCE>>>"

    fun normalize(content: String): String = content
        .replace(BEGIN_REFERENCE, "[reference marker removed]")
        .replace(END_REFERENCE, "[reference marker removed]")
        .replace(Regex("[\\u0000-\\u0008\\u000B\\u000C\\u000E-\\u001F]"), " ")
        .trim()
        .take(MAX_MEMORY_LENGTH)

    fun boundedForPrompt(memories: List<String>): List<String> {
        val bounded = mutableListOf<String>()
        var remaining = MAX_TOTAL_MEMORY_CHARS
        memories.asSequence().map(::normalize).filter(String::isNotBlank)
            .take(MAX_MEMORIES_PER_TURN).forEach { memory ->
                if (remaining <= 0) return@forEach
                val value = memory.take(remaining)
                if (value.isNotBlank()) bounded += value
                remaining -= value.length
            }
        return bounded
    }
}
