package ai.sakana.aura.gallery.presentation

import androidx.compose.ui.geometry.Offset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AiEraseBrushCoordinatesTest {
    @Test
    fun normalizedStrokePointsScaleToPreviewCanvasPixels() {
        assertEquals(
            listOf(Offset(100f, 25f), Offset(200f, 50f)),
            normalizedEraseStrokeToCanvas(
                points = listOf(Offset(0.5f, 0.25f), Offset(1f, 0.5f)),
                canvasWidth = 200f,
                canvasHeight = 100f,
            ),
        )
    }

    @Test
    fun singlePointBrushUsesTheSameCanvasCoordinateScaling() {
        assertEquals(
            listOf(Offset(30f, 70f)),
            normalizedEraseStrokeToCanvas(listOf(Offset(0.3f, 0.7f)), 100f, 100f),
        )
    }

    @Test
    fun rejectsAnInvalidPreviewCanvasSize() {
        assertTrue(runCatching { normalizedEraseStrokeToCanvas(emptyList(), 0f, 10f) }.isFailure)
        assertTrue(runCatching { normalizedEraseStrokeToCanvas(emptyList(), 10f, -1f) }.isFailure)
    }
}
