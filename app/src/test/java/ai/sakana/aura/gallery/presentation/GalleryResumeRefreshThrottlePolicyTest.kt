package ai.sakana.aura.gallery.presentation

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GalleryResumeRefreshThrottlePolicyTest {
    @Test
    fun firstResumeAfterStartupCanRefresh() {
        assertTrue(GalleryResumeRefreshThrottlePolicy.shouldRefresh(lastCompletedAtMs = 0L, nowMs = 1L, isRefreshing = false))
    }

    @Test
    fun rapidLifecycleResumesDoNotRescanRecentlyRefreshedLibrary() {
        assertFalse(GalleryResumeRefreshThrottlePolicy.shouldRefresh(lastCompletedAtMs = 10_000L, nowMs = 20_000L, isRefreshing = false))
    }

    @Test
    fun resumeRefreshAllowedAfterCooldownExpires() {
        assertTrue(GalleryResumeRefreshThrottlePolicy.shouldRefresh(lastCompletedAtMs = 10_000L, nowMs = 10_000L + GalleryResumeRefreshThrottlePolicy.MIN_REFRESH_INTERVAL_MS, isRefreshing = false))
    }

    @Test
    fun resumeNeverQueuesASecondPassWhileCurrentScanIsActive() {
        assertFalse(GalleryResumeRefreshThrottlePolicy.shouldRefresh(lastCompletedAtMs = 0L, nowMs = 100_000L, isRefreshing = true))
    }
}
