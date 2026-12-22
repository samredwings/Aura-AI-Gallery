package ai.sakana.aura.gallery.data.provider

import android.content.ContentValues
import android.content.Context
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
        onCreated(uri)
        try {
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
            // This callback is intentionally after IS_PENDING is cleared. A caller can now
            // retain this URI even if its dispatcher is cancelled before save() returns.
            onPublished(uri)
            uri
        } catch (error: Throwable) {
            runCatching { resolver.delete(uri, null, null) }
            throw error
        }
    }

    private companion object {
        const val MIN_MP4_BYTES = 12L
        const val COPY_BUFFER_BYTES = 64 * 1024
    }
}
