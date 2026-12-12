package ai.sakana.aura.gallery.data.recognition

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoIndexingDurationPolicyTest {
    @Test
    fun actualMetadataDurationIsCheckedWhenMediaStoreDurationIsMissing() {
        assertTrue(VideoIndexingDurationPolicy.shouldSkip(VideoFrameExtractor.MAX_INITIAL_VIDEO_DURATION_MS + 1L, allowLargeVideos = false))
    }

    @Test
    fun videoAtInitialDurationLimitRemainsEligible() {
        assertFalse(VideoIndexingDurationPolicy.shouldSkip(VideoFrameExtractor.MAX_INITIAL_VIDEO_DURATION_MS, allowLargeVideos = false))
    }

    @Test
    fun explicitLargeVideoModeBypassesInitialDurationLimit() {
        assertFalse(VideoIndexingDurationPolicy.shouldSkip(VideoFrameExtractor.MAX_INITIAL_VIDEO_DURATION_MS + 1L, allowLargeVideos = true))
    }
}
