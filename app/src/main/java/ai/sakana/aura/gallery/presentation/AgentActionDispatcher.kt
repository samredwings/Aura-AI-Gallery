package ai.sakana.aura.gallery.presentation

import ai.sakana.aura.gallery.domain.agent.AgentExecutionClass
import ai.sakana.aura.gallery.domain.agent.AgentTaskPlanValidation
import ai.sakana.aura.gallery.domain.agent.AgentTaskPlanValidator
import ai.sakana.aura.gallery.domain.agent.AgentTaskStepDraft
import ai.sakana.aura.gallery.domain.agent.AgentToolRequest
import ai.sakana.aura.gallery.domain.agent.ValidatedAgentTaskStep
import ai.sakana.aura.gallery.data.operation.AgentActionStep
import ai.sakana.aura.gallery.data.operation.AgentActionStepStatus
import ai.sakana.aura.gallery.domain.agent.AgentToolResultEnvelope
import ai.sakana.aura.gallery.domain.agent.ShotSequence
import ai.sakana.aura.gallery.domain.model.MediaItem
import ai.sakana.aura.gallery.domain.recognition.DetectedFace
import ai.sakana.aura.gallery.platform.MediaAccessLevel
import kotlinx.coroutines.CancellationException

/** UI effects required by gallery actions. Compose owns the state; dispatch logic does not. */
internal data class AgentActionCallbacks(
    val requestNavigation: (String) -> String = { error("Gallery navigation is unavailable.") },
    val openLatestMedia: (MediaItem) -> Unit = { error("The media viewer is unavailable.") },
    val markEditJobEditorOpened: suspend (String, String) -> Boolean = { _, _ -> false },
    val openAiErase: (String, MediaItem, String) -> Unit = { _, _, _ -> error("AI Erase is unavailable.") },
    val openToneEditor: (String, MediaItem) -> Unit = { _, _ -> error("The tone editor is unavailable.") },
    val openVideoEditor: (String, MediaItem) -> Unit = { _, _ -> error("Video Studio is unavailable.") },
    val refreshLibrary: () -> Unit = { error("Library refresh is unavailable.") },
    val selectAnalysisDestination: (String) -> Unit = { error("The analysis destination is unavailable.") },
    val analyzeLibrary: (List<MediaItem>) -> Unit = { error("Library analysis is unavailable.") },
    val openOptimize: () -> Unit = { error("Duplicate review is unavailable.") },
    val scanDuplicates: (String, Set<String>) -> Unit = { _, _ -> error("Duplicate scanning is unavailable.") },
    val findContinuationShotSuggestions: suspend () -> List<ShotSequence> = { emptyList() },
    val updateContinuationShotSuggestions: (List<ShotSequence>) -> Unit = { error("Continuation review is unavailable.") },
    val saveAiSet: suspend (String, List<String>, Set<String>) -> Unit = { _, _, _ -> error("Saving an AI Set is unavailable.") },
    val showTrashConfirmation: (List<MediaItem>) -> Unit = { error("Trash confirmation is unavailable.") },
    val restoreFromTrash: (List<MediaItem>) -> Unit = { error("Restore is unavailable.") },
    val openSettings: () -> Unit = { error("Settings navigation is unavailable.") },
    val queueWebSearch: (String) -> Unit = { error("Web search confirmation is unavailable.") },
    val failEditJob: (String, String) -> Unit = { _, _ -> },
)

/** A snapshot of the permission-filtered gallery state needed for one approved action batch. */
internal data class AgentActionDispatchContext(
    val visibleItems: List<MediaItem> = emptyList(),
    val latestVisibleItems: List<MediaItem> = visibleItems,
    val visibleTrashedItems: List<MediaItem> = emptyList(),
    val selectedContentUris: Set<String> = emptySet(),
    val access: MediaAccessLevel = MediaAccessLevel.FULL,
    val latestAccess: MediaAccessLevel = access,
    val detectedFaces: List<DetectedFace> = emptyList(),
    val recognitionInProgress: Boolean = false,
    val duplicateScanInProgress: Boolean = false,
    val agentContextMedia: MediaItem? = null,
    val continuationShotSuggestions: List<ShotSequence> = emptyList(),
    val webSearchPrivateValues: Collection<String> = emptyList(),
    val pendingWebSearchQuery: String? = null,
    val callbacks: AgentActionCallbacks = AgentActionCallbacks(),
)

/**
 * Executes the current single-agent allowlist after approval. It is deliberately independent of
 * Compose and receives only the current permission-filtered media snapshot plus UI callbacks.
 * Persisted proposals are revalidated here so old rows cannot bypass the latest argument policy.
 */
internal enum class AgentActionStopReason { COMPLETED, FAILED, EDITOR_HANDOFF, CONFIRMATION_REQUIRED }

internal data class AgentActionBatchResult(
    val results: List<Pair<String, String>>,
    val stopReason: AgentActionStopReason,
    val stoppedActionId: String? = null,
)

internal class AgentActionDispatcher {
    suspend fun execute(
        actions: List<PendingAgentAction>,
        context: AgentActionDispatchContext,
        onStepUpdate: (AgentActionStep) -> Unit = {},
    ): AgentActionBatchResult {
        if (actions.isEmpty()) return AgentActionBatchResult(emptyList(), AgentActionStopReason.COMPLETED)

        // Validate every capability, argument schema and dependency before the first worker runs.
        val validation = AgentTaskPlanValidator.validate(
            AgentTaskPlanValidator.sequential(
                taskId = "approved-action-plan",
                steps = actions.map { AgentTaskStepDraft(it.id, it.tool, it.arguments) },
            ),
        )
        if (validation is AgentTaskPlanValidation.Rejected) {
            val failedAction = actions.firstOrNull { it.id == validation.failedStepId } ?: actions.first()
            actions.forEachIndexed { index, action ->
                val failed = action.id == failedAction.id
                onStepUpdate(
                    AgentActionStep(
                        actionId = action.id,
                        sequence = index,
                        tool = action.tool,
                        status = if (failed) AgentActionStepStatus.FAILED else AgentActionStepStatus.SKIPPED,
                        summary = if (failed) "Task plan rejected before execution" else "Not run because the complete task plan failed validation",
                    ),
                )
            }
            val failure = ai.sakana.aura.gallery.domain.agent.AgentActionFailure(failedAction.tool, validation.reason)
            return AgentActionBatchResult(
                results = listOf(failedAction.tool to AgentToolResultEnvelope.encode(failure)),
                stopReason = AgentActionStopReason.FAILED,
                stoppedActionId = failedAction.id,
            )
        }
        val validatedSteps = (validation as AgentTaskPlanValidation.Valid).plan.steps
        val actionsById = actions.associateBy(PendingAgentAction::id)
        val executionActions = validatedSteps.map { step -> actionsById.getValue(step.stepId) }
        val originalPrompt = executionActions.first().originalUserPrompt
        val results = ArrayList<Pair<String, String>>(executionActions.size)
        var stopReason = AgentActionStopReason.COMPLETED
        var stoppedActionId: String? = null

        for ((index, plannedStep) in validatedSteps.withIndex()) {
            val action = executionActions[index]
            val capability = plannedStep.capability
            val request = plannedStep.request
            val specialist = AgentSpecialistRegistry.find(action.tool)
            val delegationSummary = specialist?.let { "Delegating to ${it.displayName} specialist" } ?: "Validating capability"
            onStepUpdate(plannedStep.toActionStep(index, AgentActionStepStatus.RUNNING, delegationSummary))
            val typedResult = try {
                if (capability == null || specialist == null || request == null || request.tool != action.tool) {
                    error("Aura rejected this saved action because its arguments are no longer valid. Ask Aura to prepare them again.")
                }
                if (specialist == null) error("No local employee is registered for this capability.")
                val value = executeOne(action, request, originalPrompt, context)
                AgentToolResultEnvelope.parseSuccess(action.tool, value)
            } catch (cancelled: CancellationException) {
                onStepUpdate(plannedStep.toActionStep(index, AgentActionStepStatus.INTERRUPTED, "Interrupted; check the result before retrying"))
                validatedSteps.drop(index + 1).forEachIndexed { offset, pending ->
                    onStepUpdate(pending.toActionStep(index + offset + 1, AgentActionStepStatus.SKIPPED, "Not run after interruption"))
                }
                throw cancelled
            } catch (error: Exception) {
                if (action.tool in EDIT_TOOLS) {
                    context.callbacks.failEditJob(action.id, error.message ?: "The editor couldn't be opened.")
                }
                ai.sakana.aura.gallery.domain.agent.AgentActionFailure(
                    action.tool,
                    error.message ?: "The action failed.",
                )
            }
            val result = AgentToolResultEnvelope.encode(typedResult)
            results += action.tool to result
            val successful = typedResult !is ai.sakana.aura.gallery.domain.agent.AgentActionFailure
            val editorHandoff = successful && capability.executionClass == AgentExecutionClass.EDITOR_HANDOFF
            val confirmationHandoff = successful && capability.executionClass == AgentExecutionClass.EXTERNAL_CONFIRMATION
            val stepStatus = when {
                !successful -> AgentActionStepStatus.FAILED
                editorHandoff -> AgentActionStepStatus.EDITOR_HANDOFF
                confirmationHandoff -> AgentActionStepStatus.CONFIRMATION_REQUIRED
                else -> AgentActionStepStatus.SUCCEEDED
            }
            val safeSummary = when (stepStatus) {
                AgentActionStepStatus.SUCCEEDED -> "Completed"
                AgentActionStepStatus.FAILED -> "Failed"
                AgentActionStepStatus.EDITOR_HANDOFF -> "Editor opened; user review required"
                AgentActionStepStatus.CONFIRMATION_REQUIRED -> "Waiting for separate user confirmation"
                else -> stepStatus.name
            }
            onStepUpdate(plannedStep.toActionStep(index, stepStatus, safeSummary))

            if (!successful || editorHandoff || confirmationHandoff) {
                stopReason = when {
                    editorHandoff -> AgentActionStopReason.EDITOR_HANDOFF
                    confirmationHandoff -> AgentActionStopReason.CONFIRMATION_REQUIRED
                    else -> AgentActionStopReason.FAILED
                }
                stoppedActionId = action.id
                val skippedReason = when {
                    editorHandoff -> "Not run after editor handoff"
                    confirmationHandoff -> "Not run while separate confirmation is pending"
                    else -> "Not run after earlier failure"
                }
                validatedSteps.drop(index + 1).forEachIndexed { offset, pending ->
                    onStepUpdate(pending.toActionStep(index + offset + 1, AgentActionStepStatus.SKIPPED, skippedReason))
                }
                break
            }
        }
        return AgentActionBatchResult(results, stopReason, stoppedActionId)
    }

    private fun ValidatedAgentTaskStep.toActionStep(
        sequence: Int,
        status: AgentActionStepStatus,
        summary: String,
    ) = AgentActionStep(
        actionId = stepId,
        sequence = sequence,
        tool = capability.tool,
        status = status,
        summary = summary,
        dependsOnActionIds = dependsOnStepIds,
        riskTier = riskTier.name,
        requiredPreconditions = requiredPreconditions.map { it.name },
        postcondition = postcondition,
        idempotencyKey = idempotencyKey,
        argumentsSha256 = argumentsSha256,
    )

    private val specialistRouter = AgentSpecialistRouter()

    private suspend fun executeOne(
        action: PendingAgentAction,
        request: AgentToolRequest,
        originalPrompt: String,
        context: AgentActionDispatchContext,
    ): String = specialistRouter.execute(action, request, originalPrompt, context)

    private companion object {
        val EDIT_TOOLS = setOf("open_ai_erase", "open_tone_editor", "open_video_editor")
    }
}
