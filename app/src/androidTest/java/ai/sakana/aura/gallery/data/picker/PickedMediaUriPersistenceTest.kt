package ai.sakana.aura.gallery.data.picker

import android.content.ContentValues
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import coil3.SingletonImageLoader
import ai.sakana.aura.gallery.presentation.toShareableMediaUri
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PickedMediaUriPersistenceTest {
    @Test
    fun nonPersistableProviderUriIsCopiedAndDecodesThroughCoil() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, "aura-picked-uri-regression.png")
            put(MediaStore.MediaColumns.MIME_TYPE, "image/png")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.MediaColumns.RELATIVE_PATH, "Pictures/AuraUriRegression")
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
        }
        val sourceUri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            ?: throw AssertionError("Could not create the temporary MediaStore fixture")
        var privateUri: Uri? = null
        try {
            val bitmap = Bitmap.createBitmap(48, 32, Bitmap.Config.ARGB_8888)
            try {
                resolver.openOutputStream(sourceUri, "w")!!.use { output ->
                    assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, output))
                }
            } finally {
                bitmap.recycle()
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                resolver.update(sourceUri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
            }
            val sourceSize = resolver.openAssetFileDescriptor(sourceUri, "r")!!.use { it.length }
            val metadata = PickedMediaMetadata(
                displayName = "aura-picked-uri-regression.png",
                mimeType = "image/png",
                sizeBytes = sourceSize,
                dateTakenEpochMillis = 1L,
                width = 48,
                height = 32,
                durationMillis = 0L,
                dateModifiedEpochMillis = 1L,
                bucketName = "AuraUriRegression",
                relativePath = "Pictures/AuraUriRegression",
            )

            val persistence = PickedMediaUriPersistence(context)
            val result = persistence.ensureReadable(sourceUri, metadata)
            privateUri = result.uri

            assertTrue("MediaStore fixture must not grant a persistable read permission", result.copiedToPrivateStorage)
            assertEquals("file", result.uri.scheme)
            assertNotEquals(sourceUri, result.uri)
            assertTrue(result.sizeBytes > 0L)

            val shareUri = toShareableMediaUri(context, result.uri)
            assertEquals("content", shareUri.scheme)
            resolver.openInputStream(shareUri)!!.use { sharedCopy ->
                assertTrue("FileProvider should expose bytes to a granted recipient", sharedCopy.read() >= 0)
            }

            val request = ImageRequest.Builder(context)
                .data(result.uri)
                .build()
            val decoded = SingletonImageLoader.get(context).execute(request)
            assertTrue("Coil should decode the retained private copy", decoded is SuccessResult)
            assertEquals(48, (decoded as SuccessResult).image.width)
            assertEquals(32, decoded.image.height)

            val repeated = persistence.ensureReadable(sourceUri, metadata)
            assertEquals("Re-importing a URI should reuse its deterministic private copy", result.uri, repeated.uri)
        } finally {
            privateUri?.path?.let { path -> java.io.File(path).delete() }
            resolver.delete(sourceUri, null, null)
        }
    }
}
