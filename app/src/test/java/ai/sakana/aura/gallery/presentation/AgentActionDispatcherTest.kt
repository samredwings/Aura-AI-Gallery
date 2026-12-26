package ai.sakana.aura.gallery.presentation

import ai.sakana.aura.gallery.domain.model.MediaItem
import ai.sakana.aura.gallery.domain.agent.ShotSequence
import ai.sakana.aura.gallery.domain.agent.AgentMediaReferenceStore
import ai.sakana.aura.gallery.domain.agent.AgentToolResultSanitizer
import com.google.gson.JsonParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking

class AgentActionDispatcherTest {
    @Test
    fun searchMediaReturnsSanitizedStructuredItemsForTheVisibleLibrary() = runBlocking {
        val photo = mediaItem(id = 1, name = "summer.jpg", capturedAt = 100)
        val video = mediaItem(id = 2, name = "summer.mp4", capturedAt = 200, mediaType = "VIDEO")
        val results = AgentActionDispatcher().execute(
            listOf(action("search_media", mapOf("query" to "summer", "media_type" to "all"))),
            AgentActionDispatchContext(visibleItems = listOf(photo, video)),
        )

        val raw = results.results.single().second
        assertFalse(raw.contains("content://"))
        val result = JsonParser.parseString(
            AgentToolResultSanitizer.sanitizeForNativeToolResponse("search_media", raw),
        ).asJsonObject
        assertTrue(result.toString(), result.get("ok").asBoolean)
        assertEquals(2, result.get("count").asInt)
        assertEquals(2, result.getAsJsonArray("items").size())
        val refs = result.getAsJsonArray("items").map { it.asJsonObject.get("media_ref").asString }
        assertTrue(refs.all { it.startsWith("mref_") && !it.contains("content://") })
        assertEquals(setOf(photo.contentUri, video.contentUri), refs.mapNotNull { ref ->
            AgentMediaReferenceStore.resolve(ref, listOf(photo, video))?.contentUri
        }.toSet())
    }

    @Test
    fun openLatestMediaResolvesOpaqueRefOnlyAgainstCurrentAccessibleMedia() = runBlocking {
        val photo = mediaItem(id = 33, name = "exact-target.jpg", capturedAt = 300)
        val hidden = mediaItem(id = 34, name = "not-accessible.jpg", capturedAt = 400)
        val mediaRef = AgentMediaReferenceStore.issue(photo.contentUri)
        var opened: MediaItem? = null
        val inaccessible = AgentActionDispatcher().execute(
            listOf(action("open_latest_media", mapOf("media_type" to "photo", "media_ref" to mediaRef))),
            AgentActionDispatchContext(
                visibleItems = listOf(hidden),
                latestVisibleItems = listOf(hidden),
                callbacks = AgentActionCallbacks(openLatestMedia = { opened = it }),
            ),
        )
        assertFalse(JsonParser.parseString(inaccessible.results.single().second).asJsonObject.get("ok").asBoolean)
        assertEquals(null, opened)

        val exact = AgentActionDispatcher().execute(
            listOf(action("open_latest_media", mapOf("media_type" to "photo", "media_ref" to mediaRef))),
            AgentActionDispatchContext(
                visibleItems = listOf(photo),
                latestVisibleItems = listOf(photo),
                callbacks = AgentActionCallbacks(openLatestMedia = { opened = it }),
            ),
        )
        assertEquals(photo, opened)
        assertTrue(JsonParser.parseString(exact.results.single().second).asJsonObject.get("ok").asBoolean)
    }

    @Test
    fun stalePersistedActionsAreRevalidatedBeforeAnySideEffect() = runBlocking {
        var refreshCalls = 0
        val results = AgentActionDispatcher().execute(
            listOf(action("refresh_library", mapOf("unexpected" to "value"))),
            AgentActionDispatchContext(
                callbacks = AgentActionCallbacks(refreshLibrary = { refreshCalls++ }),
            ),
        )

        val result = JsonParser.parseString(results.results.single().second).asJsonObject
        assertFalse(result.get("ok").asBoolean)
        assertEquals(0, refreshCalls)
    }

    @Test
    fun openLatestMediaWithoutANameFilterSelectsTheNewestAccessiblePhoto() = runBlocking {
        val older = mediaItem(id = 1, name = "older.jpg", capturedAt = 100)
        val newest = mediaItem(id = 2, name = "newest.jpg", capturedAt = 300)
        val newerVideo = mediaItem(id = 3, name = "newer-video.mp4", capturedAt = 500, mediaType = "VIDEO")
        var opened: MediaItem? = null

        val result = AgentActionDispatcher().execute(
            listOf(action("open_latest_media", mapOf("media_type" to "photo"))),
            AgentActionDispatchContext(
                visibleItems = listOf(older, newerVideo, newest),
                latestVisibleItems = listOf(older, newerVideo, newest),
                callbacks = AgentActionCallbacks(openLatestMedia = { opened = it }),
            ),
        )

        assertEquals(newest, opened)
        assertTrue(JsonParser.parseString(result.results.single().second).asJsonObject.get("ok").asBoolean)
    }

    @Test
    fun openLatestMediaSelectsTheNewestMatchingItem() = runBlocking {
        val older = mediaItem(id = 1, name = "trip-old.jpg", capturedAt = 100)
        val newer = mediaItem(id = 2, name = "trip-new.jpg", capturedAt = 200)
        var opened: MediaItem? = null
        val results = AgentActionDispatcher().execute(
            listOf(action("open_latest_media", mapOf("media_type" to "photo", "query" to "trip"))),
            AgentActionDispatchContext(
                visibleItems = listOf(older, newer),
                callbacks = AgentActionCallbacks(openLatestMedia = { opened = it }),
            ),
        )

        assertEquals(newer, opened)
        assertTrue(JsonParser.parseString(results.results.single().second).asJsonObject.get("ok").asBoolean)
    }

    @Test
    fun completedToolResultsArePublishedBeforeLaterActionCancellation() = runBlocking {
        val published = mutableListOf<Pair<String, String>>()
        var refreshCalls = 0
        var wasCancelled = false

        try {
            AgentActionDispatcher().execute(
                listOf(action("refresh_library"), action("find_continuation_shots")),
                AgentActionDispatchContext(
                    callbacks = AgentActionCallbacks(
                        refreshLibrary = { refreshCalls++ },
                        findContinuationShotSuggestions = { throw CancellationException("stop remaining actions") },
                    ),
                ),
                onStepUpdate = { step -> if (step.status == ai.sakana.aura.gallery.data.operation.AgentActionStepStatus.SUCCEEDED) published.add(step.tool to step.summary) },
            )
        } catch (_: CancellationException) {
            wasCancelled = true
        }

        assertTrue(wasCancelled)
        assertEquals(1, refreshCalls)
        assertEquals(1, published.size)
        assertEquals("refresh_library", published.single().first)
        assertEquals("Completed", published.single().second)
    }

    @Test
    fun trashRequiresExplicitUserIntentBeforeQueueingConfirmation() = runBlocking {
        val selectedPhoto = mediaItem(id = 1, name = "private.jpg", capturedAt = 100)
        var queued: List<MediaItem>? = null
        val results = AgentActionDispatcher().execute(
            listOf(action("move_media_to_trash", mapOf("query" to "selected"), prompt = "Show my selected photos")),
            AgentActionDispatchContext(
                visibleItems = listOf(selectedPhoto),
                selectedContentUris = setOf(selectedPhoto.contentUri),
                callbacks = AgentActionCallbacks(showTrashConfirmation = { queued = it }),
            ),
        )

        assertFalse(JsonParser.parseString(results.results.single().second).asJsonObject.get("ok").asBoolean)
        assertEquals(null, queued)
    }

    @Test
    fun explicitTrashIntentQueuesOnlyTheSelectedVisibleItemsForReview() = runBlocking {
        val selectedPhoto = mediaItem(id = 1, name = "private.jpg", capturedAt = 100)
        val otherPhoto = mediaItem(id = 2, name = "other.jpg", capturedAt = 200)
        var queued: List<MediaItem>? = null
        val results = AgentActionDispatcher().execute(
            listOf(action("move_media_to_trash", mapOf("query" to "selected"), prompt = "Move my selected photos to Recently Deleted")),
            AgentActionDispatchContext(
                visibleItems = listOf(selectedPhoto, otherPhoto),
                selectedContentUris = setOf(selectedPhoto.contentUri),
                callbacks = AgentActionCallbacks(showTrashConfirmation = { queued = it }),
            ),
        )

        assertEquals(listOf(selectedPhoto), queued)
        assertTrue(JsonParser.parseString(results.results.single().second).asJsonObject.get("ok").asBoolean)
    }

    @Test
    fun continuationShotSearchReturnsStructuredSuggestionsAndUpdatesReviewState() = runBlocking {
        val first = mediaItem(id = 1, name = "burst-1.jpg", capturedAt = 100)
        val second = mediaItem(id = 2, name = "burst-2.jpg", capturedAt = 200)
        val suggestion = ShotSequence(listOf(first.contentUri, second.contentUri), 100, 200)
        var updated: List<ShotSequence> = emptyList()
        val results = AgentActionDispatcher().execute(
            listOf(action("find_continuation_shots")),
            AgentActionDispatchContext(
                visibleItems = listOf(first, second),
                latestVisibleItems = listOf(first, second),
                callbacks = AgentActionCallbacks(
                    findContinuationShotSuggestions = { listOf(suggestion) },
                    updateContinuationShotSuggestions = { updated = it },
                ),
            ),
        )

        val raw = results.results.single().second
        val result = JsonParser.parseString(
            AgentToolResultSanitizer.sanitizeForNativeToolResponse("find_continuation_shots", raw),
        ).asJsonObject
        assertTrue(result.get("ok").asBoolean)
        val group = result.getAsJsonArray("suggestions").single().asJsonObject
        assertEquals(2, group.getAsJsonArray("media").size())
        val refs = group.getAsJsonArray("media").map { it.asJsonObject.get("media_ref").asString }
        assertTrue(refs.all { it.startsWith("mref_") })
        assertEquals(setOf(first.contentUri, second.contentUri), refs.mapNotNull { ref ->
            AgentMediaReferenceStore.resolve(ref, listOf(first, second))?.contentUri
        }.toSet())
        assertFalse(raw.contains("content://"))
        assertEquals(listOf(suggestion), updated)
    }

    @Test
    fun invalid_later_step_rejects_the_whole_plan_before_the_first_worker_runs() = runBlocking {
        var refreshCalls = 0
        val steps = mutableListOf<ai.sakana.aura.gallery.data.operation.AgentActionStep>()
        val result = AgentActionDispatcher().execute(
            listOf(
                action("refresh_library"),
                action("search_media", mapOf("query" to "beach", "unexpected" to "value")),
            ),
            AgentActionDispatchContext(
                callbacks = AgentActionCallbacks(refreshLibrary = { refreshCalls++ }),
            ),
            onStepUpdate = steps::add,
        )

        assertEquals(AgentActionStopReason.FAILED, result.stopReason)
        assertEquals("action-search_media", result.stoppedActionId)
        assertEquals(0, refreshCalls)
        assertEquals(
            listOf(
                ai.sakana.aura.gallery.data.operation.AgentActionStepStatus.SKIPPED,
                ai.sakana.aura.gallery.data.operation.AgentActionStepStatus.FAILED,
            ),
            steps.map { it.status },
        )
        assertFalse(result.results.single().second.contains("content://"))
    }

    @Test
    fun actionPlanStopsAtFirstFailureAndMarksLaterStepsSkipped() = runBlocking {
        var refreshCalls = 0
        val steps = mutableListOf<ai.sakana.aura.gallery.data.operation.AgentActionStep>()
        val result = AgentActionDispatcher().execute(
            listOf(
                action("open_latest_media", mapOf("media_type" to "photo", "query" to "missing")),
                action("refresh_library"),
            ),
            AgentActionDispatchContext(callbacks = AgentActionCallbacks(refreshLibrary = { refreshCalls++ })),
            onStepUpdate = steps::add,
        )

        assertEquals(AgentActionStopReason.FAILED, result.stopReason)
        assertEquals(1, result.results.size)
        assertEquals(0, refreshCalls)
        assertEquals(
            listOf(
                ai.sakana.aura.gallery.data.operation.AgentActionStepStatus.RUNNING,
                ai.sakana.aura.gallery.data.operation.AgentActionStepStatus.FAILED,
                ai.sakana.aura.gallery.data.operation.AgentActionStepStatus.SKIPPED,
            ),
            steps.map { it.status },
        )
    }

    @Test
    fun externalConfirmationHandoffStopsLaterActionsWithoutSendingTheQuery() = runBlocking {
        var queuedQuery: String? = null
        var refreshCalls = 0
        val steps = mutableListOf<ai.sakana.aura.gallery.data.operation.AgentActionStep>()
        val result = AgentActionDispatcher().execute(
            listOf(
                action("search_web", mapOf("query" to "Aura privacy policy")),
                action("refresh_library"),
            ),
            AgentActionDispatchContext(
                callbacks = AgentActionCallbacks(
                    queueWebSearch = { queuedQuery = it },
                    refreshLibrary = { refreshCalls++ },
                ),
            ),
            onStepUpdate = steps::add,
        )

        assertEquals(AgentActionStopReason.CONFIRMATION_REQUIRED, result.stopReason)
        assertEquals("Aura privacy policy", queuedQuery)
        assertEquals(0, refreshCalls)
        assertEquals(
            listOf(
                ai.sakana.aura.gallery.data.operation.AgentActionStepStatus.RUNNING,
                ai.sakana.aura.gallery.data.operation.AgentActionStepStatus.CONFIRMATION_REQUIRED,
                ai.sakana.aura.gallery.data.operation.AgentActionStepStatus.SKIPPED,
            ),
            steps.map { it.status },
        )
    }

    @Test
    fun editorHandoffStopsThePlanAndDoesNotRunLaterActions() = runBlocking {
        val photo = mediaItem(id = 10, name = "portrait.jpg", capturedAt = 100)
        var refreshCalls = 0
        val steps = mutableListOf<ai.sakana.aura.gallery.data.operation.AgentActionStep>()
        val result = AgentActionDispatcher().execute(
            listOf(
                action("open_tone_editor", mapOf("query" to "portrait")),
                action("refresh_library"),
            ),
            AgentActionDispatchContext(
                visibleItems = listOf(photo),
                callbacks = AgentActionCallbacks(
                    markEditJobEditorOpened = { _, _ -> true },
                    openToneEditor = { _, _ -> },
                    refreshLibrary = { refreshCalls++ },
                ),
            ),
            onStepUpdate = steps::add,
        )

        assertEquals(AgentActionStopReason.EDITOR_HANDOFF, result.stopReason)
        assertEquals(1, result.results.size)
        assertEquals(0, refreshCalls)
        assertEquals(
            listOf(
                ai.sakana.aura.gallery.data.operation.AgentActionStepStatus.RUNNING,
                ai.sakana.aura.gallery.data.operation.AgentActionStepStatus.EDITOR_HANDOFF,
                ai.sakana.aura.gallery.data.operation.AgentActionStepStatus.SKIPPED,
            ),
            steps.map { it.status },
        )
    }

    @Test
    fun openVideoEditorResolvesOpaqueVideoRefAndStopsPlanUntilUserAppliesEdit() = runBlocking {
        val selectedVideo = mediaItem(id = 51, name = "concert.mp4", capturedAt = 500, mediaType = "VIDEO")
        val unrelatedPhoto = mediaItem(id = 52, name = "portrait.jpg", capturedAt = 600)
        val mediaRef = AgentMediaReferenceStore.issue(selectedVideo.contentUri)
        var opened: MediaItem? = null
        var refreshCalls = 0
        val steps = mutableListOf<ai.sakana.aura.gallery.data.operation.AgentActionStep>()

        val result = AgentActionDispatcher().execute(
            listOf(
                action(
                    "open_video_editor",
                    mapOf("query" to "selected video", "media_ref" to mediaRef),
                    prompt = "Open this video in Video Studio",
                ),
                action("refresh_library"),
            ),
            AgentActionDispatchContext(
                visibleItems = listOf(unrelatedPhoto, selectedVideo),
                latestVisibleItems = listOf(unrelatedPhoto, selectedVideo),
                callbacks = AgentActionCallbacks(
                    markEditJobEditorOpened = { _, _ -> true },
                    openVideoEditor = { _, media -> opened = media },
                    refreshLibrary = { refreshCalls++ },
                ),
            ),
            onStepUpdate = steps::add,
        )

        assertEquals(selectedVideo, opened)
        assertEquals(AgentActionStopReason.EDITOR_HANDOFF, result.stopReason)
        assertEquals(1, result.results.size)
        assertTrue(result.results.single().second.contains("nothing has been uploaded or changed yet"))
        assertFalse(result.results.single().second.contains("content://"))
        assertEquals(0, refreshCalls)
        assertEquals(
            listOf(
                ai.sakana.aura.gallery.data.operation.AgentActionStepStatus.RUNNING,
                ai.sakana.aura.gallery.data.operation.AgentActionStepStatus.EDITOR_HANDOFF,
                ai.sakana.aura.gallery.data.operation.AgentActionStepStatus.SKIPPED,
            ),
            steps.map { it.status },
        )
    }

    @Test
    fun dispatcherDelegatesPhotoAndVideoEditingToDedicatedSpecialists() = runBlocking {
        val photo = mediaItem(id = 61, name = "portrait.jpg", capturedAt = 600)
        val photoSteps = mutableListOf<ai.sakana.aura.gallery.data.operation.AgentActionStep>()
        AgentActionDispatcher().execute(
            listOf(action("open_ai_erase", mapOf("query" to "portrait", "operation" to "remove watermark"))),
            AgentActionDispatchContext(
                visibleItems = listOf(photo),
                latestVisibleItems = listOf(photo),
                callbacks = AgentActionCallbacks(
                    markEditJobEditorOpened = { _, _ -> true },
                    openAiErase = { _, _, _, _ -> },
                ),
            ),
            onStepUpdate = photoSteps::add,
        )
        assertEquals("Delegating to Photo Editing specialist", photoSteps.first().summary)

        val video = mediaItem(id = 62, name = "concert.mp4", capturedAt = 700, mediaType = "VIDEO")
        val videoSteps = mutableListOf<ai.sakana.aura.gallery.data.operation.AgentActionStep>()
        AgentActionDispatcher().execute(
            listOf(action("open_video_editor", mapOf("query" to "concert"))),
            AgentActionDispatchContext(
                visibleItems = listOf(video),
                latestVisibleItems = listOf(video),
                callbacks = AgentActionCallbacks(
                    markEditJobEditorOpened = { _, _ -> true },
                    openVideoEditor = { _, _ -> },
                ),
            ),
            onStepUpdate = videoSteps::add,
        )
        assertEquals("Delegating to Video Editing specialist", videoSteps.first().summary)
    }

    private fun action(
        tool: String,
        arguments: Map<String, String> = emptyMap(),
        prompt: String = "Run this action",
    ) = PendingAgentAction("action-$tool", tool, arguments, prompt)

    private fun mediaItem(
        id: Long,
        name: String,
        capturedAt: Long,
        mediaType: String = "IMAGE",
    ) = MediaItem(
        id = id,
        contentUri = "content://media/external/$id",
        displayName = name,
        mimeType = if (mediaType == "VIDEO") "video/mp4" else "image/jpeg",
        sizeBytes = 10,
        dateTakenEpochMillis = capturedAt,
        width = 100,
        height = 100,
        isFavorite = false,
        mediaType = mediaType,
        bucketName = "Camera",
    )
}
