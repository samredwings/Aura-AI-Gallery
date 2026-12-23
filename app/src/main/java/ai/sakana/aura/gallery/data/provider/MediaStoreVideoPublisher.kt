package ai.sakana.aura.gallery.data.provider

import android.content.ContentValues
import android.content.Context
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** Publishes a completed MP4 as a new gallery item and tracks the durable publish boundary. */
@Singleton
class MediaStoreVideoPublisher @Inject constructor(
    @param:ApplicationContext private val context: Context,
) {
    suspend fun save(
        sourceFile: File,
        displayName: String,
        relativePath: String,
        title: String? = null,
        onCreated: (Uri) -> Unit = {},
        onPublished: (Uri) -> Unit = {},
    ): Uri = withContext(Dispatchers.IO) {
        require(sourceFile.isFile && sourceFile.length() >= MIN_MP4_BYTES) {
            "The generated MP4 is empty or incomplete."
        }
        validatePlayableMp4(sourceFile)
        val now = System.currentTimeMillis()
        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, displayName)
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            title?.let { put(MediaStore.Video.Media.TITLE, it) }
            put(MediaStore.Video.Media.DATE_ADDED, now / 1_000L)
            put(MediaStore.Video.Media.DATE_MODIFIED, now / 1_000L)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Video.Media.RELATIVE_PATH, relativePath)
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }
        }
        val resolver = context.contentResolver
        val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
            ?: throw IOException("Android couldn't create a gallery entry for the generated video.")
        var publishedToGallery = false
        try {
            onCreated(uri)
            var copiedBytes = 0L
            resolver.openOutputStream(uri, "w")?.use { output ->
                sourceFile.inputStream().buffered().use { input ->
                    val buffer = ByteArray(COPY_BUFFER_BYTES)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val count = input.read(buffer)
                        if (count < 0) break
                        copiedBytes += count
                        output.write(buffer, 0, count)
                    }
                }
            } ?: throw IOException("Android couldn't open the generated video destination.")
            check(copiedBytes == sourceFile.length() && copiedBytes >= MIN_MP4_BYTES) {
                "Android saved an incomplete generated video."
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val published = resolver.update(
                    uri,
                    ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) },
                    null,
                    null,
                )
                check(published > 0) { "Android couldn't publish the generated video to the gallery." }
            }
            publishedToGallery = true
            // This callback is intentionally after IS_PENDING is cleared. A caller can now
            // retain this URI even if its dispatcher is cancelled before save() returns.
            onPublished(uri)
            uri
        } catch (error: Throwable) {
            if (!publishedToGallery) {
                runCatching { resolver.delete(uri, null, null) }
            }
            throw error
        }
    }

    private fun validatePlayableMp4(file: File) {
        val extractor = MediaExtractor()
        val hasVideoTrack = try {
            extractor.setDataSource(file.absolutePath)
            (0 until extractor.trackCount).any { index ->
                val format = extractor.getTrackFormat(index)
                val mime = format.getString(MediaFormat.KEY_MIME).orEmpty()
                mime.startsWith("video/")
            }
        } catch (error: Exception) {
            throw IOException("The generated video file is unreadable or corrupt.", error)
        } finally {
            runCatching { extractor.release() }
        }
        if (!hasVideoTrack) {
            throw IOException("The generated video does not contain a valid video track.")
        }

        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(file.absolutePath)
            val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            val width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
            val height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
            if (
                durationMs <= 0L ||
                width !in 1..MAX_VIDEO_DIMENSION ||
                height !in 1..MAX_VIDEO_DIMENSION ||
                width.toLong() * height.toLong() > MAX_VIDEO_PIXELS
            ) {
                throw IOException("The generated video has invalid or oversized duration or dimensions.")
            }
            val frame = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                val maxEdge = maxOf(width, height)
                val scale = if (maxEdge > MAX_PROBE_FRAME_EDGE) MAX_PROBE_FRAME_EDGE.toFloat() / maxEdge else 1f
                val targetW = maxOf(1, (width * scale).toInt())
                val targetH = maxOf(1, (height * scale).toInt())
                retriever.getScaledFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, targetW, targetH)
            } else {
                retriever.getFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
            } ?: throw IOException("The generated video does not contain a decodable frame.")
            frame.recycle()
        } catch (error: IOException) {
            throw error
        } catch (error: Exception) {
            throw IOException("The generated video could not be decoded for playback.", error)
        } finally {
            runCatching { retriever.release() }
        }
    }

    private companion object {
        const val MIN_MP4_BYTES = 12L
        const val COPY_BUFFER_BYTES = 64 * 1024
        const val MAX_VIDEO_DIMENSION = 4096
        const val MAX_VIDEO_PIXELS = 4096L * 2160L
        const val MAX_PROBE_FRAME_EDGE = 256
    }
}
