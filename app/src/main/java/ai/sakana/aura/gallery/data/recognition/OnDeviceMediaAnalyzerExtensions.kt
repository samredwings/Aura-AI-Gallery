package ai.sakana.aura.gallery.data.recognition

import android.graphics.Bitmap
import ai.sakana.aura.gallery.domain.model.MediaItem

data class VideoFrameEmbeddingResult(
    val videoUri: String,
    val timestampMillis: Long,
    val vector: FloatArray,
)

fun OnDeviceMediaAnalyzer.analyzeVideoFramesWithDedup(
    item: MediaItem,
    videoFrameExtractor: VideoFrameExtractor,
    embedSceneBitmap: (Bitmap) -> FloatArray,
    allowLargeVideos: Boolean = false,
    onStage: (String) -> Unit = {},
): List<VideoFrameEmbeddingResult> {
    onStage("Extracting sample frames")
    val sampled = videoFrameExtractor.extractGenerationFrames(item, allowLargeVideos)
    val accepted = ArrayList<VideoFrameEmbeddingResult>()
    var previousVector: FloatArray? = null

    try {
        onStage("Generating scene features")
        sampled.forEach { frame ->
            val vector = embedSceneBitmap(frame.bitmap224)
            val prev = previousVector
            val isDuplicate = prev != null && cosineDot(prev, vector) > VideoFrameExtractor.TEMPORAL_DEDUP_COSINE_THRESHOLD
            if (!isDuplicate) {
                accepted += VideoFrameEmbeddingResult(
                    videoUri = item.contentUri,
                    timestampMillis = frame.timestampMillis,
                    vector = vector,
                )
                previousVector = vector
            }
        }
        return accepted
    } finally {
        // Recycle every sampled bitmap, including frames not reached after a failed inference.
        sampled.forEach { frame -> if (!frame.bitmap224.isRecycled) frame.bitmap224.recycle() }
    }
}

internal fun SFaceFaceEmbedder.embedFacesInBatches(
    faceRequests: List<Pair<Bitmap, FaceLandmarks>>,
    batchSize: Int = 16,
): List<FloatArray?> {
    val results = ArrayList<FloatArray?>(faceRequests.size)
    faceRequests.chunked(batchSize).forEach { batch ->
        batch.forEach { (bitmap, landmarks) ->
            results += embed(bitmap, landmarks)
        }
    }
    return results
}

private fun cosineDot(a: FloatArray, b: FloatArray): Float {
    if (a.size != b.size || a.isEmpty()) return 0f
    var dot = 0.0
    for (i in a.indices) dot += a[i].toDouble() * b[i].toDouble()
    return dot.toFloat()
}
