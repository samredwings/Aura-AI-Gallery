package ai.sakana.aura.gallery.presentation

import ai.sakana.aura.gallery.domain.agent.AgentMediaReferenceStore
import ai.sakana.aura.gallery.domain.agent.AgentMediaSearch
import ai.sakana.aura.gallery.domain.agent.AgentToolRequest
import ai.sakana.aura.gallery.domain.agent.AgentVideoMediaContextPolicy
import ai.sakana.aura.gallery.domain.model.MediaItem

/**
 * Deterministic video-editing specialist. It opens Video Studio for user review; the editor's
 * Apply flow owns remote processing and exact-payload upload consent.
 */
internal class AgentVideoEditingSpecialist {
    suspend fun execute(
        action: PendingAgentAction,
        request: AgentToolRequest,
        context: AgentActionDispatchContext,
    ): String {
        val videoRequest = request as? AgentToolRequest.OpenVideoEditor
            ?: error("The video-editing specialist cannot execute this action.")
        val referencedVideo = videoRequest.mediaRef?.let { reference ->
            AgentMediaReferenceStore.resolve(reference, context.latestVisibleItems)
                ?.takeIf(MediaItem::isVideo)
                ?: error("That video reference expired or the item is no longer accessible. Search the gallery again.")
        }
        val currentVideo = context.agentContextMedia?.takeIf(MediaItem::isVideo)
            ?.takeIf { current -> context.latestVisibleItems.any { it.contentUri == current.contentUri } }
        val found = referencedVideo ?: if (AgentVideoMediaContextPolicy.isCurrentVideoReference(videoRequest.query)) {
            currentVideo ?: error("The selected video is no longer available to Aura. Reopen it from the accessible gallery and try again.")
        } else {
            AgentMediaSearch.matchingMedia(videoRequest.query, "video", context.latestVisibleItems)
                .maxByOrNull(MediaItem::dateTakenEpochMillis)
        } ?: error("I couldn't find an accessible video matching this request. Open a video first or ask me to find one by name.")
        check(context.callbacks.markEditJobEditorOpened(action.id, found.contentUri)) {
            "This video-edit plan is no longer approved. Ask Aura to prepare it again."
        }
        context.callbacks.openVideoEditor(action.id, found)
        return "Opened ${found.displayName ?: "the selected video"} in Video Studio. Choose an edit and apply it there; nothing has been uploaded or changed yet."
    }
}
