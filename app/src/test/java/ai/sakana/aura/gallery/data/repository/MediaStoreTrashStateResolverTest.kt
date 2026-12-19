package ai.sakana.aura.gallery.data.repository

import org.junit.Assert.assertEquals
import org.junit.Test

class MediaStoreTrashStateResolverTest {
    @Test
    fun `system trash state from MediaStore places an item in Recently Deleted`() {
        val result = MediaStoreTrashStateResolver.resolve(
            existingAuraTrashed = false,
            existingSystemTrashed = false,
            existingTrashedAtEpochMillis = 0L,
            freshSystemTrashed = true,
            nowEpochMillis = 9_000L,
        )

        assertEquals(true, result.isTrashed)
        assertEquals(false, result.isAuraTrashed)
        assertEquals(true, result.isSystemTrashed)
        assertEquals(9_000L, result.trashedAtEpochMillis)
    }

    @Test
    fun `external system restore clears system trash but preserves Aura-only trash`() {
        val result = MediaStoreTrashStateResolver.resolve(
            existingAuraTrashed = true,
            existingSystemTrashed = true,
            existingTrashedAtEpochMillis = 8_000L,
            freshSystemTrashed = false,
            nowEpochMillis = 9_000L,
        )

        assertEquals(true, result.isTrashed)
        assertEquals(true, result.isAuraTrashed)
        assertEquals(false, result.isSystemTrashed)
        assertEquals(8_000L, result.trashedAtEpochMillis)
    }

    @Test
    fun `unknown system state preserves the previous provider state`() {
        val result = MediaStoreTrashStateResolver.resolve(
            existingAuraTrashed = false,
            existingSystemTrashed = true,
            existingTrashedAtEpochMillis = 8_000L,
            freshSystemTrashed = null,
            nowEpochMillis = 9_000L,
        )

        assertEquals(true, result.isTrashed)
        assertEquals(true, result.isSystemTrashed)
        assertEquals(8_000L, result.trashedAtEpochMillis)
    }

    @Test
    fun `fully restored item clears trash timestamp`() {
        val result = MediaStoreTrashStateResolver.resolve(
            existingAuraTrashed = false,
            existingSystemTrashed = true,
            existingTrashedAtEpochMillis = 8_000L,
            freshSystemTrashed = false,
            nowEpochMillis = 9_000L,
        )

        assertEquals(false, result.isTrashed)
        assertEquals(false, result.isSystemTrashed)
        assertEquals(0L, result.trashedAtEpochMillis)
    }
}
