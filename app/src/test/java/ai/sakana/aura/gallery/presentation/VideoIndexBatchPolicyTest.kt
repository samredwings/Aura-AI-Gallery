package ai.sakana.aura.gallery.presentation

import org.junit.Assert.assertEquals
import org.junit.Test

class VideoIndexBatchPolicyTest {
    private val videos = listOf("video-1", "video-2", "video-3", "video-4", "video-5")

    @Test
    fun firstRunStartsAtBeginningAndRespectsBatchSize() {
        assertEquals(listOf("video-1", "video-2"), VideoIndexBatchPolicy.nextBatch(videos, null, 2))
    }

    @Test
    fun nextRunResumesAfterLastAttemptedVideo() {
        assertEquals(listOf("video-3", "video-4"), VideoIndexBatchPolicy.nextBatch(videos, "video-2", 2))
    }

    @Test
    fun batchWrapsAroundAfterReachingEndOfLibrary() {
        assertEquals(listOf("video-5", "video-1"), VideoIndexBatchPolicy.nextBatch(videos, "video-4", 2))
    }

    @Test
    fun missingCursorRestartsSafelyAndInvalidLimitsAreBounded() {
        assertEquals(listOf("video-1"), VideoIndexBatchPolicy.nextBatch(videos, "removed-video", 1))
        assertEquals(emptyList<String>(), VideoIndexBatchPolicy.nextBatch(videos, null, 0))
    }
}
