package ai.sakana.aura.gallery.domain.agent

import ai.sakana.aura.gallery.domain.model.MediaItem
import org.junit.Assert.assertEquals
import org.junit.Test

class AgentMediaSearchTest {
    private val photo = media(
        id = 1,
        name = "Sunset Beach.jpg",
        mime = "image/jpeg",
        mediaType = "IMAGE",
        bucket = "Vacation",
        path = "Pictures/Trips/",
    )
    private val video = media(
        id = 2,
        name = "Beach Walk.mp4",
        mime = "video/mp4",
        mediaType = "VIDEO",
        bucket = "Camera",
        path = "DCIM/Camera/",
    )
    private val screenshot = media(
        id = 3,
        name = "Payment.png",
        mime = "image/png",
        mediaType = "IMAGE",
        bucket = "Screenshots",
        path = "Pictures/Screenshots/",
    )

    @Test
    fun filtersPhotosAndVideosByTheirAliases() {
        val source = listOf(photo, video, screenshot)

        assertEquals(listOf(photo, screenshot), AgentMediaSearch.matchingMedia("", "photo", source))
        assertEquals(listOf(video), AgentMediaSearch.matchingMedia("", "videos", source))
        assertEquals(listOf(photo, screenshot), AgentMediaSearch.matchingMedia("", "images", source))
    }

    @Test
    fun searchesNameFolderPathAndMimeTypeCaseInsensitively() {
        val source = listOf(photo, video, screenshot)

        assertEquals(listOf(photo), AgentMediaSearch.matchingMedia("SUNSET", "photo", source))
        assertEquals(listOf(photo), AgentMediaSearch.matchingMedia("vacation", "all", source))
        assertEquals(listOf(video), AgentMediaSearch.matchingMedia("dcim/camera", "video", source))
        assertEquals(listOf(screenshot), AgentMediaSearch.matchingMedia("image/png", "image", source))
    }

    @Test
    fun broadLatestAndEmptyQueriesReturnAllItemsOfRequestedType() {
        val source = listOf(photo, video, screenshot)
        val expected = listOf(photo, screenshot)

        listOf("", "  ", "all", "everything", "latest", "latest photo", "latest video").forEach { query ->
            assertEquals(query, expected, AgentMediaSearch.matchingMedia(query, "photo", source))
        }
    }

    @Test
    fun unknownMediaTypeDoesNotFilterOutValidSourceItems() {
        val source = listOf(photo, video, screenshot)

        assertEquals(source, AgentMediaSearch.matchingMedia(" ", "unknown", source))
    }

    @Test
    fun searchDoesNotReturnItemsOutsideSuppliedSource() {
        val source = listOf(video)

        assertEquals(emptyList<MediaItem>(), AgentMediaSearch.matchingMedia("sunset", "all", source))
        assertEquals(listOf(video), AgentMediaSearch.matchingMedia("beach", "all", source))
    }

    private fun media(
        id: Long,
        name: String,
        mime: String,
        mediaType: String,
        bucket: String,
        path: String,
    ) = MediaItem(
        id = id,
        contentUri = "content://media/external/$id",
        displayName = name,
        mimeType = mime,
        sizeBytes = 1_024L,
        dateTakenEpochMillis = id * 1_000L,
        width = 100,
        height = 100,
        isFavorite = false,
        mediaType = mediaType,
        bucketName = bucket,
        relativePath = path,
    )
}
