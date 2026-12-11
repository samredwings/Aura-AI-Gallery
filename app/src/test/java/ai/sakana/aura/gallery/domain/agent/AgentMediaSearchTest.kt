package ai.sakana.aura.gallery.domain.agent

import ai.sakana.aura.gallery.domain.model.MediaItem
import ai.sakana.aura.gallery.domain.recognition.DetectedFace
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


    @Test
    fun recognizesExplicitNaturalLanguageRequestsForMultiplePeople() {
        listOf("couple", "a couple", "pair", "two people", "two persons", "group photo", "family photo")
            .forEach { query -> assertEquals(query, true, AgentMediaSearch.requestsMultiplePeople(query)) }
        listOf("latest", "similar", "beach", "how many people are here")
            .forEach { query -> assertEquals(query, false, AgentMediaSearch.requestsMultiplePeople(query)) }
    }

    @Test
    fun findsPermittedPhotosWithTwoDistinctDetectedFaces() {
        val twoPeople = media(4, "IMG_004.jpg", "image/jpeg", "IMAGE", "Camera", "DCIM/Camera/")
        val onePerson = media(5, "IMG_005.jpg", "image/jpeg", "IMAGE", "Camera", "DCIM/Camera/")
        val clip = media(6, "VID_006.mp4", "video/mp4", "VIDEO", "Camera", "DCIM/Camera/")
        val samples = listOf(
            face(twoPeople.contentUri, 0), face(twoPeople.contentUri, 1),
            face(onePerson.contentUri, 0),
            face(clip.contentUri, 0), face(clip.contentUri, 1), face(clip.contentUri, 2),
        )

        assertEquals(
            listOf(twoPeople),
            AgentMediaSearch.matchingPhotosWithAtLeastFaces(listOf(twoPeople, onePerson, clip), samples),
        )
    }

    @Test
    fun neverReturnsFaceMatchesOutsideThePermissionFilteredSource() {
        val visible = media(7, "Visible.jpg", "image/jpeg", "IMAGE", "Camera", "DCIM/Camera/")
        val hidden = media(8, "Hidden.jpg", "image/jpeg", "IMAGE", "Camera", "DCIM/Camera/")
        val samples = listOf(face(hidden.contentUri, 0), face(hidden.contentUri, 1))

        assertEquals(
            emptyList<MediaItem>(),
            AgentMediaSearch.matchingPhotosWithAtLeastFaces(listOf(visible), samples),
        )
    }

    @Test
    fun countsDistinctFaceIndicesRatherThanDuplicateSamples() {
        val photoWithOneFace = media(9, "Portrait.jpg", "image/jpeg", "IMAGE", "Camera", "DCIM/Camera/")
        val samples = listOf(face(photoWithOneFace.contentUri, 0), face(photoWithOneFace.contentUri, 0))

        assertEquals(
            emptyList<MediaItem>(),
            AgentMediaSearch.matchingPhotosWithAtLeastFaces(listOf(photoWithOneFace), samples),
        )
    }

    private fun face(contentUri: String, faceIndex: Int) = DetectedFace(
        contentUri = contentUri,
        frameTimeMillis = 0L,
        faceIndex = faceIndex,
        leftNormalized = 0.1f,
        topNormalized = 0.1f,
        rightNormalized = 0.8f,
        bottomNormalized = 0.8f,
        yawDegrees = 0f,
        rollDegrees = 0f,
    )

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
