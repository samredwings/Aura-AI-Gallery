package ai.sakana.aura.gallery.presentation

import ai.sakana.aura.gallery.domain.agent.AgentToolRequest

/**
 * Routes an already-validated, user-approved action to its deterministic specialist executor.
 * A null result means the capability remains in the core gallery dispatcher for this increment.
 */
internal class AgentSpecialistRouter(
    private val photoEditing: AgentPhotoEditingSpecialist = AgentPhotoEditingSpecialist(),
    private val videoEditing: AgentVideoEditingSpecialist = AgentVideoEditingSpecialist(),
) {
    suspend fun execute(
        action: PendingAgentAction,
        request: AgentToolRequest,
        originalPrompt: String,
        context: AgentActionDispatchContext,
    ): String? = when (AgentSpecialistRegistry.require(request.tool).id) {
        AgentSpecialistId.PHOTO_EDITING ->
            photoEditing.execute(action, request, originalPrompt, context)
        AgentSpecialistId.VIDEO_EDITING ->
            videoEditing.execute(action, request, context)
        else -> null
    }
}
