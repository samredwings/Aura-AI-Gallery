package ai.sakana.aura.gallery.presentation

/** Keeps the 100-video work limit from restarting at the same beginning on every run. */
internal object VideoIndexBatchPolicy {
    fun nextBatch(videoUris: List<String>, lastProcessedUri: String?, batchSize: Int): List<String> {
        if (videoUris.isEmpty() || batchSize <= 0) return emptyList()
        val previousIndex = lastProcessedUri?.let(videoUris::indexOf)?.takeIf { it >= 0 }
        val startIndex = previousIndex?.let { (it + 1) % videoUris.size } ?: 0
        val count = batchSize.coerceAtMost(videoUris.size)
        return List(count) { offset -> videoUris[(startIndex + offset) % videoUris.size] }
    }
}
