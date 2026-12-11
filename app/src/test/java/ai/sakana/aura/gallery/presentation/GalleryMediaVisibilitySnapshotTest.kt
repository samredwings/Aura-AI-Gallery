package ai.sakana.aura.gallery.presentation

import ai.sakana.aura.gallery.domain.model.MediaItem
import ai.sakana.aura.gallery.platform.MediaAccessLevel
import org.junit.Assert.assertEquals
import org.junit.Test

class GalleryMediaVisibilitySnapshotTest {
    @Test
    fun `full access retains granted media and picker items while producing matching uri set`() {
        val image = mediaItem("content://image/1", mediaType = "IMAGE")
        val video = mediaItem("content://video/2", mediaType = "VIDEO")
        val snapshot = createGalleryMediaVisibilitySnapshot(
            items = listOf(image, video),
            accessLevel = MediaAccessLevel.FULL,
            partialSnapshotReady = true,
            grantedMediaTypes = setOf("IMAGE", "VIDEO"),
        )

        assertEquals(listOf(image, video), snapshot.items)
        assertEquals(setOf(image.contentUri, video.contentUri), snapshot.contentUris)
    }

    @Test
    fun `partial access includes only selected granted collection after snapshot is ready`() {
        val image = mediaItem("content://image/1", mediaType = "IMAGE")
        val video = mediaItem("content://video/2", mediaType = "VIDEO")
        val picker = mediaItem("content://picker/3", sourceType = "PICKER")
        val snapshot = createGalleryMediaVisibilitySnapshot(
            items = listOf(image, video, picker),
            accessLevel = MediaAccessLevel.PARTIAL,
            partialSnapshotReady = true,
            grantedMediaTypes = setOf("IMAGE"),
        )

        assertEquals(listOf(image, picker), snapshot.items)
        assertEquals(setOf(image.contentUri, picker.contentUri), snapshot.contentUris)
    }

    @Test
    fun `partial access hides all media store rows until selected allow list is rescanned`() {
        val image = mediaItem("content://image/1", mediaType = "IMAGE")
        val picker = mediaItem("content://picker/2", sourceType = "PICKER")
        val snapshot = createGalleryMediaVisibilitySnapshot(
            items = listOf(image, picker),
            accessLevel = MediaAccessLevel.PARTIAL,
            partialSnapshotReady = false,
            grantedMediaTypes = setOf("IMAGE"),
        )

        assertEquals(listOf(picker), snapshot.items)
        assertEquals(setOf(picker.contentUri), snapshot.contentUris)
    }

    @Test
    fun `denied access never exposes cached media store rows`() {
        val image = mediaItem("content://image/1", mediaType = "IMAGE")
        val picker = mediaItem("content://picker/2", sourceType = "PICKER")
        val snapshot = createGalleryMediaVisibilitySnapshot(
            items = listOf(image, picker),
            accessLevel = MediaAccessLevel.DENIED,
            partialSnapshotReady = false,
            grantedMediaTypes = emptySet(),
        )

        assertEquals(listOf(picker), snapshot.items)
        assertEquals(setOf(picker.contentUri), snapshot.contentUris)
    }

    private fun mediaItem(
        uri: String,
        mediaType: String = "IMAGE",
        sourceType: String = "MEDIA_STORE",
    ) = MediaItem(
        id = uri.hashCode().toLong(),
        contentUri = uri,
        displayName = null,
        mimeType = if (mediaType == "VIDEO") "video/mp4" else "image/jpeg",
        sizeBytes = 1L,
        dateTakenEpochMillis = 1L,
        width = 1,
        height = 1,
        isFavorite = false,
        mediaType = mediaType,
        sourceType = sourceType,
    )
}
