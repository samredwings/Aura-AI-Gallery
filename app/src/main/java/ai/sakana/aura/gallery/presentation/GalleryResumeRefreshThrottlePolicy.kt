package ai.sakana.aura.gallery.presentation

internal object GalleryResumeRefreshThrottlePolicy {
    const val MIN_REFRESH_INTERVAL_MS = 30_000L

    fun shouldRefresh(lastCompletedAtMs: Long, nowMs: Long, isRefreshing: Boolean): Boolean {
        if (isRefreshing) return false
        if (lastCompletedAtMs <= 0L || nowMs < lastCompletedAtMs) return true
        return nowMs - lastCompletedAtMs >= MIN_REFRESH_INTERVAL_MS
    }
}
