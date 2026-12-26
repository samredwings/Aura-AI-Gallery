package ai.sakana.aura.gallery.domain.agent

/** Converts CLIPSeg's grayscale preview into an alpha-only binary mask for the existing inpainter. */
object ClipSegMaskPixelPolicy {
    fun toAlphaMaskPixels(grayscalePixels: IntArray): IntArray = IntArray(grayscalePixels.size) { index ->
        val pixel = grayscalePixels[index]
        val red = (pixel ushr 16) and 0xFF
        val green = (pixel ushr 8) and 0xFF
        val blue = pixel and 0xFF
        val luminance = (red * 299 + green * 587 + blue * 114) / 1_000
        if (luminance >= MASK_THRESHOLD) 0xFFFFFFFF.toInt() else 0x00000000
    }

    private const val MASK_THRESHOLD = 96
}
