package ai.sakana.aura.gallery.presentation

import ai.sakana.aura.gallery.domain.agent.AgentToolRequest

/** Routes validated, user-approved actions to one deterministic specialist executor. */
internal class AgentSpecialistRouter(
    private val mediaDiscovery: AgentMediaDiscoverySpecialist = AgentMediaDiscoverySpecialist(),
    private val libraryIntelligence: AgentLibraryIntelligenceSpecialist = AgentLibraryIntelligenceSpecialist(),
    private val photoEditing: AgentPhotoEditingSpecialist = AgentPhotoEditingSpecialist(),
    private val videoEditing: AgentVideoEditingSpecialist = AgentVideoEditingSpecialist(),
    private val collectionsRecovery: AgentCollectionsRecoverySpecialist = AgentCollectionsRecoverySpecialist(),
    private val settings: AgentSettingsSpecialist = AgentSettingsSpecialist(),
    private val webResearch: AgentWebResearchSpecialist = AgentWebResearchSpecialist(),
) {
    suspend fun execute(
        action: PendingAgentAction,
        request: AgentToolRequest,
        originalPrompt: String,
        context: AgentActionDispatchContext,
    ): String = when (AgentSpecialistRegistry.require(request.tool).id) {
        AgentSpecialistId.MEDIA_DISCOVERY -> mediaDiscovery.execute(request, context)
        AgentSpecialistId.LIBRARY_INTELLIGENCE -> libraryIntelligence.execute(request, context)
        AgentSpecialistId.PHOTO_EDITING -> photoEditing.execute(action, request, originalPrompt, context)
        AgentSpecialistId.VIDEO_EDITING -> videoEditing.execute(action, request, context)
        AgentSpecialistId.COLLECTIONS_RECOVERY -> collectionsRecovery.execute(request, originalPrompt, context)
        AgentSpecialistId.SETTINGS -> settings.execute(request, context)
        AgentSpecialistId.WEB_RESEARCH -> webResearch.execute(request, context)
    }
}
