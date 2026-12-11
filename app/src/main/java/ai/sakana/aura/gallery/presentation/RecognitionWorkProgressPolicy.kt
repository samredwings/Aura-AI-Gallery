package ai.sakana.aura.gallery.presentation

/** Keeps the library size visible while WorkManager has not published its first progress update. */
internal object RecognitionWorkProgressPolicy {
    fun resolveTotal(reportedTotal: Int, lastKnownTotal: Int, indexedMediaCount: Int, isRunning: Boolean): Int {
        if (reportedTotal > 0) return reportedTotal
        if (isRunning) return maxOf(lastKnownTotal, indexedMediaCount, 0)
        return lastKnownTotal.coerceAtLeast(0)
    }
}
