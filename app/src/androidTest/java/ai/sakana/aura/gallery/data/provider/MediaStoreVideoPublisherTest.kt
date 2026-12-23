package ai.sakana.aura.gallery.data.provider

import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.io.IOException
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MediaStoreVideoPublisherTest {
    private val instrumentationContext: Context = InstrumentationRegistry.getInstrumentation().context
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun generatedMp4IsCopiedAndPublishedIntoTheGallery() = runBlocking {
        val bytes = validMp4Bytes()
        val source = sourceFile(bytes)
        var savedUri: Uri? = null
        val createdUri = AtomicReference<Uri?>(null)
        val publishedUri = AtomicReference<Uri?>(null)
        try {
            savedUri = MediaStoreVideoPublisher(context).save(
                sourceFile = source,
                displayName = "Aura_Test_MediaStore.mp4",
                relativePath = "Movies/Aura AI Generated",
                onCreated = createdUri::set,
                onPublished = publishedUri::set,
            )

            assertEquals(savedUri, createdUri.get())
            assertEquals(savedUri, publishedUri.get())
            assertPublishedVideo(requireNotNull(savedUri), bytes, "Movies/Aura AI Generated", "Aura_Test_MediaStore.mp4")
        } finally {
            savedUri?.let { context.contentResolver.delete(it, null, null) }
            source.delete()
        }
    }

    @Test
    fun publishedUriRemainsAvailableWhenCallerIsCancelledAtTheIoReturnBoundary() = runBlocking {
        val bytes = validMp4Bytes()
        val source = sourceFile(bytes)
        val parent = Job()
        val publishedUri = AtomicReference<Uri?>(null)
        val savingJob = CoroutineScope(parent + Dispatchers.Default).launch {
            MediaStoreVideoPublisher(context).save(
                sourceFile = source,
                displayName = "Aura_Cancel_Return.mp4",
                relativePath = "Movies/Aura AI Generated",
                onPublished = { uri ->
                    // This is the exact hand-off boundary where withContext may discard
                    // its return value after the caller is cancelled.
                    publishedUri.set(uri)
                    parent.cancel()
                },
            )
        }
        try {
            savingJob.join()
            val uri = publishedUri.get()
            assertNotNull("The completed MediaStore URI must be retained before dispatch returns", uri)
            assertPublishedVideo(uri!!, bytes, "Movies/Aura AI Generated", "Aura_Cancel_Return.mp4")
        } finally {
            publishedUri.get()?.let { context.contentResolver.delete(it, null, null) }
            parent.cancel()
            source.delete()
        }
    }

    @Test
    fun rejectsAnFtypHeaderWithoutAPlayableVideoTrack() = runBlocking {
        val source = sourceFile(
            byteArrayOf(
                0, 0, 0, 24, 'f'.code.toByte(), 't'.code.toByte(), 'y'.code.toByte(), 'p'.code.toByte(),
                'i'.code.toByte(), 's'.code.toByte(), 'o'.code.toByte(), 'm'.code.toByte(),
            ) + ByteArray(4_096) { (it % 251).toByte() },
        )
        var rejected = false
        try {
            MediaStoreVideoPublisher(context).save(
                sourceFile = source,
                displayName = "Aura_Invalid_MediaStore.mp4",
                relativePath = "Movies/Aura AI Generated",
            )
        } catch (_: IOException) {
            rejected = true
        } finally {
            source.delete()
        }
        assertTrue("An MP4 signature alone must not pass playability validation", rejected)
    }

    @Test
    fun editedVideoUsesTheVideoStudioFolderAndTitle() = runBlocking {
        val bytes = validMp4Bytes()
        val source = sourceFile(bytes)
        var savedUri: Uri? = null
        try {
            savedUri = MediaStoreVideoPublisher(context).save(
                sourceFile = source,
                displayName = "Aura_trim_test.mp4",
                relativePath = "Movies/Aura AI Edits",
                title = "Aura Trim",
            )

            assertPublishedVideo(requireNotNull(savedUri), bytes, "Movies/Aura AI Edits", "Aura_trim_test.mp4")
        } finally {
            savedUri?.let { context.contentResolver.delete(it, null, null) }
            source.delete()
        }
    }

    private fun assertPublishedVideo(
        uri: Uri,
        expectedBytes: ByteArray,
        expectedRelativePath: String,
        expectedDisplayName: String,
    ) {
        context.contentResolver.query(
            uri,
            buildList {
                add(MediaStore.Video.Media.SIZE)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) add(MediaStore.Video.Media.IS_PENDING)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) add(MediaStore.Video.Media.RELATIVE_PATH)
                add(MediaStore.Video.Media.DISPLAY_NAME)
            }.toTypedArray(),
            null,
            null,
            null,
        )?.use { cursor ->
            assertTrue("The generated MP4 must exist in MediaStore", cursor.moveToFirst())
            assertEquals(expectedBytes.size.toLong(), cursor.getLong(0))
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                assertEquals(0, cursor.getInt(1))
                assertEquals(expectedRelativePath, cursor.getString(2).trimEnd('/'))
                assertEquals(expectedDisplayName, cursor.getString(3))
            }
        } ?: throw AssertionError("MediaStore did not return a cursor for the generated MP4")

        val actualBytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            ?: throw AssertionError("The generated MP4 cannot be opened after publication")
        assertTrue(expectedBytes.contentEquals(actualBytes))
    }

    private fun sourceFile(bytes: ByteArray): File =
        File.createTempFile("aura-generated-video-test-", ".mp4", context.cacheDir).apply {
            writeBytes(bytes)
        }

    private fun validMp4Bytes(): ByteArray =
        instrumentationContext.assets.open("publisher-test-fixture.mp4").use { it.readBytes() }
}
