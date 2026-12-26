package ai.sakana.aura.gallery.presentation

import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.ui.geometry.Offset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AiEraseMaskCompositionTest {
    @Test
    fun mergesTheReviewedSegmentationMaskIntoTheExistingInpaintingMask() {
        val source = Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888)
        val regionMask = Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888).apply {
            setPixel(0, 0, Color.WHITE)
        }

        val mask = createMask(source, emptyList(), emptyList(), regionMask)

        assertEquals(255, Color.alpha(mask.getPixel(0, 0)))
        assertEquals(0, Color.alpha(mask.getPixel(3, 3)))
        mask.recycle()
        regionMask.recycle()
        source.recycle()
    }

    @Test
    fun manualBrushRefinementsAreUnionedWithTheGeneratedRegion() {
        val source = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888)
        val regionMask = Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888).apply {
            setPixel(0, 0, Color.WHITE)
        }
        val strokes = listOf(listOf(Offset(0.85f, 0.85f)))

        val mask = createMask(source, strokes, emptyList(), regionMask)

        assertTrue(Color.alpha(mask.getPixel(2, 2)) > 0)
        assertTrue(Color.alpha(mask.getPixel(27, 27)) > 0)
        mask.recycle()
        regionMask.recycle()
        source.recycle()
    }
}
