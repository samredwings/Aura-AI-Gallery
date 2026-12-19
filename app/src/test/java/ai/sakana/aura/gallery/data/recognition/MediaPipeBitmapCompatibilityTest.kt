package ai.sakana.aura.gallery.data.recognition

import android.graphics.Bitmap
import com.google.mediapipe.framework.image.BitmapImageBuilder
import java.util.concurrent.CancellationException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertTrue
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
    fun closingMediaPipeImageRecyclesOnlyItsCopyAndLeavesSourceReadableForMlKit() {
        val source = Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888)
        source.setPixel(0, 0, 0xFF3366CC.toInt())

        val mediaPipeBitmap = source.toMediaPipeCompatibleBitmap()
        val mediaPipeImage = BitmapImageBuilder(mediaPipeBitmap).build()
        mediaPipeImage.close()

        assertTrue("MPImage.close() should release its owned bitmap", mediaPipeBitmap.isRecycled)
        assertFalse("The source bitmap must remain alive for the following ML Kit task", source.isRecycled)
        assertEquals(0xFF3366CC.toInt(), source.getPixel(0, 0))
        source.recycle()
    }

    @Test
    fun releasesTheTemporaryMediaPipeCopyAfterTheConsumerReturns() {
        val source = Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888)
        var mediaPipeBitmap: Bitmap? = null

        source.withMediaPipeCompatibleBitmap { compatible ->
            mediaPipeBitmap = compatible
            assertNotSame(source, compatible)
            assertFalse(compatible.isRecycled)
        }

        assertTrue(mediaPipeBitmap!!.isRecycled)
        assertFalse(source.isRecycled)
        source.recycle()
    }

    @Test
    fun releasesTheTemporaryMediaPipeCopyWhenAnalysisIsCancelled() {
        val source = Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888)
        var mediaPipeBitmap: Bitmap? = null

        val failure = runCatching {
            source.withMediaPipeCompatibleBitmap { compatible ->
                mediaPipeBitmap = compatible
                throw CancellationException("Analysis cancelled")
            }
        }.exceptionOrNull()

        assertTrue(failure is CancellationException)
        assertTrue(mediaPipeBitmap!!.isRecycled)
        assertFalse(source.isRecycled)
        source.recycle()
    }
}
