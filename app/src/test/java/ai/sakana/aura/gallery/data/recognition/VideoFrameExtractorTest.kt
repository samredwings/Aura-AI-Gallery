package ai.sakana.aura.gallery.data.recognition

import android.app.Application
import ai.sakana.aura.gallery.domain.model.MediaItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoFrameExtractorTest {
    private val extractor = VideoFrameExtractor(Application())

    @Test
    fun `short video under 10s produces three evenly spaced timestamps`() {
        val timestamps = extractor.computeSampleTimestampsMillis(5_000L)
        assertEquals(3, timestamps.size)
        assertEquals(listOf(833L, 2500L, 4166L), timestamps)
    }

    @Test
    fun `long video sampling is capped to three evenly distributed frames`() {
        val timestamps = extractor.computeSampleTimestampsMillis(600_000L)
        assertEquals(3, timestamps.size)
        assertEquals(listOf(100_000L, 300_000L, 500_000L), timestamps)
    }

    @Test
    fun `generation indexing samples at most six evenly spaced timestamps`() {
        val timestamps = extractor.computeSampleTimestampsMillis(12_000L, sampleCount = 6)
        assertEquals(6, timestamps.size)
        assertEquals(listOf(1_000L, 3_000L, 5_000L, 7_000L, 9_000L, 11_000L), timestamps)
        assertEquals(6, extractor.computeSampleTimestampsMillis(12_000L, sampleCount = 99).size)
    }

    @Test
    fun `skips videos longer than the initial analysis duration limit`() {
        val longVideo = MediaItem(
            id = 2L,
            contentUri = "content://media/external/video/media/2",
            displayName = "long.mp4",
            mimeType = "video/mp4",
            sizeBytes = 100L * 1024L * 1024L,
            dateTakenEpochMillis = 0L,
            dateModifiedEpochMillis = 0L,
            width = 1920,
            height = 1080,
            durationMillis = VideoFrameExtractor.MAX_INITIAL_VIDEO_DURATION_MS + 1L,
            isFavorite = false,
        )
        assertFalse(extractor.isEligibleForInitialAnalysis(longVideo))
    }

    @Test
    fun `skips oversized or overlong video initially unless enabled`() {
        val bigVideo = MediaItem(
            id = 1L,
            contentUri = "content://media/external/video/media/1",
            displayName = "big.mp4",
            mimeType = "video/mp4",
            sizeBytes = 600L * 1024L * 1024L,
            dateTakenEpochMillis = 0L,
            dateModifiedEpochMillis = 0L,
            width = 1920,
            height = 1080,
            durationMillis = 60_000L,
            isFavorite = false,
        )
        assertFalse(extractor.isEligibleForInitialAnalysis(bigVideo, allowLargeVideos = false))
        assertTrue(extractor.isEligibleForInitialAnalysis(bigVideo, allowLargeVideos = true))
    }
}
