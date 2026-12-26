package ai.sakana.aura.gallery.domain.agent

import org.junit.Assert.assertEquals
import org.junit.Test

class ClipSegMaskPixelPolicyTest {
    @Test
    fun convertsWhiteMaskPixelsToOpaqueSelectionAndBlackToTransparent() {
        assertEquals(
            listOf(0xFFFFFFFF.toInt(), 0x00000000, 0xFFFFFFFF.toInt()),
            ClipSegMaskPixelPolicy.toAlphaMaskPixels(
                intArrayOf(0xFFFFFFFF.toInt(), 0xFF000000.toInt(), 0xFFB0B0B0.toInt()),
            ).toList(),
        )
    }

    @Test
    fun matchesThePublicSpaceMaskThresholdAfterItsWebpEncoding() {
        assertEquals(0xFFFFFFFF.toInt(), ClipSegMaskPixelPolicy.toAlphaMaskPixels(intArrayOf(0xFF606060.toInt())).single())
        assertEquals(0x00000000, ClipSegMaskPixelPolicy.toAlphaMaskPixels(intArrayOf(0xFF5F5F5F.toInt())).single())
        assertEquals(0x00000000, ClipSegMaskPixelPolicy.toAlphaMaskPixels(intArrayOf(0xFF141414.toInt())).single())
    }
}
