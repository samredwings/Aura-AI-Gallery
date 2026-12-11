package ai.sakana.aura.gallery.presentation

/** Keeps the library size visible while WorkManager has not published its first progress update. */
internal object RecognitionWorkProgressPolicy {
    fun stageLabel(reportedStage: String?, isRunning: Boolean): String =
        reportedStage?.trim()?.takeIf(String::isNotEmpty)
            ?: if (isRunning) "Queued for on-device analysis" else "Analysis complete"

    fun resolveTotal(reportedTotal: Int, lastKnownTotal: Int, indexedMediaCount: Int, isRunning: Boolean): Int {
        if (reportedTotal > 0) return reportedTotal
        if (isRunning) return maxOf(lastKnownTotal, indexedMediaCount, 0)
        return lastKnownTotal.coerceAtLeast(0)
    }
}
