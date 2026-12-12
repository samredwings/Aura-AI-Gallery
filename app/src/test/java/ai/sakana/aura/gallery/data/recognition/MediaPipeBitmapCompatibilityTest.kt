package ai.sakana.aura.gallery.data.recognition

import android.graphics.Bitmap
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class MediaPipeBitmapCompatibilityTest {
    @Test
    fun convertsRgb565FramesToArgb8888WithoutChangingPixels() {
        val source = Bitmap.createBitmap(2, 2, Bitmap.Config.RGB_565)
        source.setPixel(0, 0, 0xFFCC3300.toInt())

        val compatible = source.toMediaPipeCompatibleBitmap()

        assertNotSame(source, compatible)
        assertEquals(Bitmap.Config.ARGB_8888, compatible.config)
        assertEquals(source.getPixel(0, 0), compatible.getPixel(0, 0))
        compatible.recycle()
        source.recycle()
    }

    @Test
    fun reusesArgb8888FrameWithoutAllocatingAnotherBitmap() {
        val source = Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888)

        assertSame(source, source.toMediaPipeCompatibleBitmap())

        source.recycle()
    }
}
