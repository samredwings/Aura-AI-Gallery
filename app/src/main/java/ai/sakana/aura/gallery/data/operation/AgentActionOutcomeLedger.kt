package ai.sakana.aura.gallery.data.operation

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser

enum class AgentActionStepStatus {
    PENDING, RUNNING, SUCCEEDED, FAILED, EDITOR_HANDOFF, CONFIRMATION_REQUIRED, SKIPPED, INTERRUPTED;

    val isFinished: Boolean
        get() = this in setOf(SUCCEEDED, FAILED, EDITOR_HANDOFF, CONFIRMATION_REQUIRED, SKIPPED, INTERRUPTED)
}

data class AgentActionStep(
    val actionId: String,
    val sequence: Int,
    val tool: String,
    val status: AgentActionStepStatus = AgentActionStepStatus.PENDING,
    val summary: String = "",
)

internal data class AgentActionOutcomeLedger(
    val successfulCount: Int = 0,
    val failedCount: Int = 0,
    val failedTools: List<String> = emptyList(),
    val steps: List<AgentActionStep> = emptyList(),
) {
    val totalCount: Int get() = successfulCount + failedCount

    val terminalStatus: OperationJobStatus
        get() = when {
            totalCount == 0 -> OperationJobStatus.FAILED
            failedCount == 0 -> OperationJobStatus.SUCCEEDED
            successfulCount == 0 -> OperationJobStatus.FAILED
            else -> OperationJobStatus.PARTIAL
        }

    fun appendPlan(newSteps: List<AgentActionStep>): AgentActionOutcomeLedger {
        if (newSteps.isEmpty()) return this
        val knownIds = steps.mapTo(mutableSetOf(), AgentActionStep::actionId)
        val appended = newSteps.filter { it.actionId !in knownIds }
        return copy(steps = (steps + appended).takeLast(MAX_STEPS))
    }

    fun updateStep(actionId: String, status: AgentActionStepStatus, summary: String = ""): AgentActionOutcomeLedger {
        val updated = steps.map { step ->
            if (step.actionId == actionId) step.copy(status = status, summary = summary.take(MAX_STEP_SUMMARY)) else step
        }
        val successful = updated.count { it.status in SUCCESS_STATUSES }
        val failed = updated.count { it.status == AgentActionStepStatus.FAILED }
        val failedNames = updated.asSequence()
            .filter { it.status == AgentActionStepStatus.FAILED }
            .map(AgentActionStep::tool)
            .distinct()
            .take(MAX_FAILED_TOOLS)
            .toList()
        return copy(
            successfulCount = if (updated.isNotEmpty()) successful else successfulCount,
            failedCount = if (updated.isNotEmpty()) failed else failedCount,
            failedTools = if (updated.isNotEmpty()) failedNames else failedTools,
            steps = updated,
        )
    }

    fun markInterruptedByProcessDeath(): AgentActionOutcomeLedger {
        if (steps.isEmpty()) return this
        val recovered = steps.map { step ->
            when (step.status) {
                AgentActionStepStatus.RUNNING -> step.copy(
                    status = AgentActionStepStatus.INTERRUPTED,
                    summary = "App restarted while this step was running",
                )
                AgentActionStepStatus.PENDING -> step.copy(
                    status = AgentActionStepStatus.SKIPPED,
                    summary = "Not started before app restart",
                )
                else -> step
            }
        }
        return copy(steps = recovered)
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
        if (steps.isNotEmpty()) {
            val completed = steps.count { it.status in SUCCESS_STATUSES }
            val failed = steps.count { it.status == AgentActionStepStatus.FAILED }
            val skipped = steps.count { it.status == AgentActionStepStatus.SKIPPED }
            val interrupted = steps.count { it.status == AgentActionStepStatus.INTERRUPTED }
            val pending = steps.count { it.status in setOf(AgentActionStepStatus.PENDING, AgentActionStepStatus.RUNNING) }
            return buildList {
                add("${completed}/${steps.size} plan step(s) completed.")
                if (failed > 0) add("${failed} failed.")
                if (skipped > 0) add("${skipped} not run.")
                if (interrupted > 0) add("${interrupted} interrupted; outcome may need review.")
                if (pending > 0) add("${pending} still pending.")
            }.joinToString(" ")
        }
        if (totalCount == 0) return "No approved tool results were recorded."
        val failedNames = failedTools.joinToString(", ")
        val suffix = if (failedNames.isBlank()) "" else " Failed tools: $failedNames."
        return when {
            failedCount == 0 -> "${successfulCount} approved action(s) succeeded."
            successfulCount == 0 -> "All ${failedCount} approved action(s) failed.${suffix}"
            else -> "${successfulCount} approved action(s) succeeded; ${failedCount} failed.${suffix}"
        }
    }

    fun encode(): String = PREFIX_V2 + JsonObject().apply {
        addProperty("successful", successfulCount)
        addProperty("failed", failedCount)
        add("failed_tools", JsonArray().apply { failedTools.forEach(::add) })
        add("steps", JsonArray().apply {
            steps.forEach { step ->
                add(JsonObject().apply {
                    addProperty("id", step.actionId)
                    addProperty("sequence", step.sequence)
                    addProperty("tool", step.tool)
                    addProperty("status", step.status.name)
                    addProperty("summary", step.summary)
                })
            }
        })
    }.toString()

    private fun isSuccessfulEnvelope(rawResult: String): Boolean = runCatching {
        val parsed = JsonParser.parseString(rawResult)
        if (!parsed.isJsonObject) return@runCatching false
        val ok = parsed.asJsonObject.get("ok") ?: return@runCatching false
        ok.isJsonPrimitive && ok.asJsonPrimitive.isBoolean && ok.asBoolean
    }.getOrDefault(false)

    companion object {
        private const val PREFIX_V1 = "AURA_AGENT_OUTCOMES_V1:"
        private const val PREFIX_V2 = "AURA_AGENT_OUTCOMES_V2:"
        private const val MAX_FAILED_TOOLS = 12
        private const val MAX_OUTCOMES = 10_000
        private const val MAX_STEPS = 40
        private const val MAX_STEP_SUMMARY = 120
        private val TOOL_NAME = Regex("[A-Za-z0-9_]{1,48}")
        private val SUCCESS_STATUSES = setOf(
            AgentActionStepStatus.SUCCEEDED,
            AgentActionStepStatus.EDITOR_HANDOFF,
            AgentActionStepStatus.CONFIRMATION_REQUIRED,
        )

        fun decode(value: String?): AgentActionOutcomeLedger? {
            val payload = when {
                value?.startsWith(PREFIX_V2) == true -> value.removePrefix(PREFIX_V2)
                value?.startsWith(PREFIX_V1) == true -> value.removePrefix(PREFIX_V1)
                else -> return null
            }
            return runCatching {
                val json = JsonParser.parseString(payload).asJsonObject
                val failedTools = json.getAsJsonArray("failed_tools")
                    ?.mapNotNull { item ->
                        item.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isString }?.asString
                    }
                    .orEmpty().filter { it.matches(TOOL_NAME) }.distinct().take(MAX_FAILED_TOOLS)
                val steps = json.getAsJsonArray("steps")?.mapNotNull { item ->
                    runCatching {
                        val step = item.asJsonObject
                        val id = step.get("id")?.asString?.takeIf(String::isNotBlank) ?: return@runCatching null
                        val tool = step.get("tool")?.asString?.takeIf { it.matches(TOOL_NAME) } ?: return@runCatching null
                        val status = step.get("status")?.asString?.let { runCatching { AgentActionStepStatus.valueOf(it) }.getOrNull() }
                            ?: return@runCatching null
                        AgentActionStep(
                            actionId = id.take(80),
                            sequence = step.get("sequence")?.asInt?.coerceIn(0, MAX_STEPS) ?: 0,
                            tool = tool,
                            status = status,
                            summary = step.get("summary")?.asString.orEmpty().take(MAX_STEP_SUMMARY),
                        )
                    }.getOrNull()
                }.orEmpty().takeLast(MAX_STEPS)
                AgentActionOutcomeLedger(
                    successfulCount = json.get("successful")?.asInt?.coerceIn(0, MAX_OUTCOMES) ?: 0,
                    failedCount = json.get("failed")?.asInt?.coerceIn(0, MAX_OUTCOMES) ?: 0,
                    failedTools = failedTools,
                    steps = steps,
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
