package ai.sakana.aura.gallery.data.recognition

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import ai.sakana.aura.gallery.domain.model.MediaItem
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

internal object VideoIndexingDurationPolicy {
    fun shouldSkip(durationMillis: Long, allowLargeVideos: Boolean): Boolean =
        !allowLargeVideos && durationMillis > VideoFrameExtractor.MAX_INITIAL_VIDEO_DURATION_MS
}

data class SampledVideoFrame(
    val timestampMillis: Long,
    val bitmap224: Bitmap,
)

@Singleton
class VideoFrameExtractor @Inject constructor(
    @param:ApplicationContext private val context: Context,
) {
    fun isValidVideoSource(item: MediaItem): Boolean {
        if (!item.isVideo) return false
        if (!VideoSourceSignaturePolicy.requiresMpegTransportStreamValidation(item.mimeType, item.displayName)) {
            return true
        }
        return VideoSourceSignaturePolicy.hasValidMpegTransportStream(context, Uri.parse(item.contentUri))
    }

    fun isEligibleForInitialAnalysis(item: MediaItem, allowLargeVideos: Boolean = false): Boolean {
        if (!isValidVideoSource(item)) return false
        if (allowLargeVideos) return true
        if (item.sizeBytes > MAX_INITIAL_VIDEO_BYTES) return false
        if (item.durationMillis > MAX_INITIAL_VIDEO_DURATION_MS) return false
        return true
    }

    /** Returns a bounded, evenly spaced sample set regardless of source video duration. */
    fun computeSampleTimestampsMillis(
        durationMillis: Long,
        sampleCount: Int = MAX_VIDEO_SAMPLE_COUNT,
    ): List<Long> {
        if (durationMillis <= 0L) return emptyList()
        val boundedCount = sampleCount.coerceIn(1, MAX_GENERATION_FRAME_COUNT)
        return (0 until boundedCount).map { index ->
            val fraction = (index + 0.5) / boundedCount.toDouble()
            (durationMillis * fraction).toLong().coerceIn(0L, durationMillis - 1L)
        }.distinct()
    }

    /** Generation indexing keeps at most six 224px samples attached to the source video. */
    fun extractGenerationFrames(
        item: MediaItem,
        allowLargeVideos: Boolean = false,
    ): List<SampledVideoFrame> = extractFrames(
        item = item,
        allowLargeVideos = allowLargeVideos,
        sampleCount = MAX_GENERATION_FRAME_COUNT,
    )

    fun extractFrames(
        item: MediaItem,
        allowLargeVideos: Boolean = false,
        sampleCount: Int = MAX_VIDEO_SAMPLE_COUNT,
    ): List<SampledVideoFrame> {
        if (!isEligibleForInitialAnalysis(item, allowLargeVideos)) return emptyList()
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, Uri.parse(item.contentUri))
            val retrieverDuration = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
            val durationMs = VideoDurationResolver.resolveForSourceValidation(
                fallbackMediaStoreDurationMillis = item.durationMillis,
                retrieverDuration = retrieverDuration,
                videoTrackDurationMicros = VideoDurationResolver.readVideoTrackDurationMicros(context, Uri.parse(item.contentUri)),
            ) ?: throw IOException("Video duration could not be read from its source or MediaStore.")
            if (VideoIndexingDurationPolicy.shouldSkip(durationMs, allowLargeVideos)) {
                throw MediaAnalysisSkippedException("Video is longer than the 10-minute initial indexing limit.")
            }

            val timestamps = computeSampleTimestampsMillis(durationMs, sampleCount)
            val frames = ArrayList<SampledVideoFrame>(timestamps.size)
            try {
                timestamps.forEach { timeMs ->
                    val raw = if (Build.VERSION.SDK_INT >= 27) {
                        retriever.getScaledFrameAtTime(
                            timeMs * 1_000L,
                            MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                            SCENE_INPUT_SIZE,
                            SCENE_INPUT_SIZE,
                        )
                    } else {
                        retriever.getFrameAtTime(
                            timeMs * 1_000L,
                            MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                        )
                    } ?: return@forEach

                    val resized = if (raw.width == SCENE_INPUT_SIZE && raw.height == SCENE_INPUT_SIZE) {
                        raw
                    } else {
                        Bitmap.createScaledBitmap(raw, SCENE_INPUT_SIZE, SCENE_INPUT_SIZE, true)
                            .also { if (it !== raw) raw.recycle() }
                    }
                    frames += SampledVideoFrame(timestampMillis = timeMs, bitmap224 = resized)
                }
                return frames
            } catch (error: Throwable) {
                frames.forEach { frame -> if (!frame.bitmap224.isRecycled) frame.bitmap224.recycle() }
                throw error
            }
        } catch (error: SecurityException) {
            throw IOException("Aura no longer has access to this video.", error)
        } finally {
            runCatching { retriever.release() }
        }
    }

    companion object {
        const val SCENE_INPUT_SIZE = 224
        const val MAX_VIDEO_SAMPLE_COUNT = 3
        const val MAX_GENERATION_FRAME_COUNT = 6
        const val MAX_INITIAL_VIDEO_BYTES = 500L * 1024L * 1024L
        const val MAX_INITIAL_VIDEO_DURATION_MS = 10L * 60L * 1_000L
        const val TEMPORAL_DEDUP_COSINE_THRESHOLD = 0.95f
    }
}
