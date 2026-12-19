package ai.sakana.aura.gallery.data.recognition

import android.content.Context
import android.media.MediaExtractor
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
