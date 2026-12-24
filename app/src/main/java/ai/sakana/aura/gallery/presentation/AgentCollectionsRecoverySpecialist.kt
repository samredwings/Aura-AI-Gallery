package ai.sakana.aura.gallery.presentation

import ai.sakana.aura.gallery.domain.agent.AgentActionPolicy
import ai.sakana.aura.gallery.domain.agent.AgentMediaSearch
import ai.sakana.aura.gallery.domain.agent.AgentMediaReferenceStore
import ai.sakana.aura.gallery.domain.agent.AgentToolRequest
import ai.sakana.aura.gallery.domain.agent.AgentToolResultSanitizer
import ai.sakana.aura.gallery.domain.agent.ContinuationShotAccessPolicy
import ai.sakana.aura.gallery.domain.model.MediaItem
import ai.sakana.aura.gallery.platform.MediaAccessLevel
import com.google.gson.JsonArray
import com.google.gson.JsonObject

/** Deterministic Kotlin specialist; it can execute only its validated allowlisted request. */
internal class AgentCollectionsRecoverySpecialist {
    suspend fun execute(request: AgentToolRequest, originalPrompt: String, context: AgentActionDispatchContext): String {
        val callbacks = context.callbacks
        return when (request) {
        AgentToolRequest.FindContinuationShots -> {
        val permittedPhotoUris = context.latestVisibleItems.filterNot(MediaItem::isVideo)
        .mapTo(mutableSetOf(), MediaItem::contentUri)
        val suggestions = ContinuationShotAccessPolicy.filter(
        callbacks.findContinuationShotSuggestions(),
        permittedPhotoUris,
        ).map { sequence ->
        sequence.copy(contentUris = sequence.contentUris.take(AgentToolResultSanitizer.MAX_GROUP_MEDIA_ITEMS))
        }
        callbacks.updateContinuationShotSuggestions(suggestions)
        val groups = JsonArray()
        suggestions.take(AgentToolResultSanitizer.MAX_SUGGESTION_GROUPS).forEachIndexed { index, sequence ->
        val members = context.visibleItems
        .filter { it.contentUri in sequence.contentUris && !it.isVideo }
        .take(AgentToolResultSanitizer.MAX_GROUP_MEDIA_ITEMS)
        groups.add(JsonObject().apply {
        addProperty("group_index", index)
        addProperty("count", members.size)
        addProperty("start_time", sequence.startEpochMillis)
        addProperty("end_time", sequence.endEpochMillis)
        add("media", JsonArray().apply {
        members.forEach { item ->
        add(JsonObject().apply {
        addProperty("name", item.displayName ?: "Untitled")
        addProperty("media_ref", AgentMediaReferenceStore.issue(item.contentUri))
        })
        }
        })
        })
        }
        JsonObject().apply {
        addProperty("ok", true)
        add("suggestions", groups)
        }.toString()
        }
        is AgentToolRequest.SaveContinuationSet -> {
        if (!AgentActionPolicy.authorizeContinuationSave(originalPrompt)) {
        error("I won't save a continuation set unless your request explicitly asks me to save, create, or add the suggested group.")
        }
        val index = request.groupIndex
        val group = context.continuationShotSuggestions.getOrNull(index)
        ?: error("That continuation group is no longer available. Run the search again.")
        if (context.latestAccess == MediaAccessLevel.DENIED) error("Grant Aura media access again before saving continuation shots.")
        val currentlyPermittedUris = context.latestVisibleItems.filterNot(MediaItem::isVideo)
        .mapTo(mutableSetOf(), MediaItem::contentUri)
        val safeUris = ContinuationShotAccessPolicy.requirePermitted(group.contentUris, currentlyPermittedUris)
        val name = request.name ?: "Continuation ${index + 1}"
        callbacks.saveAiSet(name, safeUris, currentlyPermittedUris)
        "Saved '$name' as a user-confirmed AI Set with ${safeUris.size} shots."
        }
        is AgentToolRequest.MoveMediaToTrash -> {
        if (!AgentActionPolicy.authorizeTrash(originalPrompt)) {
        error("I won't move media to Trash because your original request didn't explicitly ask to delete, trash, or move it to Recently Deleted.")
        }
        val query = request.query
        val matches = request.mediaRef?.let { mediaRef ->
        listOfNotNull(AgentMediaReferenceStore.resolve(mediaRef, context.latestVisibleItems))
        } ?: if (query.equals("selected", true)) {
        context.latestVisibleItems.filter { it.contentUri in context.selectedContentUris }
        } else {
        AgentMediaSearch.matchingMedia(query, "all", context.latestVisibleItems)
        }
        if (matches.isEmpty()) error("No matching photos or videos were found. Nothing was moved.")
        callbacks.showTrashConfirmation(matches.distinctBy(MediaItem::contentUri))
        "Found ${matches.size} matching item(s). Review the Recently Deleted confirmation in Aura to move them into the recoverable bin. Permanent deletion is not available."
        }
        is AgentToolRequest.RestoreFromTrash -> {
        val matches = AgentMediaSearch.matchingMedia(request.query, "all", context.visibleTrashedItems)
        if (matches.isEmpty()) error("No matching items were found in Recently Deleted.")
        callbacks.restoreFromTrash(matches)
        "Requested Android-approved restore for ${matches.size} item(s) from Recently Deleted."
        }
            else -> error("The Collections & Recovery specialist received an unsupported request.")
        }
    }
}
