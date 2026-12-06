package ai.sakana.aura.gallery.data.export

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ExifOrientationTransformTest {
    @Test
    fun normalAndUnknownOrientationsDoNotTransformPixels() {
        assertNull(ExifOrientationTransform.matrixValues(1, 120, 80))
        assertNull(ExifOrientationTransform.matrixValues(0, 120, 80))
        assertNull(ExifOrientationTransform.matrixValues(99, 120, 80))
    }

    @Test
    fun horizontalAndVerticalMirrorsUseTheCorrectImageBounds() {
        assertArrayEquals(
            floatArrayOf(-1f, 0f, 120f, 0f, 1f, 0f, 0f, 0f, 1f),
            ExifOrientationTransform.matrixValues(2, 120, 80),
            0f,
        )
        assertArrayEquals(
            floatArrayOf(1f, 0f, 0f, 0f, -1f, 80f, 0f, 0f, 1f),
            ExifOrientationTransform.matrixValues(4, 120, 80),
            0f,
        )
    }

    @Test
    fun halfTurnUsesBothImageBounds() {
        assertArrayEquals(
            floatArrayOf(-1f, 0f, 120f, 0f, -1f, 80f, 0f, 0f, 1f),
            ExifOrientationTransform.matrixValues(3, 120, 80),
            0f,
        )
    }

    @Test
    fun transposeAndTransverseSwapAxesWithTheCorrectReflection() {
        assertArrayEquals(
            floatArrayOf(0f, 1f, 0f, 1f, 0f, 0f, 0f, 0f, 1f),
            ExifOrientationTransform.matrixValues(5, 120, 80),
            0f,
        )
        assertArrayEquals(
            floatArrayOf(0f, -1f, 80f, -1f, 0f, 120f, 0f, 0f, 1f),
            ExifOrientationTransform.matrixValues(7, 120, 80),
            0f,
        )
    }

    @Test
    fun clockwiseAndCounterClockwiseRotationsSwapAxes() {
        assertArrayEquals(
            floatArrayOf(0f, -1f, 80f, 1f, 0f, 0f, 0f, 0f, 1f),
            ExifOrientationTransform.matrixValues(6, 120, 80),
            0f,
        )
        assertArrayEquals(
            floatArrayOf(0f, 1f, 0f, -1f, 0f, 120f, 0f, 0f, 1f),
            ExifOrientationTransform.matrixValues(8, 120, 80),
            0f,
        )
    }
}
