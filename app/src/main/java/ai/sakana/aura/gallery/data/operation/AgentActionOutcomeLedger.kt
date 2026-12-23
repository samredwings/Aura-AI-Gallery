package ai.sakana.aura.gallery.data.operation

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser

/**
 * Durable, privacy-minimal summary of approved tool results across Agent continuation rounds.
 *
 * The encoded ledger lives in the existing operation_jobs.error TEXT field while an operation is
 * active. It stores only counts and tool names, never raw tool payloads, prompts or media URIs.
 */
internal data class AgentActionOutcomeLedger(
    val successfulCount: Int = 0,
    val failedCount: Int = 0,
    val failedTools: List<String> = emptyList(),
) {
    val totalCount: Int get() = successfulCount + failedCount

    val terminalStatus: OperationJobStatus
        get() = when {
            totalCount == 0 -> OperationJobStatus.FAILED
            failedCount == 0 -> OperationJobStatus.SUCCEEDED
            successfulCount == 0 -> OperationJobStatus.FAILED
            else -> OperationJobStatus.PARTIAL
        }

    fun plus(results: List<Pair<String, String>>): AgentActionOutcomeLedger =
        results.fold(this) { current, (tool, rawResult) ->
            if (isSuccessfulEnvelope(rawResult)) {
                current.copy(successfulCount = (current.successfulCount + 1).coerceAtMost(MAX_OUTCOMES))
            } else {
                val safeTool = tool.takeIf { it.matches(TOOL_NAME) } ?: "unknown"
                current.copy(
                    failedCount = (current.failedCount + 1).coerceAtMost(MAX_OUTCOMES),
                    failedTools = (current.failedTools + safeTool).distinct().take(MAX_FAILED_TOOLS),
                )
            }
        }

    fun summary(): String {
        if (totalCount == 0) return "No approved tool results were recorded."
        val failedNames = failedTools.joinToString(", ")
        val suffix = if (failedNames.isBlank()) "" else " Failed tools: $failedNames."
        return when {
            failedCount == 0 -> "$successfulCount approved action(s) succeeded."
            successfulCount == 0 -> "All $failedCount approved action(s) failed.$suffix"
            else -> "$successfulCount approved action(s) succeeded; $failedCount failed.$suffix"
        }
    }

    fun encode(): String = PREFIX + JsonObject().apply {
        addProperty("successful", successfulCount)
        addProperty("failed", failedCount)
        add("failed_tools", JsonArray().apply { failedTools.forEach(::add) })
    }.toString()

    private fun isSuccessfulEnvelope(rawResult: String): Boolean = runCatching {
        val parsed = JsonParser.parseString(rawResult)
        if (!parsed.isJsonObject) return@runCatching false
        val ok = parsed.asJsonObject.get("ok") ?: return@runCatching false
        ok.isJsonPrimitive && ok.asJsonPrimitive.isBoolean && ok.asBoolean
    }.getOrDefault(false)

    companion object {
        private const val PREFIX = "AURA_AGENT_OUTCOMES_V1:"
        private const val MAX_FAILED_TOOLS = 12
        private const val MAX_OUTCOMES = 10_000
        private val TOOL_NAME = Regex("[A-Za-z0-9_]{1,48}")

        fun decode(value: String?): AgentActionOutcomeLedger? {
            if (value?.startsWith(PREFIX) != true) return null
            return runCatching {
                val json = JsonParser.parseString(value.removePrefix(PREFIX)).asJsonObject
                val failedTools = json.getAsJsonArray("failed_tools")
                    ?.mapNotNull { item ->
                        item.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isString }?.asString
                    }
                    .orEmpty()
                    .filter { it.matches(TOOL_NAME) }
                    .distinct()
                    .take(MAX_FAILED_TOOLS)
                AgentActionOutcomeLedger(
                    successfulCount = json.get("successful")?.asInt?.coerceIn(0, MAX_OUTCOMES) ?: 0,
                    failedCount = json.get("failed")?.asInt?.coerceIn(0, MAX_OUTCOMES) ?: 0,
                    failedTools = failedTools,
                )
            }.getOrNull()
        }

        fun displayMessage(value: String?): String? = decode(value)?.summary()

        fun displayDetails(error: String?, message: String?): String {
            val summary = displayMessage(error)
            if (summary == null) {
                return listOfNotNull(
                    message?.takeIf(String::isNotBlank),
                    error?.takeIf(String::isNotBlank)?.takeUnless { it == message },
                ).joinToString(" ").ifBlank { "No additional details." }
            }
            val context = message?.takeIf(String::isNotBlank)?.takeUnless { it == summary }
            return listOfNotNull(summary, context).joinToString(" ")
        }
    }
}
