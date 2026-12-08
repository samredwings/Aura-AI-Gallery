package ai.sakana.aura.gallery.domain.layout

/** Pure rules for gallery grid density. A pinch-out increases thumbnail size. */
object GridDensityRules {
    const val MIN_COLUMNS = 2
    const val MAX_COLUMNS = 6
    const val ZOOM_IN_THRESHOLD = 1.12f
    const val ZOOM_OUT_THRESHOLD = 0.88f

    fun clampColumns(columns: Int): Int = columns.coerceIn(MIN_COLUMNS, MAX_COLUMNS)

    /** Returns the next density; invalid or small gesture noise leaves density unchanged. */
    fun adjustForPinch(currentColumns: Int, zoomFactor: Float): Int {
        val current = clampColumns(currentColumns)
        if (!zoomFactor.isFinite() || zoomFactor <= 0f) return current
        return when {
            zoomFactor >= ZOOM_IN_THRESHOLD -> (current - 1).coerceAtLeast(MIN_COLUMNS)
            zoomFactor <= ZOOM_OUT_THRESHOLD -> (current + 1).coerceAtMost(MAX_COLUMNS)
            else -> current
        }
    }
}
