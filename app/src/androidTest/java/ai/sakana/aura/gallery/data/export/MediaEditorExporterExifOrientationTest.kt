package ai.sakana.aura.gallery.data.export

import android.content.ContentValues
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.ColorMatrix
import android.media.ExifInterface
import android.os.Build
import android.provider.MediaStore
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import ai.sakana.aura.gallery.domain.model.MediaItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import kotlin.math.abs

@RunWith(AndroidJUnit4::class)
class MediaEditorExporterExifOrientationTest {
    @Test
    fun appliesSourceExifOrientationBeforeUserRotationAndNormalizesOutputMetadata() {
        assumeTrue("This integration test requires MediaStore IS_PENDING support.", Build.VERSION.SDK_INT >= 29)

        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val resolver = context.contentResolver
        val sourceName = "Aura_Exif_Rotation_\${System.nanoTime()}.jpg"
        val folder = "Pictures/Aura EXIF Orientation"
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, sourceName)
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            put(MediaStore.Images.Media.RELATIVE_PATH, folder)
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val sourceUri = requireNotNull(resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values))
        var derivativeUri: android.net.Uri? = null
        val source = quadrantBitmap()

        try {
            val bytes = ByteArrayOutputStream().use { output ->
                check(source.compress(Bitmap.CompressFormat.JPEG, 100, output))
                output.toByteArray()
            }
            resolver.openOutputStream(sourceUri, "w")!!.use { it.write(bytes) }
            resolver.openFileDescriptor(sourceUri, "rw")!!.use { pfd ->
                ExifInterface(pfd.fileDescriptor).apply {
                    setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_ROTATE_90.toString())
                    saveAttributes()
                }
            }
            val sourceExif = resolver.openInputStream(sourceUri)!!.use(::ExifInterface)
            assertEquals(
                ExifInterface.ORIENTATION_ROTATE_90,
                sourceExif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_UNDEFINED),
            )
            resolver.update(
                sourceUri,
                ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) },
                null,
                null,
            )

            val item = MediaItem(
                id = -1L,
                contentUri = sourceUri.toString(),
                displayName = sourceName,
                mimeType = "image/jpeg",
                sizeBytes = bytes.size.toLong(),
                dateTakenEpochMillis = System.currentTimeMillis(),
                width = source.width,
                height = source.height,
                isFavorite = false,
                relativePath = folder,
            )

            val exported = MediaEditorExporter.saveToneEdit(
                context = context,
                item = item,
                matrixValues = ColorMatrix().array,
                options = ExportOptions(
                    relativePath = folder,
                    quality = 100,
                    rotationDegrees = 90,
                ),
                onProgress = {},
                onComplete = {},
            )
            derivativeUri = exported

            val exif = resolver.openInputStream(exported)!!.use(::ExifInterface)
            assertEquals(ExifInterface.ORIENTATION_NORMAL, exif.getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_UNDEFINED,
            ))

            val decoded = resolver.openInputStream(exported)!!.use(BitmapFactory::decodeStream)
            assertNotNull(decoded)
            decoded!!.let { bitmap ->
                // Source EXIF rotates pixels clockwise; the user's additional 90° rotation
                // composes to 180° from the raw pixel array, preserving the 120x80 geometry.
                assertEquals(120, bitmap.width)
                assertEquals(80, bitmap.height)
                assertNear(Color.YELLOW, bitmap.getPixel(15, 10))
                assertNear(Color.BLUE, bitmap.getPixel(105, 10))
                assertNear(Color.GREEN, bitmap.getPixel(15, 70))
                assertNear(Color.RED, bitmap.getPixel(105, 70))
                bitmap.recycle()
            }
        } finally {
            source.recycle()
            derivativeUri?.let { resolver.delete(it, null, null) }
            resolver.delete(sourceUri, null, null)
        }
    }

    private fun quadrantBitmap(): Bitmap = Bitmap.createBitmap(120, 80, Bitmap.Config.ARGB_8888).apply {
        val colors = intArrayOf(Color.RED, Color.GREEN, Color.BLUE, Color.YELLOW)
        for (y in 0 until height) {
            for (x in 0 until width) {
                val quadrant = (if (y >= height / 2) 2 else 0) + if (x >= width / 2) 1 else 0
                setPixel(x, y, colors[quadrant])
            }
        }
    }

    private fun assertNear(expected: Int, actual: Int) {
        val tolerance = 45
        assertTrue("Expected color $expected, got $actual", abs(Color.red(expected) - Color.red(actual)) <= tolerance)
        assertTrue("Expected color $expected, got $actual", abs(Color.green(expected) - Color.green(actual)) <= tolerance)
        assertTrue("Expected color $expected, got $actual", abs(Color.blue(expected) - Color.blue(actual)) <= tolerance)
    }
}
