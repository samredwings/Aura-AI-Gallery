package ai.sakana.aura.gallery.presentation

import ai.sakana.aura.gallery.domain.model.MediaItem
import ai.sakana.aura.gallery.domain.agent.ShotSequence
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

        val raw = results.single().second
        val result = JsonParser.parseString(
            AgentToolResultSanitizer.sanitizeForNativeToolResponse("search_media", raw),
        ).asJsonObject
        assertTrue(result.toString(), result.get("ok").asBoolean)
        assertEquals(2, result.get("count").asInt)
        assertEquals(2, result.getAsJsonArray("items").size())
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

        val result = JsonParser.parseString(results.single().second).asJsonObject
        assertFalse(result.get("ok").asBoolean)
        assertEquals(0, refreshCalls)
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
        assertTrue(JsonParser.parseString(results.single().second).asJsonObject.get("ok").asBoolean)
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
                onActionResult = { result -> published.add(result); Unit },
            )
        } catch (_: CancellationException) {
            wasCancelled = true
        }

        assertTrue(wasCancelled)
        assertEquals(1, refreshCalls)
        assertEquals(1, published.size)
        assertEquals("refresh_library", published.single().first)
        assertTrue(JsonParser.parseString(published.single().second).asJsonObject.get("ok").asBoolean)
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

        assertFalse(JsonParser.parseString(results.single().second).asJsonObject.get("ok").asBoolean)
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
        assertTrue(JsonParser.parseString(results.single().second).asJsonObject.get("ok").asBoolean)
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

        val raw = results.single().second
        val result = JsonParser.parseString(
            AgentToolResultSanitizer.sanitizeForNativeToolResponse("find_continuation_shots", raw),
        ).asJsonObject
        assertTrue(result.get("ok").asBoolean)
        val group = result.getAsJsonArray("suggestions").single().asJsonObject
        assertEquals(2, group.getAsJsonArray("media").size())
        assertEquals(listOf(suggestion), updated)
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
