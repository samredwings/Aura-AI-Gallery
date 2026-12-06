package ai.sakana.aura.gallery.data.deduplication

import android.content.ContentValues
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Matrix
import android.net.Uri
import android.provider.MediaStore
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import android.media.ExifInterface
import ai.sakana.aura.gallery.data.local.MediaItemEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream

@RunWith(AndroidJUnit4::class)
class PerceptualHashExifOrientationTest {
    @Test
    fun exifRotatedPhotoAndPhysicallyRotatedCopyProduceTheSamePerceptualHash() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val resolver = context.contentResolver
        val folder = "Pictures/Aura dHash EXIF"
        val source = quadrantBitmap()
        val physicallyRotated = Bitmap.createBitmap(
            source,
            0,
            0,
            source.width,
            source.height,
            Matrix().apply { postRotate(90f) },
            true,
        )
        val taggedUri = insertImage(folder, "Aura_dHash_Tagged_\${System.nanoTime()}.jpg", source)
        val rotatedUri = insertImage(folder, "Aura_dHash_Rotated_\${System.nanoTime()}.jpg", physicallyRotated)

        try {
            resolver.openFileDescriptor(taggedUri, "rw")!!.use { pfd ->
                ExifInterface(pfd.fileDescriptor).apply {
                    setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_ROTATE_90.toString())
                    saveAttributes()
                }
            }

            val thumbnailSource = AndroidGrayThumbnailSource(context)
            val taggedGrid = thumbnailSource.load(entity(taggedUri, "Aura tagged source"))
            val rotatedGrid = thumbnailSource.load(entity(rotatedUri, "Aura physically rotated copy"))

            assertNotNull(taggedGrid)
            assertNotNull(rotatedGrid)
            assertEquals(
                "EXIF-rotated and pixel-rotated copies should be compared in the same visual orientation.",
                DHash.compute(requireNotNull(rotatedGrid)),
                DHash.compute(requireNotNull(taggedGrid)),
            )
        } finally {
            source.recycle()
            physicallyRotated.recycle()
            resolver.delete(taggedUri, null, null)
            resolver.delete(rotatedUri, null, null)
        }
    }

    private fun insertImage(folder: String, name: String, bitmap: Bitmap): Uri {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, name)
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            put(MediaStore.Images.Media.RELATIVE_PATH, folder)
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val uri = requireNotNull(resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values))
        val bytes = ByteArrayOutputStream().use { output ->
            check(bitmap.compress(Bitmap.CompressFormat.JPEG, 100, output))
            output.toByteArray()
        }
        resolver.openOutputStream(uri, "w")!!.use { it.write(bytes) }
        check(resolver.update(uri, ContentValues().apply {
            put(MediaStore.Images.Media.IS_PENDING, 0)
        }, null, null) > 0)
        return uri
    }

    private fun entity(uri: Uri, name: String) = MediaItemEntity(
        volumeName = MediaStore.VOLUME_EXTERNAL_PRIMARY,
        mediaStoreId = null,
        contentUri = uri.toString(),
        displayName = name,
        mimeType = "image/jpeg",
        sizeBytes = 0L,
        dateTakenEpochMillis = 1L,
        width = 600,
        height = 400,
        sourceType = "MEDIA_STORE",
        relativePath = "Pictures/Aura dHash EXIF",
    )

    private fun quadrantBitmap(): Bitmap = Bitmap.createBitmap(600, 400, Bitmap.Config.ARGB_8888).apply {
        val colors = intArrayOf(Color.RED, Color.GREEN, Color.BLUE, Color.YELLOW)
        for (y in 0 until height) {
            for (x in 0 until width) {
                val quadrant = (if (y >= height / 2) 2 else 0) + if (x >= width / 2) 1 else 0
                setPixel(x, y, colors[quadrant])
            }
        }
    }
}
