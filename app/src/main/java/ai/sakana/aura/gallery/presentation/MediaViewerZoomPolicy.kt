package ai.sakana.aura.gallery.presentation

/** Small, deterministic limits shared by the viewer gesture handler and its unit tests. */
internal object MediaViewerZoomPolicy {
    const val MIN_SCALE = 1f
    const val MAX_SCALE = 5f
    const val DOUBLE_TAP_SCALE = 2.5f

    data class PanOffset(val x: Float, val y: Float)

    fun clampScale(scale: Float): Float =
        scale.coerceIn(MIN_SCALE, MAX_SCALE)

    fun nextDoubleTapScale(current: Float): Float =
        if (current > MIN_SCALE) MIN_SCALE else DOUBLE_TAP_SCALE

    fun clampOffset(
        x: Float,
        y: Float,
        scale: Float,
        viewportWidth: Float,
        viewportHeight: Float,
    ): PanOffset {
        if (scale <= MIN_SCALE || viewportWidth <= 0f || viewportHeight <= 0f) {
            return PanOffset(0f, 0f)
        }
        val maxX = viewportWidth * (scale - 1f) / 2f
        val maxY = viewportHeight * (scale - 1f) / 2f
        return PanOffset(x.coerceIn(-maxX, maxX), y.coerceIn(-maxY, maxY))
    }
}
