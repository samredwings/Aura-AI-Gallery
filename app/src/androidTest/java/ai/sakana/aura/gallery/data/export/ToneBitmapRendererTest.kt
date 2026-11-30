package ai.sakana.aura.gallery.data.export

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.ColorMatrix
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ToneBitmapRendererTest {
    @Test
    fun identityRenderCreatesIndependentPixelCopyAndLeavesSourceUnchanged() {
        val source = Bitmap.createBitmap(2, 1, Bitmap.Config.ARGB_8888).apply {
            setPixel(0, 0, Color.RED)
            setPixel(1, 0, Color.rgb(20, 80, 200))
        }
        val originalPixels = IntArray(2).also { source.getPixels(it, 0, 2, 0, 0, 2, 1) }

        val edited = ToneBitmapRenderer.renderCopy(source, ColorMatrix().array)

        try {
            assertNotSame(source, edited)
            val editedPixels = IntArray(2).also { edited.getPixels(it, 0, 2, 0, 0, 2, 1) }
            val sourceAfterRender = IntArray(2).also { source.getPixels(it, 0, 2, 0, 0, 2, 1) }
            assertArrayEquals(originalPixels, editedPixels)
            assertArrayEquals(originalPixels, sourceAfterRender)
        } finally {
            edited.recycle()
            source.recycle()
        }
    }

    @Test
    fun saturationEditChangesOnlyTheDerivativeBitmap() {
        val source = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888).apply {
            setPixel(0, 0, Color.RED)
        }
        val originalPixel = source.getPixel(0, 0)
        val grayscale = ColorMatrix().apply { setSaturation(0f) }

        val edited = ToneBitmapRenderer.renderCopy(source, grayscale.array)

        try {
            val editedPixel = edited.getPixel(0, 0)
            assertNotEquals(originalPixel, editedPixel)
            assertEquals(Color.red(editedPixel), Color.green(editedPixel))
            assertEquals(Color.green(editedPixel), Color.blue(editedPixel))
            assertEquals(originalPixel, source.getPixel(0, 0))
        } finally {
            edited.recycle()
            source.recycle()
        }
    }

    @Test
    fun rejectsMalformedColorMatrixBeforeRendering() {
        val source = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
        try {
            val error = runCatching {
                ToneBitmapRenderer.renderCopy(source, floatArrayOf(1f, 0f, 0f))
            }.exceptionOrNull()
            assertTrue(error is IllegalArgumentException)
            assertTrue(error?.message.orEmpty().contains("20 values"))
        } finally {
            source.recycle()
        }
    }
}
