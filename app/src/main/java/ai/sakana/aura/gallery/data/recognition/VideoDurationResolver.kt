package ai.sakana.aura.gallery.data.recognition

import android.content.Context
import android.media.MediaExtractor
import android.media.MediaMetadataRetriever
import android.media.MediaFormat
import android.net.Uri

/** Resolves duration from progressively lower-level Android metadata sources. */
internal object VideoDurationResolver {
    fun resolve(
        mediaStoreDurationMillis: Long,
        retrieverDuration: String?,
        videoTrackDurationMicros: Long?,
    ): Long? {
        mediaStoreDurationMillis.takeIf { it > 0L }?.let { return it }
        retrieverDuration?.toLongOrNull()?.takeIf { it > 0L }?.let { return it }
        return videoTrackDurationMicros
            ?.takeIf { it >= 1_000L }
            ?.div(1_000L)
            ?.takeIf { it > 0L }
    }

    /**
     * Uses current source-container metadata ahead of the MediaStore snapshot. MediaStore
     * duration can be stale or incomplete; preferring the greatest valid source duration avoids
     * sending an overlong source to services with a hard duration cap.
     */
    fun resolveForSourceValidation(
        fallbackMediaStoreDurationMillis: Long,
        retrieverDuration: String?,
        videoTrackDurationMicros: Long?,
    ): Long? {
        val retrieverMillis = retrieverDuration?.toLongOrNull()?.takeIf { it > 0L }
        val trackMillis = videoTrackDurationMicros
            ?.takeIf { it >= 1_000L }
            ?.div(1_000L)
            ?.takeIf { it > 0L }
        return listOfNotNull(retrieverMillis, trackMillis).maxOrNull()
            ?: fallbackMediaStoreDurationMillis.takeIf { it > 0L }
    }

    /** Reads duration from the current content URI for pre-upload validation. */
    fun readSourceDurationMillis(context: Context, uri: Uri, fallbackMediaStoreDurationMillis: Long): Long? {
        val retriever = MediaMetadataRetriever()
        val retrieverDuration = try {
            retriever.setDataSource(context, uri)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
        } catch (_: Exception) {
            null
        } finally {
            runCatching { retriever.release() }
        }
        val videoTrackDuration = readVideoTrackDurationMicros(context, uri)
        return resolveForSourceValidation(
            fallbackMediaStoreDurationMillis = fallbackMediaStoreDurationMillis,
            retrieverDuration = retrieverDuration,
            videoTrackDurationMicros = videoTrackDuration,
        )
    }

    /** MediaMetadataRetriever can omit duration for valid files; inspect the video track format next. */
    fun readVideoTrackDurationMicros(context: Context, uri: Uri): Long? {
        val extractor = MediaExtractor()
        return try {
            extractor.setDataSource(context, uri, null)
            (0 until extractor.trackCount).firstNotNullOfOrNull { index ->
                val format = extractor.getTrackFormat(index)
                val mime = format.getString(MediaFormat.KEY_MIME).orEmpty()
                if (!mime.startsWith("video/")) return@firstNotNullOfOrNull null
                if (!format.containsKey(MediaFormat.KEY_DURATION)) return@firstNotNullOfOrNull null
                format.getLong(MediaFormat.KEY_DURATION).takeIf { it >= 1_000L }
            }
        } catch (_: Exception) {
            null
        } finally {
            runCatching { extractor.release() }
        }
    }
}
