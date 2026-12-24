package ai.sakana.aura.gallery.presentation

import ai.sakana.aura.gallery.domain.agent.AgentActionPolicy
import ai.sakana.aura.gallery.domain.agent.AgentMediaSearch
import ai.sakana.aura.gallery.domain.agent.AgentMediaReferenceStore
import ai.sakana.aura.gallery.domain.agent.AgentCapabilityRegistry
import ai.sakana.aura.gallery.domain.agent.AgentExecutionClass
import ai.sakana.aura.gallery.domain.agent.AgentToolRequest
import ai.sakana.aura.gallery.domain.agent.AgentToolRequestParser
import ai.sakana.aura.gallery.data.operation.AgentActionStep
import ai.sakana.aura.gallery.data.operation.AgentActionStepStatus
import ai.sakana.aura.gallery.domain.agent.AgentToolResultEnvelope
import ai.sakana.aura.gallery.domain.agent.AgentToolResultSanitizer
import ai.sakana.aura.gallery.domain.agent.AgentVideoMediaContextPolicy
import ai.sakana.aura.gallery.domain.agent.ContinuationShotAccessPolicy
import ai.sakana.aura.gallery.domain.agent.ShotSequence
import ai.sakana.aura.gallery.domain.agent.WebSearchPolicy
import ai.sakana.aura.gallery.domain.model.MediaItem
import ai.sakana.aura.gallery.domain.recognition.DetectedFace
import ai.sakana.aura.gallery.platform.MediaAccessLevel
import kotlinx.coroutines.CancellationException
import com.google.gson.JsonArray
import com.google.gson.JsonObject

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
        val originalPrompt = actions.first().originalUserPrompt
        val results = ArrayList<Pair<String, String>>(actions.size)
        var stopReason = AgentActionStopReason.COMPLETED
        var stoppedActionId: String? = null

        for ((index, action) in actions.withIndex()) {
            val capability = AgentCapabilityRegistry.find(action.tool)
            val request = AgentToolRequestParser.parse(action.tool, action.arguments)
            onStepUpdate(AgentActionStep(action.id, index, action.tool, AgentActionStepStatus.RUNNING, "Executing"))
            val typedResult = try {
                if (capability == null || request == null || request.tool != action.tool) {
                    error("Aura rejected this saved action because its arguments are no longer valid. Ask Aura to prepare them again.")
                }
                val value = executeOne(action, request, originalPrompt, context)
                AgentToolResultEnvelope.parseSuccess(action.tool, value)
            } catch (cancelled: CancellationException) {
                onStepUpdate(AgentActionStep(action.id, index, action.tool, AgentActionStepStatus.INTERRUPTED, "Interrupted; check the result before retrying"))
                actions.drop(index + 1).forEachIndexed { offset, pending ->
                    onStepUpdate(AgentActionStep(pending.id, index + offset + 1, pending.tool, AgentActionStepStatus.SKIPPED, "Not run after interruption"))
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
            val editorHandoff = successful && capability?.executionClass == AgentExecutionClass.EDITOR_HANDOFF
            val confirmationHandoff = successful && capability?.executionClass == AgentExecutionClass.EXTERNAL_CONFIRMATION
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
            onStepUpdate(AgentActionStep(action.id, index, action.tool, stepStatus, safeSummary))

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
                actions.drop(index + 1).forEachIndexed { offset, pending ->
                    onStepUpdate(
                        AgentActionStep(
                            pending.id,
                            index + offset + 1,
                            pending.tool,
                            AgentActionStepStatus.SKIPPED,
                            skippedReason,
                        ),
                    )
                }
                break
            }
        }
        return AgentActionBatchResult(results, stopReason, stoppedActionId)
    }

    private suspend fun executeOne(
        action: PendingAgentAction,
        request: AgentToolRequest,
        originalPrompt: String,
        context: AgentActionDispatchContext,
    ): String {
        val callbacks = context.callbacks
        return when (request) {
            is AgentToolRequest.Navigate -> callbacks.requestNavigation(request.screen)
            is AgentToolRequest.SearchMedia -> {
                val mediaType = when (request.mediaType) {
                    ai.sakana.aura.gallery.domain.agent.MediaQueryType.PHOTO -> "photo"
                    ai.sakana.aura.gallery.domain.agent.MediaQueryType.VIDEO -> "video"
                    ai.sakana.aura.gallery.domain.agent.MediaQueryType.ALL -> "all"
                }
                val matches = AgentMediaSearch.matchingMedia(
                    request.query,
                    mediaType,
                    context.visibleItems,
                ).sortedByDescending(MediaItem::dateTakenEpochMillis).take(AgentToolResultSanitizer.MAX_MEDIA_ITEMS)
                val array = JsonArray()
                matches.forEach { item ->
                    array.add(JsonObject().apply {
                        addProperty("media_ref", AgentMediaReferenceStore.issue(item.contentUri))
                        addProperty("name", item.displayName ?: "Untitled")
                        addProperty("type", if (item.isVideo) "video" else "photo")
                        addProperty("folder", item.bucketName)
                        addProperty("captured_at", item.dateTakenEpochMillis)
                    })
                }
                JsonObject().apply {
                    addProperty("ok", true)
                    addProperty("count", matches.size)
                    add("items", array)
                }.toString()
            }
            is AgentToolRequest.OpenLatestMedia -> {
                val referenced = request.mediaRef?.let { mediaRef ->
                    AgentMediaReferenceStore.resolve(mediaRef, context.latestVisibleItems)
                        ?: error("That media reference expired or the item is no longer accessible. Search the gallery again.")
                }
                if (referenced != null && request.mediaType != null) {
                    val requestedVideo = request.mediaType == ai.sakana.aura.gallery.domain.agent.LatestMediaType.VIDEO
                    check(referenced.isVideo == requestedVideo) { "The media reference does not match the requested media type." }
                }
                val mediaType = when (request.mediaType) {
                    ai.sakana.aura.gallery.domain.agent.LatestMediaType.VIDEO -> "video"
                    else -> "photo"
                }
                val query = request.query
                val namedMatches = if (referenced != null) emptyList() else
                    AgentMediaSearch.matchingMedia(query, mediaType, context.visibleItems)
                val matches = when {
                    referenced != null -> listOf(referenced)
                    namedMatches.isNotEmpty() -> namedMatches
                    mediaType == "photo" && AgentMediaSearch.requestsMultiplePeople(query) ->
                        AgentMediaSearch.matchingPhotosWithAtLeastFaces(context.visibleItems, context.detectedFaces)
                    else -> emptyList()
                }
                val latest = if (referenced != null) referenced else matches.maxByOrNull(MediaItem::dateTakenEpochMillis)
                if (latest == null) {
                    if (query.isBlank()) error("No matching media is available on this device.")
                    else if (mediaType == "photo" && AgentMediaSearch.requestsMultiplePeople(query) && context.detectedFaces.isEmpty()) {
                        error("No local face samples are indexed yet. Run 'recognize faces' first, then ask Aura to open a photo with two or more detected faces.")
                    } else if (mediaType == "photo" && AgentMediaSearch.requestsMultiplePeople(query)) {
                        error("No accessible photo with at least two detected faces was found. No image was opened.")
                    } else {
                        error("No accessible $mediaType matches '$query' in your photo names, albums or folders. Nothing was opened.")
                    }
                }
                callbacks.openLatestMedia(latest)
                "Opened ${latest.displayName ?: if (latest.isVideo) "latest video" else "latest photo"}."
            }
            is AgentToolRequest.OpenAiErase -> {
                val query = request.query
                val referencedPhoto = request.mediaRef?.let { mediaRef ->
                    AgentMediaReferenceStore.resolve(mediaRef, context.latestVisibleItems)
                        ?.takeUnless(MediaItem::isVideo)
                        ?: error("That photo reference expired or the item is no longer accessible. Search the gallery again.")
                }
                val currentPhoto = context.agentContextMedia?.takeUnless(MediaItem::isVideo)
                    ?.takeIf { current -> context.latestVisibleItems.any { it.contentUri == current.contentUri } }
                val found = referencedPhoto
                    ?: currentPhoto.takeIf { AgentMediaContextPolicy.isCurrentPhotoReference(query) }
                    ?: AgentMediaSearch.matchingMedia(query, "photo", context.latestVisibleItems)
                        .maxByOrNull(MediaItem::dateTakenEpochMillis)
                    ?: error("I couldn't find an accessible photo matching this request. Open the photo first or choose one from the gallery.")
                check(callbacks.markEditJobEditorOpened(action.id, found.contentUri)) {
                    "This AI Erase plan is no longer approved. Ask Aura to prepare it again."
                }
                callbacks.openAiErase(action.id, found, request.operation.ifBlank { originalPrompt })
                "Opened ${found.displayName ?: "the selected photo"} in AI Erase. Paint over the object or detect text, then review and save a separate copy."
            }
            is AgentToolRequest.OpenToneEditor -> {
                val query = request.query
                val referencedPhoto = request.mediaRef?.let { mediaRef ->
                    AgentMediaReferenceStore.resolve(mediaRef, context.latestVisibleItems)
                        ?.takeUnless(MediaItem::isVideo)
                        ?: error("That photo reference expired or the item is no longer accessible. Search the gallery again.")
                }
                val currentPhoto = context.agentContextMedia?.takeUnless(MediaItem::isVideo)
                    ?.takeIf { current -> context.latestVisibleItems.any { it.contentUri == current.contentUri } }
                val found = referencedPhoto
                    ?: currentPhoto.takeIf { AgentMediaContextPolicy.isCurrentPhotoReference(query) }
                    ?: AgentMediaSearch.matchingMedia(query, "photo", context.latestVisibleItems)
                        .maxByOrNull(MediaItem::dateTakenEpochMillis)
                    ?: error("I couldn't find an accessible photo to edit. Open a photo first or choose one from the gallery.")
                check(callbacks.markEditJobEditorOpened(action.id, found.contentUri)) {
                    "This tone-edit plan is no longer approved. Ask Aura to prepare it again."
                }
                callbacks.openToneEditor(action.id, found)
                "Opened ${found.displayName ?: "the selected photo"} in Aura's non-destructive tone editor. Adjust the preview and save a new version."
            }
            is AgentToolRequest.OpenVideoEditor -> {
                val query = request.query
                val referencedVideo = request.mediaRef?.let { mediaRef ->
                    AgentMediaReferenceStore.resolve(mediaRef, context.latestVisibleItems)
                        ?.takeIf(MediaItem::isVideo)
                        ?: error("That video reference expired or the item is no longer accessible. Search the gallery again.")
                }
                val currentVideo = context.agentContextMedia?.takeIf(MediaItem::isVideo)
                    ?.takeIf { current -> context.latestVisibleItems.any { it.contentUri == current.contentUri } }
                val found = referencedVideo ?: if (AgentVideoMediaContextPolicy.isCurrentVideoReference(query)) {
                    currentVideo ?: error("The selected video is no longer available to Aura. Reopen it from the accessible gallery and try again.")
                } else {
                    AgentMediaSearch.matchingMedia(query, "video", context.latestVisibleItems)
                        .maxByOrNull(MediaItem::dateTakenEpochMillis)
                } ?: error("I couldn't find an accessible video matching this request. Open a video first or ask me to find one by name.")
                check(callbacks.markEditJobEditorOpened(action.id, found.contentUri)) {
                    "This video-edit plan is no longer approved. Ask Aura to prepare it again."
                }
                callbacks.openVideoEditor(action.id, found)
                "Opened ${found.displayName ?: "the selected video"} in Video Studio. Choose an edit and apply it there; nothing has been uploaded or changed yet."
            }
            AgentToolRequest.RefreshLibrary -> {
                if (context.access == MediaAccessLevel.DENIED) error("Grant Aura media access before refreshing the device library.")
                callbacks.refreshLibrary()
                "Started a local refresh of your device media index."
            }
            is AgentToolRequest.AnalyzeLibrary -> {
                callbacks.selectAnalysisDestination(request.destination)
                if (context.visibleItems.isEmpty()) error("No accessible media is indexed yet. Add media or grant access before analysis.")
                if (context.recognitionInProgress) "On-device face and scene analysis is already running for the accessible library."
                else {
                    callbacks.analyzeLibrary(context.visibleItems)
                    "Started on-device face and scene analysis for ${context.visibleItems.size} accessible media items."
                }
            }
            is AgentToolRequest.ScanDuplicates -> {
                if (context.visibleItems.isEmpty()) error("No accessible media is indexed yet. Add media or grant access before scanning.")
                if (context.duplicateScanInProgress) "A duplicate scan is already running."
                else {
                    callbacks.openOptimize()
                    val mode = request.mode.wireValue
                    callbacks.scanDuplicates(mode, context.latestVisibleItems.mapTo(linkedSetOf(), MediaItem::contentUri))
                    "Opened Optimize and started a read-only $mode duplicate scan."
                }
            }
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
            AgentToolRequest.OpenSettings -> {
                callbacks.openSettings()
                "Opened Aura Settings."
            }
            is AgentToolRequest.SearchWeb -> {
                val query = request.query
                val policyError = WebSearchPolicy.validationError(query, context.webSearchPrivateValues)
                if (policyError != null) error(policyError)
                if (context.pendingWebSearchQuery != null) error("A web search is already waiting for your confirmation.")
                callbacks.queueWebSearch(query.trim())
                "Waiting for your confirmation. No browser was opened and no search query was sent."
            }
        }
    }

    private companion object {
        val EDIT_TOOLS = setOf("open_ai_erase", "open_tone_editor", "open_video_editor")
    }
}
