package ai.sakana.aura.gallery.presentation

import ai.sakana.aura.gallery.domain.agent.AgentMediaReferenceStore
import ai.sakana.aura.gallery.domain.agent.AgentMediaSearch
import ai.sakana.aura.gallery.domain.agent.AgentToolRequest
import ai.sakana.aura.gallery.domain.model.MediaItem

/**
 * Deterministic photo-editing specialist. It resolves a permission-scoped target and hands the
 * user into an existing editor; it does not generate or save pixels on its own.
 */
internal class AgentPhotoEditingSpecialist {
    suspend fun execute(
        action: PendingAgentAction,
        request: AgentToolRequest,
        originalPrompt: String,
        context: AgentActionDispatchContext,
    ): String = when (request) {
        is AgentToolRequest.OpenAiErase -> openAiErase(action, request, originalPrompt, context)
        is AgentToolRequest.OpenToneEditor -> openToneEditor(action, request, context)
        else -> error("The photo-editing specialist cannot execute this action.")
    }

    private suspend fun openAiErase(
        action: PendingAgentAction,
        request: AgentToolRequest.OpenAiErase,
        originalPrompt: String,
        context: AgentActionDispatchContext,
    ): String {
        val found = resolvePhoto(request.query, request.mediaRef, context)
        check(context.callbacks.markEditJobEditorOpened(action.id, found.contentUri)) {
            "This AI Erase plan is no longer approved. Ask Aura to prepare it again."
        }
        context.callbacks.openAiErase(action.id, found, request.operation.ifBlank { originalPrompt }, request.regionPrompt)
        return "Opened ${found.displayName ?: "the selected photo"} in Aura AI inpainting. Review or paint the target mask, apply the requested edit, then review and save a separate copy. The original remains unchanged."
    }

    private suspend fun openToneEditor(
        action: PendingAgentAction,
        request: AgentToolRequest.OpenToneEditor,
        context: AgentActionDispatchContext,
    ): String {
        val found = resolvePhoto(request.query, request.mediaRef, context)
        check(context.callbacks.markEditJobEditorOpened(action.id, found.contentUri)) {
            "This tone-edit plan is no longer approved. Ask Aura to prepare it again."
        }
        context.callbacks.openToneEditor(action.id, found)
        return "Opened ${found.displayName ?: "the selected photo"} in Aura's non-destructive tone editor. Adjust the preview and save a new version."
    }

    private fun resolvePhoto(
        query: String,
        mediaRef: String?,
        context: AgentActionDispatchContext,
    ): MediaItem {
        val referencedPhoto = mediaRef?.let { reference ->
            AgentMediaReferenceStore.resolve(reference, context.latestVisibleItems)
                ?.takeUnless(MediaItem::isVideo)
                ?: error("That photo reference expired or the item is no longer accessible. Search the gallery again.")
        }
        val currentPhoto = context.agentContextMedia?.takeUnless(MediaItem::isVideo)
            ?.takeIf { current -> context.latestVisibleItems.any { it.contentUri == current.contentUri } }
        return referencedPhoto
            ?: currentPhoto.takeIf { AgentMediaContextPolicy.isCurrentPhotoReference(query) }
            ?: AgentMediaSearch.matchingMedia(query, "photo", context.latestVisibleItems)
                .maxByOrNull(MediaItem::dateTakenEpochMillis)
            ?: error("I couldn't find an accessible photo matching this request. Open the photo first or choose one from the gallery.")
    }
}
