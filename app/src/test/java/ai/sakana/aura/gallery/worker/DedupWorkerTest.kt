package ai.sakana.aura.gallery.worker

import ai.sakana.aura.gallery.data.deduplication.ExactDuplicateGroup
import ai.sakana.aura.gallery.data.deduplication.ExactDuplicateScanResult
import ai.sakana.aura.gallery.data.deduplication.SimilarScanResult
import ai.sakana.aura.gallery.data.local.MediaItemEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DedupWorkerTest {
    @Test
    fun doWorkSuccessDataContainsGroupCountsWastedBytesAndDiagnostics() {
        val keep = media(1, 2_048L)
        val duplicate = media(2, 2_048L)
        val exact = ExactDuplicateScanResult(
            groups = listOf(ExactDuplicateGroup("sha256", listOf(keep, duplicate), keep.contentUri)),
            hashedCount = 2,
            reusedHashCount = 1,
            skippedPickerCount = 0,
            unreadableUris = listOf("content://unreadable"),
        )
        val similar = SimilarScanResult(
            groups = emptyList(),
            hashedCount = 4,
            reusedHashCount = 3,
            failedUris = listOf("content://failed"),
            degenerateCount = 2,
        )

        val output = DedupWorkerContract.outputData(exact, similar)

        assertEquals(1, output.getInt(DedupWorker.KEY_EXACT_GROUPS, -1))
        assertEquals(2_048L, output.getLong(DedupWorker.KEY_EXACT_WASTED_BYTES, -1L))
        assertEquals(0, output.getInt(DedupWorker.KEY_SIMILAR_GROUPS, -1))
        assertEquals(2, output.getInt(DedupWorker.KEY_HASHED_EXACT, -1))
        assertEquals(4, output.getInt(DedupWorker.KEY_HASHED_PERCEPTUAL, -1))
        assertEquals(2, output.getInt(DedupWorker.KEY_FAILED, -1))
    }

    @Test
    fun retriesFailuresOnlyUntilTheMaximumAttemptCount() {
        assertTrue(DedupWorkerContract.shouldRetry(0))
        assertTrue(DedupWorkerContract.shouldRetry(1))
        assertFalse(DedupWorkerContract.shouldRetry(2))
        assertFalse(DedupWorkerContract.shouldRetry(3))
    }

    private fun media(id: Long, size: Long) = MediaItemEntity(
        id = id,
        volumeName = "external",
        mediaStoreId = id,
        contentUri = "content://media/external/images/media/$id",
        displayName = "image-$id.jpg",
        mimeType = "image/jpeg",
        sizeBytes = size,
        dateTakenEpochMillis = 1_700_000_000_000L,
        width = 1_600,
        height = 1_200,
        sourceType = "MEDIA_STORE",
    )
}
