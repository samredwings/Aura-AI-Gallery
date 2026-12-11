package ai.sakana.aura.gallery.data.mediastore

import ai.sakana.aura.gallery.data.local.MediaItemEntity
import org.junit.Assert.assertEquals
import org.junit.Test

class MediaStoreAccessSnapshotPolicyTest {
    @Test
    fun includesOnlyMediaStoreRowsFromSuccessfullyScannedCollections() {
        val image = media("image-1", "IMAGE")
        val video = media("video-1", "VIDEO")
        val scan = MediaStoreScanResult(
            items = listOf(image, video),
            completedMediaTypes = setOf("IMAGE"),
        )

        assertEquals(
            setOf(image.contentUri),
            MediaStoreAccessSnapshotPolicy.allowedUris(scan, emptyList()),
        )
    }

    @Test
    fun pickerUriGrantSurvivesDeniedOrIncompleteMediaStoreQueries() {
        val scan = MediaStoreScanResult(
            items = listOf(media("stale-image", "IMAGE"), media("stale-video", "VIDEO")),
            completedMediaTypes = emptySet(),
        )

        assertEquals(
            setOf("content://picker/selected"),
            MediaStoreAccessSnapshotPolicy.allowedUris(scan, listOf("content://picker/selected")),
        )
    }

    @Test
    fun ignoresPickerRowsInTheMediaStoreScanPayload() {
        val picker = media("picker", "IMAGE", sourceType = "PICKER")
        val scan = MediaStoreScanResult(listOf(picker), setOf("IMAGE"))

        assertEquals(
            emptySet<String>(),
            MediaStoreAccessSnapshotPolicy.allowedUris(scan, emptyList()),
        )
    }

    private fun media(id: String, type: String, sourceType: String = "MEDIA_STORE") =
        MediaItemEntity(
            volumeName = "external",
            mediaStoreId = id.hashCode().toLong(),
            contentUri = "content://media/$id",
            displayName = "$id.jpg",
            mimeType = if (type == "VIDEO") "video/mp4" else "image/jpeg",
            sizeBytes = 100L,
            dateTakenEpochMillis = 1L,
            width = 10,
            height = 10,
            sourceType = sourceType,
            mediaType = type,
        )
}
