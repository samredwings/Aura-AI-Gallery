package ai.sakana.aura.gallery.presentation

import org.junit.Assert.assertEquals
import org.junit.Test

class MediaViewerZoomPolicyTest {
    @Test fun doubleTapCyclesBetweenFitAndTwoPointFiveTimes() {
        assertEquals(2.5f, MediaViewerZoomPolicy.nextDoubleTapScale(1f))
        assertEquals(1f, MediaViewerZoomPolicy.nextDoubleTapScale(2.5f))
        assertEquals(1f, MediaViewerZoomPolicy.nextDoubleTapScale(5f))
    }

    @Test fun scaleIsClampedToSupportedRange() {
        assertEquals(1f, MediaViewerZoomPolicy.clampScale(0.2f))
        assertEquals(3f, MediaViewerZoomPolicy.clampScale(3f))
        assertEquals(5f, MediaViewerZoomPolicy.clampScale(9f))
    }

    @Test fun panIsLimitedToTheScaledViewport() {
        val offset = MediaViewerZoomPolicy.clampOffset(
            x = 900f,
            y = -900f,
            scale = 2f,
            viewportWidth = 400f,
            viewportHeight = 800f,
        )
        assertEquals(200f, offset.x)
        assertEquals(-400f, offset.y)
    }

    @Test fun fittingScaleAlwaysResetsPan() {
        val offset = MediaViewerZoomPolicy.clampOffset(
            x = 100f,
            y = -200f,
            scale = 1f,
            viewportWidth = 400f,
            viewportHeight = 800f,
        )
        assertEquals(0f, offset.x)
        assertEquals(0f, offset.y)
    }
}
