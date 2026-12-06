package ai.sakana.aura.gallery.data.export

import android.graphics.Bitmap
import android.graphics.Color
import android.media.ExifInterface
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ExifOrientationTransformMediaTest {
    @Test
    fun applyAndRecycleSourceReleasesRawPixelsAfterCreatingOrientedCopy() {
        val source = Bitmap.createBitmap(3, 2, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.RED)
        }

        val transformed = ExifOrientationTransform.applyAndRecycleSource(
            source,
            ExifInterface.ORIENTATION_ROTATE_90,
        )

        try {
            assertEquals(true, source.isRecycled)
            assertEquals(2, transformed.width)
            assertEquals(3, transformed.height)
        } finally {
            if (!transformed.isRecycled) transformed.recycle()
        }
    }

    @Test
    fun applyAndRecycleSourcePreservesBitmapWhenOrientationIsNormal() {
        val source = Bitmap.createBitmap(3, 2, Bitmap.Config.ARGB_8888)

        val transformed = ExifOrientationTransform.applyAndRecycleSource(
            source,
            ExifInterface.ORIENTATION_NORMAL,
        )

        assertEquals(source, transformed)
        assertEquals(false, source.isRecycled)
        source.recycle()
    }

    @Test
    fun appliesAllEightExifOrientationsToAsymmetricPixelGrid() {
        val colors = intArrayOf(
            Color.RED, Color.GREEN, Color.BLUE,
            Color.YELLOW, Color.CYAN, Color.MAGENTA,
        )
        val source = Bitmap.createBitmap(3, 2, Bitmap.Config.ARGB_8888).apply {
            colors.forEachIndexed { index, color -> setPixel(index % 3, index / 3, color) }
        }
        val cases = listOf(
            Case(ExifInterface.ORIENTATION_NORMAL, 3, 2, listOf(
                Color.RED, Color.GREEN, Color.BLUE,
                Color.YELLOW, Color.CYAN, Color.MAGENTA,
            )),
            Case(ExifInterface.ORIENTATION_FLIP_HORIZONTAL, 3, 2, listOf(
                Color.BLUE, Color.GREEN, Color.RED,
                Color.MAGENTA, Color.CYAN, Color.YELLOW,
            )),
            Case(ExifInterface.ORIENTATION_ROTATE_180, 3, 2, listOf(
                Color.MAGENTA, Color.CYAN, Color.YELLOW,
                Color.BLUE, Color.GREEN, Color.RED,
            )),
            Case(ExifInterface.ORIENTATION_FLIP_VERTICAL, 3, 2, listOf(
                Color.YELLOW, Color.CYAN, Color.MAGENTA,
                Color.RED, Color.GREEN, Color.BLUE,
            )),
            Case(ExifInterface.ORIENTATION_TRANSPOSE, 2, 3, listOf(
                Color.RED, Color.YELLOW,
                Color.GREEN, Color.CYAN,
                Color.BLUE, Color.MAGENTA,
            )),
            Case(ExifInterface.ORIENTATION_ROTATE_90, 2, 3, listOf(
                Color.YELLOW, Color.RED,
                Color.CYAN, Color.GREEN,
                Color.MAGENTA, Color.BLUE,
            )),
            Case(ExifInterface.ORIENTATION_TRANSVERSE, 2, 3, listOf(
                Color.MAGENTA, Color.BLUE,
                Color.CYAN, Color.GREEN,
                Color.YELLOW, Color.RED,
            )),
            Case(ExifInterface.ORIENTATION_ROTATE_270, 2, 3, listOf(
                Color.BLUE, Color.MAGENTA,
                Color.GREEN, Color.CYAN,
                Color.RED, Color.YELLOW,
            )),
        )

        try {
            cases.forEach { case ->
                val transformed = ExifOrientationTransform.apply(source, case.orientation)
                try {
                    assertEquals("Width for EXIF orientation \${case.orientation}", case.width, transformed.width)
                    assertEquals("Height for EXIF orientation \${case.orientation}", case.height, transformed.height)
                    case.pixels.forEachIndexed { index, expected ->
                        assertEquals(
                            "Pixel $index for EXIF orientation \${case.orientation}",
                            expected,
                            transformed.getPixel(index % case.width, index / case.width),
                        )
                    }
                } finally {
                    if (transformed !== source) transformed.recycle()
                }
            }
        } finally {
            source.recycle()
        }
    }

    private data class Case(
        val orientation: Int,
        val width: Int,
        val height: Int,
        val pixels: List<Int>,
    )
}
