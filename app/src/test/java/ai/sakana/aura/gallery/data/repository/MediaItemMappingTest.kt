package ai.sakana.aura.gallery.data.repository

import ai.sakana.aura.gallery.data.local.MediaItemEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaItemMappingTest {
    @Test
    fun mapsAllUserVisibleAndLifecycleFieldsIntoTheDomainModel() {
        val entity = MediaItemEntity(
            id = 42L,
            volumeName = "external",
            mediaStoreId = 9001L,
            contentUri = "content://media/external/video/media/9001",
            displayName = "concert.mp4",
            mimeType = "video/mp4",
            sizeBytes = 8_192L,
            dateTakenEpochMillis = 1_700_000_000_000L,
            width = 1_920,
            height = 1_080,
            isFavorite = true,
            sourceType = "MEDIA_STORE",
            isAvailable = true,
            mediaType = "VIDEO",
            bucketName = "Concerts",
            relativePath = "Movies/Concerts",
            durationMillis = 93_000L,
            isTrashed = true,
            trashedAtEpochMillis = 1_700_000_100_000L,
            dateModifiedEpochMillis = 1_700_000_050_000L,
        )

        val item = entity.toDomainMediaItem()

        assertEquals(entity.id, item.id)
        assertEquals(entity.contentUri, item.contentUri)
        assertEquals(entity.displayName, item.displayName)
        assertEquals(entity.mimeType, item.mimeType)
        assertEquals(entity.sizeBytes, item.sizeBytes)
        assertEquals(entity.dateTakenEpochMillis, item.dateTakenEpochMillis)
        assertEquals(entity.width, item.width)
        assertEquals(entity.height, item.height)
        assertTrue(item.isFavorite)
        assertEquals("VIDEO", item.mediaType)
        assertTrue(item.isVideo)
        assertEquals(entity.bucketName, item.bucketName)
        assertEquals(entity.relativePath, item.relativePath)
        assertEquals(entity.durationMillis, item.durationMillis)
        assertTrue(item.isTrashed)
        assertEquals(entity.trashedAtEpochMillis, item.trashedAtEpochMillis)
        assertEquals(entity.dateModifiedEpochMillis, item.dateModifiedEpochMillis)
        assertEquals(entity.sourceType, item.sourceType)
    }
    @Test
    fun mapsPhotoPickerSourceSeparatelyFromMediaStoreRows() {
        val picker = MediaItemEntity(
            volumeName = "picker",
            mediaStoreId = null,
            contentUri = "content://media/picker/selected-image",
            displayName = "selected.jpg",
            mimeType = "image/jpeg",
            sizeBytes = 128L,
            dateTakenEpochMillis = 1L,
            width = 10,
            height = 10,
            sourceType = "PICKER",
        )

        assertEquals("PICKER", picker.toDomainMediaItem().sourceType)
    }

}
