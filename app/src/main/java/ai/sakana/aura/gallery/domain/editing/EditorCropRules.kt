package ai.sakana.aura.gallery.domain.editing

import kotlin.math.roundToInt

/** Integer bounds for a centered crop rectangle in source bitmap coordinates. */
data class CropBounds(val left: Int, val top: Int, val width: Int, val height: Int)

data class NormalizedCropRect(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    fun clamped(minimumExtent: Float = 0.02f): NormalizedCropRect? {
        if (listOf(left, top, right, bottom).any { !it.isFinite() }) return null
        val safeLeft = left.coerceIn(0f, 1f)
        val safeTop = top.coerceIn(0f, 1f)
        val safeRight = right.coerceIn(0f, 1f)
        val safeBottom = bottom.coerceIn(0f, 1f)
        if (safeRight - safeLeft < minimumExtent || safeBottom - safeTop < minimumExtent) return null
        return NormalizedCropRect(safeLeft, safeTop, safeRight, safeBottom)
    }
}

/** Handle position for a freeform crop selection, ordered clockwise from top-left. */
enum class FreeformCropHandle {
    TOP_LEFT, TOP, TOP_RIGHT, RIGHT, BOTTOM_RIGHT, BOTTOM, BOTTOM_LEFT, LEFT,
}

/** Deterministic crop geometry kept separate from Android bitmap APIs so it can be unit tested. */
object EditorCropRules {
    fun moveFreeformCrop(
        selection: NormalizedCropRect,
        deltaX: Float,
        deltaY: Float,
        minimumExtent: Float = 0.02f,
    ): NormalizedCropRect? {
        val current = selection.clamped(minimumExtent) ?: return null
        if (!deltaX.isFinite() || !deltaY.isFinite()) return null
        val width = current.right - current.left
        val height = current.bottom - current.top
        val left = (current.left + deltaX).coerceIn(0f, 1f - width)
        val top = (current.top + deltaY).coerceIn(0f, 1f - height)
        return current.copy(left = left, top = top, right = left + width, bottom = top + height)
    }

    fun resizeFreeformCrop(
        selection: NormalizedCropRect,
        handle: FreeformCropHandle,
        normalizedX: Float,
        normalizedY: Float,
        minimumExtent: Float = 0.02f,
    ): NormalizedCropRect? {
        val current = selection.clamped(minimumExtent) ?: return null
        if (!normalizedX.isFinite() || !normalizedY.isFinite()) return null
        val x = normalizedX.coerceIn(0f, 1f)
        val y = normalizedY.coerceIn(0f, 1f)
        val next = when (handle) {
            FreeformCropHandle.TOP_LEFT -> current.copy(
                left = x.coerceAtMost(current.right - minimumExtent),
                top = y.coerceAtMost(current.bottom - minimumExtent),
            )
            FreeformCropHandle.TOP -> current.copy(top = y.coerceAtMost(current.bottom - minimumExtent))
            FreeformCropHandle.TOP_RIGHT -> current.copy(
                right = x.coerceAtLeast(current.left + minimumExtent),
                top = y.coerceAtMost(current.bottom - minimumExtent),
            )
            FreeformCropHandle.RIGHT -> current.copy(right = x.coerceAtLeast(current.left + minimumExtent))
            FreeformCropHandle.BOTTOM_RIGHT -> current.copy(
                right = x.coerceAtLeast(current.left + minimumExtent),
                bottom = y.coerceAtLeast(current.top + minimumExtent),
            )
            FreeformCropHandle.BOTTOM -> current.copy(bottom = y.coerceAtLeast(current.top + minimumExtent))
            FreeformCropHandle.BOTTOM_LEFT -> current.copy(
                left = x.coerceAtMost(current.right - minimumExtent),
                bottom = y.coerceAtLeast(current.top + minimumExtent),
            )
            FreeformCropHandle.LEFT -> current.copy(left = x.coerceAtMost(current.right - minimumExtent))
        }
        return next.clamped(minimumExtent)
    }

    fun freeformCrop(sourceWidth: Int, sourceHeight: Int, selection: NormalizedCropRect): CropBounds? {
        if (sourceWidth <= 0 || sourceHeight <= 0) return null
        val rect = selection.clamped() ?: return null
        val left = (rect.left * sourceWidth).roundToInt().coerceIn(0, sourceWidth - 1)
        val top = (rect.top * sourceHeight).roundToInt().coerceIn(0, sourceHeight - 1)
        val right = (rect.right * sourceWidth).roundToInt().coerceIn(left + 1, sourceWidth)
        val bottom = (rect.bottom * sourceHeight).roundToInt().coerceIn(top + 1, sourceHeight)
        return CropBounds(left, top, right - left, bottom - top)
    }

    fun centerCrop(sourceWidth: Int, sourceHeight: Int, targetAspectRatio: Float): CropBounds? {
        if (sourceWidth <= 0 || sourceHeight <= 0 || !targetAspectRatio.isFinite() || targetAspectRatio <= 0f) return null

        val sourceAspectRatio = sourceWidth.toFloat() / sourceHeight
        return if (sourceAspectRatio > targetAspectRatio) {
            val cropWidth = (sourceHeight * targetAspectRatio).toInt().coerceIn(1, sourceWidth)
            CropBounds(
                left = (sourceWidth - cropWidth) / 2,
                top = 0,
                width = cropWidth,
                height = sourceHeight,
            )
        } else {
            val cropHeight = (sourceWidth / targetAspectRatio).toInt().coerceIn(1, sourceHeight)
            CropBounds(
                left = 0,
                top = (sourceHeight - cropHeight) / 2,
                width = sourceWidth,
                height = cropHeight,
            )
        }
    }

    fun normalizeRotation(degrees: Int): Int = ((degrees % 360) + 360) % 360
}
