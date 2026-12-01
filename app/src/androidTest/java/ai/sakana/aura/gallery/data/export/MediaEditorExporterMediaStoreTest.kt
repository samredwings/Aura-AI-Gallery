package ai.sakana.aura.gallery.data.export

import android.content.ContentValues
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.ColorMatrix
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import ai.sakana.aura.gallery.domain.model.MediaItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import kotlin.math.abs

@RunWith(AndroidJUnit4::class)
class MediaEditorExporterMediaStoreTest {
    @Test
    fun exportsReadableVisibleDerivativeAndPreservesOriginalMediaStoreRecord() {
        assumeTrue("This integration test requires MediaStore IS_PENDING support.", Build.VERSION.SDK_INT >= 29)

        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val resolver = context.contentResolver
        val sourceName = "Aura_Export_Source_\${System.nanoTime()}.png"
        val derivativeNamePrefix = "Aura_Edit_"
        val sourceValues = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, sourceName)
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/Aura Export Integration")
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val sourceUri = requireNotNull(resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, sourceValues))
        var derivativeUri: Uri? = null
        val sourceBitmap = Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.RED)
        }

        try {
            val sourceBytes = ByteArrayOutputStream().use { output ->
                check(sourceBitmap.compress(Bitmap.CompressFormat.PNG, 100, output))
                output.toByteArray()
            }
            resolver.openOutputStream(sourceUri, "w")!!.use { it.write(sourceBytes) }
            resolver.update(
                sourceUri,
                ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) },
                null,
                null,
            )

            val sourceItem = MediaItem(
                id = -1L,
                contentUri = sourceUri.toString(),
                displayName = sourceName,
                mimeType = "image/png",
                sizeBytes = sourceBytes.size.toLong(),
                dateTakenEpochMillis = System.currentTimeMillis(),
                width = 4,
                height = 4,
                isFavorite = false,
                relativePath = "Pictures/Aura Export Integration",
            )
            val grayscale = ColorMatrix().apply { setSaturation(0f) }
            val completed = mutableListOf<Uri>()

            val exportedUri = MediaEditorExporter.saveToneEdit(
                context = context,
                item = sourceItem,
                matrixValues = grayscale.array,
                options = ExportOptions(
                    relativePath = "Pictures/Aura Export Integration",
                    includeEditHistory = true,
                    presetName = "MediaStore integration",
                ),
                onProgress = {},
                onComplete = completed::add,
            )
            derivativeUri = exportedUri

            assertNotEquals("An edit must never overwrite the source URI.", sourceUri, exportedUri)
            assertEquals(listOf(exportedUri), completed)

            val published = resolver.query(
                exportedUri,
                arrayOf(
                    MediaStore.Images.Media.IS_PENDING,
                    MediaStore.Images.Media.MIME_TYPE,
                    MediaStore.Images.Media.RELATIVE_PATH,
                    MediaStore.Images.Media.DISPLAY_NAME,
                ),
                null,
                null,
                null,
            )!!.use { cursor ->
                assertTrue("Derivative row must be present in MediaStore.", cursor.moveToFirst())
                val pending = cursor.getInt(cursor.getColumnIndexOrThrow(MediaStore.Images.Media.IS_PENDING))
                val mimeType = cursor.getString(cursor.getColumnIndexOrThrow(MediaStore.Images.Media.MIME_TYPE))
                val relativePath = cursor.getString(cursor.getColumnIndexOrThrow(MediaStore.Images.Media.RELATIVE_PATH))
                val displayName = cursor.getString(cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DISPLAY_NAME))
                assertEquals(0, pending)
                assertEquals("image/jpeg", mimeType)
                assertEquals("Pictures/Aura Export Integration/", relativePath)
                assertTrue(displayName.startsWith(derivativeNamePrefix))
                true
            }
            assertTrue(published)

            val derivative = resolver.openInputStream(exportedUri)!!.use(BitmapFactory::decodeStream)
            assertNotNull("Published derivative must be readable by the system media provider.", derivative)
            derivative!!.let { bitmap ->
                val pixel = bitmap.getPixel(2, 2)
                assertTrue(abs(Color.red(pixel) - Color.green(pixel)) <= 8)
                assertTrue(abs(Color.green(pixel) - Color.blue(pixel)) <= 8)
                bitmap.recycle()
            }

            val original = resolver.openInputStream(sourceUri)!!.use(BitmapFactory::decodeStream)
            assertNotNull(original)
            original!!.let { bitmap ->
                assertEquals(Color.RED, bitmap.getPixel(2, 2))
                bitmap.recycle()
            }
        } finally {
            sourceBitmap.recycle()
            derivativeUri?.let { resolver.delete(it, null, null) }
            resolver.delete(sourceUri, null, null)
        }
    }
}
