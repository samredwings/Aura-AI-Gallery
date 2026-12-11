package ai.sakana.aura.gallery.data.repository

import ai.sakana.aura.gallery.data.local.MediaItemEntity
import ai.sakana.aura.gallery.data.local.MediaItemRefreshState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaStoreRefreshMergerTest {
    @Test
    fun refreshPreservesStableIdsFavoritesTrashAndHashesForUnchangedContent() {
        val fresh = mediaItem(sizeBytes = 1_000L, modifiedAt = 2_000L)
        val existing = refreshState(
            id = 77L,
            favorite = true,
            trashed = true,
            trashedAt = 3_000L,
            sizeBytes = fresh.sizeBytes,
            modifiedAt = fresh.dateModifiedEpochMillis,
            sha256 = "sha-before-refresh",
            perceptualHash = 0x1234L,
        )

        val result = MediaStoreRefreshMerger.merge(listOf(fresh), mapOf(fresh.contentUri to existing)).single()

        assertEquals(77L, result.id)
        assertTrue(result.isFavorite)
        assertTrue(result.isAvailable)
        assertTrue(result.isTrashed)
        assertEquals(3_000L, result.trashedAtEpochMillis)
        assertEquals("sha-before-refresh", result.sha256Hash)
        assertEquals(0x1234L, result.perceptualHash)
    }

    @Test
    fun contentHashCacheIsInvalidatedWhenFileSizeChanges() {
        val fresh = mediaItem(sizeBytes = 1_001L, modifiedAt = 2_000L)
        val existing = refreshState(
            sizeBytes = 1_000L,
            modifiedAt = fresh.dateModifiedEpochMillis,
            sha256 = "stale-sha",
            perceptualHash = 0x1234L,
        )

        val result = MediaStoreRefreshMerger.merge(listOf(fresh), mapOf(fresh.contentUri to existing)).single()

        assertNull(result.sha256Hash)
        assertNull(result.perceptualHash)
    }

    @Test
    fun contentHashCacheIsInvalidatedWhenModificationTimeChanges() {
        val fresh = mediaItem(sizeBytes = 1_000L, modifiedAt = 2_001L)
        val existing = refreshState(
            sizeBytes = fresh.sizeBytes,
            modifiedAt = 2_000L,
            sha256 = "stale-sha",
            perceptualHash = 0x1234L,
        )

        val result = MediaStoreRefreshMerger.merge(listOf(fresh), mapOf(fresh.contentUri to existing)).single()

        assertNull(result.sha256Hash)
        assertNull(result.perceptualHash)
    }

    @Test
    fun newMediaStartsWithNoUserStateAndIsCountedAsNew() {
        val fresh = mediaItem()
        val result = MediaStoreRefreshMerger.merge(listOf(fresh), emptyMap()).single()

        assertEquals(0L, result.id)
        assertEquals(false, result.isFavorite)
        assertEquals(false, result.isTrashed)
        assertTrue(result.isAvailable)
        assertEquals(1, MediaStoreRefreshMerger.countNew(listOf(fresh), emptyMap()))
    }

    @Test
    fun unchangedRowsAreNotIncludedInTheUpsertBatch() {
        val existing = mediaItem().copy(id = 77L, isAvailable = true)
        val changed = existing.copy(displayName = "renamed.jpg")
        val added = mediaItem().copy(contentUri = "content://media/external/images/media/99")

        val changedRows = MediaStoreRefreshMerger.changedItems(
            mergedItems = listOf(existing, changed, added),
            existingByUri = mapOf(existing.contentUri to existing),
        )

        assertEquals(listOf(changed, added), changedRows)
    }

    private fun mediaItem(
        sizeBytes: Long = 1_000L,
        modifiedAt: Long = 2_000L,
    ) = MediaItemEntity(
        volumeName = "external",
        mediaStoreId = 12L,
        contentUri = "content://media/external/images/media/12",
        displayName = "test.jpg",
        mimeType = "image/jpeg",
        sizeBytes = sizeBytes,
        dateTakenEpochMillis = 1_000L,
        width = 1_600,
        height = 1_200,
        sourceType = "MEDIA_STORE",
        isAvailable = false,
        dateModifiedEpochMillis = modifiedAt,
    )

    private fun refreshState(
        id: Long = 77L,
        favorite: Boolean = false,
        trashed: Boolean = false,
        trashedAt: Long = 0L,
        sizeBytes: Long,
        modifiedAt: Long,
        sha256: String?,
        perceptualHash: Long?,
    ) = MediaItemRefreshState(
        id = id,
        contentUri = "content://media/external/images/media/12",
        isFavorite = favorite,
        isTrashed = trashed,
        trashedAtEpochMillis = trashedAt,
        sizeBytes = sizeBytes,
        dateModifiedEpochMillis = modifiedAt,
        sha256Hash = sha256,
        perceptualHash = perceptualHash,
    )
}
