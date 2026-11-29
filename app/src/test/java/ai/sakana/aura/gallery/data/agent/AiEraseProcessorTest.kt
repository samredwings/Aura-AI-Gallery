package ai.sakana.aura.gallery.data.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AiEraseProcessorTest {
    private fun argb(red: Int, green: Int, blue: Int): Int =
        (0xFF shl 24) or (red shl 16) or (green shl 8) or blue

    @Test
    fun eraseRejectsMaskDimensionsThatDoNotMatchTheOriginal() {
        val error = runCatching {
            AiEraseProcessor.validateMaskDimensions(
                originalWidth = 64,
                originalHeight = 64,
                maskWidth = 63,
                maskHeight = 64,
            )
        }.exceptionOrNull()

        assertTrue(error is IllegalArgumentException)
        assertTrue(error?.message.orEmpty().contains("match the source image"))
    }

    @Test
    fun eraseRejectsAnEmptyMaskBeforeModelInference() {
        val emptyMask = IntArray(64 * 64) { 0x00000000 }
        val error = runCatching { AiEraseProcessor.validateMaskPixels(emptyMask) }.exceptionOrNull()

        assertTrue(error is IllegalArgumentException)
        assertTrue(error?.message.orEmpty().contains("Paint over an object"))
    }

    @Test
    fun compositingPreservesTheOriginalDimensions() {
        val original = IntArray(64 * 64) { argb(180, 20, 30) }
        val generated = IntArray(64 * 64) { argb(10, 40, 220) }
        val mask = IntArray(64 * 64) { Color.TRANSPARENT }

        val result = AiEraseProcessor.compositeMaskedPixels(original, generated, mask)

        assertEquals(64 * 64, result.size)
    }

    @Test
    fun pixelsOutsideTheMaskRemainUnchanged() {
        val width = 64
        val height = 64
        val originalColor = Color.rgb(180, 20, 30)
        val generatedColor = Color.rgb(10, 40, 220)
        val original = IntArray(width * height) { originalColor }
        val generated = IntArray(width * height) { generatedColor }
        val mask = IntArray(width * height) { Color.TRANSPARENT }
        for (y in 20 until 36) {
            for (x in 20 until 36) {
                mask[y * width + x] = 0xFFFFFFFF.toInt()
            }
        }

        val result = AiEraseProcessor.compositeMaskedPixels(original, generated, mask)

        assertEquals(originalColor, result[0])
        assertEquals(originalColor, result[19 * width + 20])
        assertEquals(originalColor, result[36 * width + 20])
        assertEquals(generatedColor, result[28 * width + 28])
        assertTrue(result.indices.filter { mask[it] == Color.TRANSPARENT }.all { result[it] == original[it] })
    }

    @Test
    fun transparentMaskLeavesEveryPixelUntouched() {
        val original = IntArray(32) { Color.rgb(it, 50, 80) }
        val generated = IntArray(32) { Color.WHITE }
        val result = AiEraseProcessor.compositeMaskedPixels(
            original,
            generated,
            IntArray(32) { Color.TRANSPARENT },
        )

        assertFalse(result.indices.any { result[it] != original[it] })
    }
}
