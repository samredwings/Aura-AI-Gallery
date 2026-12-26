package ai.sakana.aura.gallery.domain.agent

import java.security.MessageDigest

/** A proposed local capability invocation. The model never supplies executable code or URLs. */
data class AgentTaskStepDraft(
    val stepId: String,
    val capabilityId: String,
    val arguments: Map<String, String>,
    val dependsOnStepIds: List<String> = emptyList(),
)

/** A single bounded task composed only of registered Aura capabilities. */
data class AgentTaskPlan(
    val taskId: String,
    val steps: List<AgentTaskStepDraft>,
)

enum class AgentTaskPrecondition {
    EXACT_APPROVED_PROPOSAL,
    CURRENT_GALLERY_PERMISSION_CONTEXT,
    CAPABILITY_AND_ARGUMENTS_REVALIDATED,
    DOWNSTREAM_EXPLICIT_EFFECT_CONSENT,
}

data class ValidatedAgentTaskStep(
    val stepId: String,
    val capability: AgentToolCapability,
    val request: AgentToolRequest,
    val dependsOnStepIds: List<String>,
    val riskTier: AgentRiskClass,
    val requiredPreconditions: Set<AgentTaskPrecondition>,
    val postcondition: String,
    val idempotencyKey: String,
    /** SHA-256 of canonical arguments; raw user text and media references are not persisted. */
    val argumentsSha256: String,
)

data class ValidatedAgentTaskPlan(
    val taskId: String,
    val steps: List<ValidatedAgentTaskStep>,
)

sealed interface AgentTaskPlanValidation {
    data class Valid(val plan: ValidatedAgentTaskPlan) : AgentTaskPlanValidation
    data class Rejected(val reason: String, val failedStepId: String? = null) : AgentTaskPlanValidation
}

/**
 * Validates the complete proposal before the first worker can run.
 *
 * Capability risk and postconditions are derived from the compiled allowlist, never accepted from
 * model output. Dependencies are topologically sorted with stable source ordering. Executable
 * actions remain Kotlin handlers behind Aura's existing exact-proposal approval claim.
 */
object AgentTaskPlanValidator {
    const val MAX_STEPS = 40
    private val SAFE_ID = Regex("[A-Za-z0-9_-]{1,80}")

    fun sequential(taskId: String, steps: List<AgentTaskStepDraft>): AgentTaskPlan =
        AgentTaskPlan(
            taskId = taskId,
            steps = steps.mapIndexed { index, step ->
                step.copy(dependsOnStepIds = if (index == 0) emptyList() else listOf(steps[index - 1].stepId))
            },
        )

    fun validate(plan: AgentTaskPlan): AgentTaskPlanValidation {
        if (!SAFE_ID.matches(plan.taskId)) {
            return AgentTaskPlanValidation.Rejected("Aura rejected the task because its identifier is invalid.")
        }
        if (plan.steps.isEmpty() || plan.steps.size > MAX_STEPS) {
            return AgentTaskPlanValidation.Rejected("Aura task plans must contain between 1 and $MAX_STEPS steps.")
        }
        val duplicateId = plan.steps.groupingBy(AgentTaskStepDraft::stepId).eachCount()
            .entries.firstOrNull { it.value > 1 }?.key
        if (duplicateId != null) {
            return AgentTaskPlanValidation.Rejected("Aura rejected a task containing duplicate step identifiers.", duplicateId)
        }
        val indexById = plan.steps.mapIndexed { index, step -> step.stepId to index }.toMap()
        val validatedById = LinkedHashMap<String, ValidatedAgentTaskStep>()

        for (step in plan.steps) {
            if (!SAFE_ID.matches(step.stepId)) {
                return AgentTaskPlanValidation.Rejected("Aura rejected a task step with an invalid identifier.", step.stepId)
            }
            if (step.dependsOnStepIds.size != step.dependsOnStepIds.distinct().size) {
                return AgentTaskPlanValidation.Rejected("Aura rejected a task step with duplicate dependencies.", step.stepId)
            }
            if (step.stepId in step.dependsOnStepIds) {
                return AgentTaskPlanValidation.Rejected("Aura rejected a task step that depends on itself.", step.stepId)
            }
            val missingDependency = step.dependsOnStepIds.firstOrNull { it !in indexById }
            if (missingDependency != null) {
                return AgentTaskPlanValidation.Rejected("Aura rejected a task with an unknown step dependency.", step.stepId)
            }

            val capability = AgentCapabilityRegistry.find(step.capabilityId)
                ?: return AgentTaskPlanValidation.Rejected("Aura rejected an unsupported capability.", step.stepId)
            if (AgentToolArgumentPolicy.validationError(step.capabilityId, step.arguments) != null) {
                return AgentTaskPlanValidation.Rejected("Aura rejected invalid arguments for a task capability.", step.stepId)
            }
            val request = AgentToolRequestParser.parse(step.capabilityId, step.arguments)
                ?: return AgentTaskPlanValidation.Rejected("Aura could not create a safe typed request for a task capability.", step.stepId)
            if (request.tool != capability.tool) {
                return AgentTaskPlanValidation.Rejected("Aura rejected a task capability/request mismatch.", step.stepId)
            }

            val preconditions = linkedSetOf(
                AgentTaskPrecondition.EXACT_APPROVED_PROPOSAL,
                AgentTaskPrecondition.CURRENT_GALLERY_PERMISSION_CONTEXT,
                AgentTaskPrecondition.CAPABILITY_AND_ARGUMENTS_REVALIDATED,
            )
            if (capability.risk == AgentRiskClass.EXTERNAL_TRANSFER) {
                preconditions += AgentTaskPrecondition.DOWNSTREAM_EXPLICIT_EFFECT_CONSENT
            }
            validatedById[step.stepId] = ValidatedAgentTaskStep(
                stepId = step.stepId,
                capability = capability,
                request = request,
                dependsOnStepIds = step.dependsOnStepIds.toList(),
                riskTier = capability.risk,
                requiredPreconditions = preconditions,
                postcondition = capability.postcondition,
                idempotencyKey = step.stepId,
                argumentsSha256 = hashArguments(step.arguments),
            )
        }

        // Stable Kahn topological sort: steps that are independent retain their proposal order.
        val ordered = ArrayList<ValidatedAgentTaskStep>(plan.steps.size)
        val completed = mutableSetOf<String>()
        while (ordered.size < plan.steps.size) {
            val ready = plan.steps
                .filter { it.stepId !in completed && it.dependsOnStepIds.all(completed::contains) }
                .sortedBy { indexById.getValue(it.stepId) }
            if (ready.isEmpty()) {
                val cyclic = plan.steps.firstOrNull { it.stepId !in completed }?.stepId
                return AgentTaskPlanValidation.Rejected("Aura rejected a task containing cyclic step dependencies.", cyclic)
            }
            ready.forEach { draft ->
                completed += draft.stepId
                ordered += validatedById.getValue(draft.stepId)
            }
        }
        return AgentTaskPlanValidation.Valid(ValidatedAgentTaskPlan(plan.taskId, ordered))
    }

    private fun hashArguments(arguments: Map<String, String>): String {
        // Length-prefix keys and values to avoid ambiguous concatenations and key-order variance.
        val canonical = arguments.toSortedMap().entries.joinToString(separator = "") { (key, value) ->
            "${key.length}:$key${value.length}:$value"
        }
        return MessageDigest.getInstance("SHA-256")
            .digest(canonical.toByteArray(Charsets.UTF_8))
            .joinToString("") { byte -> "%02x".format(byte.toInt() and 0xff) }
    }
}
