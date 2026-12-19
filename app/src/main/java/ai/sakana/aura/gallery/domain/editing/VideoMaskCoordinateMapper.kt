package ai.sakana.aura.gallery.domain.editing

/** Maps strokes drawn on an Android-rotated preview back to the encoded source-frame coordinates. */
data class NormalizedVideoPoint(val x: Float, val y: Float)

object VideoMaskCoordinateMapper {
    const val MAX_SOURCE_EDGE = 2_560
    const val MAX_SOURCE_PIXELS = 4_194_304L

    fun isSupportedSourceSize(width: Int, height: Int): Boolean =
        width in 1..MAX_SOURCE_EDGE && height in 1..MAX_SOURCE_EDGE &&
            width.toLong() * height.toLong() <= MAX_SOURCE_PIXELS

    /** rotationDegrees is the clockwise rotation applied by MediaMetadataRetriever to the preview. */
    fun toEncodedFrame(point: NormalizedVideoPoint, rotationDegrees: Int): NormalizedVideoPoint {
        val x = point.x.coerceIn(0f, 1f)
        val y = point.y.coerceIn(0f, 1f)
        return when (((rotationDegrees % 360) + 360) % 360) {
            90 -> NormalizedVideoPoint(y, 1f - x)
            180 -> NormalizedVideoPoint(1f - x, 1f - y)
            270 -> NormalizedVideoPoint(1f - y, x)
            else -> NormalizedVideoPoint(x, y)
        }
    }
}
