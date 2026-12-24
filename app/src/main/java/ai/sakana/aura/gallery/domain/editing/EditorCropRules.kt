package ai.sakana.aura.gallery.domain.editing

import kotlin.math.abs
import kotlin.math.roundToInt

private const val MINIMUM_CROP_FLOAT_TOLERANCE = 0.000001f

/** Integer bounds for a centered crop rectangle in source bitmap coordinates. */
data class CropBounds(val left: Int, val top: Int, val width: Int, val height: Int)

data class NormalizedCropRect(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    fun clamped(minimumExtent: Float = 0.02f): NormalizedCropRect? {
        if (listOf(left, top, right, bottom).any { !it.isFinite() }) return null
        val safeLeft = left.coerceIn(0f, 1f)
        val safeTop = top.coerceIn(0f, 1f)
        val safeRight = right.coerceIn(0f, 1f)
        val safeBottom = bottom.coerceIn(0f, 1f)
        if (
            safeRight - safeLeft + MINIMUM_CROP_FLOAT_TOLERANCE < minimumExtent ||
            safeBottom - safeTop + MINIMUM_CROP_FLOAT_TOLERANCE < minimumExtent
        ) return null
        return NormalizedCropRect(safeLeft, safeTop, safeRight, safeBottom)
    }
}

/** Handle position for a freeform crop selection, ordered clockwise from top-left. */
enum class FreeformCropHandle {
    TOP_LEFT, TOP, TOP_RIGHT, RIGHT, BOTTOM_RIGHT, BOTTOM, BOTTOM_LEFT, LEFT,
}

/** Deterministic crop geometry kept separate from Android bitmap APIs so it can be unit tested. */
object EditorCropRules {
    fun centerCropNormalized(
        sourceWidth: Int,
        sourceHeight: Int,
        targetAspectRatio: Float,
    ): NormalizedCropRect? {
        if (
            sourceWidth <= 0 || sourceHeight <= 0 ||
            !targetAspectRatio.isFinite() || targetAspectRatio <= 0f
        ) return null
        val sourceAspectRatio = sourceWidth.toFloat() / sourceHeight
        return if (sourceAspectRatio > targetAspectRatio) {
            val normalizedWidth = (targetAspectRatio / sourceAspectRatio).coerceIn(0f, 1f)
            val left = (1f - normalizedWidth) / 2f
            NormalizedCropRect(left, 0f, left + normalizedWidth, 1f)
        } else {
            val normalizedHeight = (sourceAspectRatio / targetAspectRatio).coerceIn(0f, 1f)
            val top = (1f - normalizedHeight) / 2f
            NormalizedCropRect(0f, top, 1f, top + normalizedHeight)
        }
    }

    /**
     * Resizes a crop while preserving its source-pixel aspect ratio. The opposite edge/corner
     * stays anchored, and the resulting rectangle is clamped to the source image.
     */
    fun resizeFreeformCropWithAspect(
        selection: NormalizedCropRect,
        handle: FreeformCropHandle,
        normalizedX: Float,
        normalizedY: Float,
        sourceWidth: Int,
        sourceHeight: Int,
        targetAspectRatio: Float,
        minimumExtent: Float = 0.02f,
    ): NormalizedCropRect? {
        if (
            sourceWidth <= 0 || sourceHeight <= 0 ||
            !targetAspectRatio.isFinite() || targetAspectRatio <= 0f ||
            !normalizedX.isFinite() || !normalizedY.isFinite()
        ) return null
        val current = selection.clamped(minimumExtent) ?: return null
        val left = current.left * sourceWidth
        val top = current.top * sourceHeight
        val right = current.right * sourceWidth
        val bottom = current.bottom * sourceHeight
        val x = normalizedX.coerceIn(0f, 1f) * sourceWidth
        val y = normalizedY.coerceIn(0f, 1f) * sourceHeight
        // A small pixel cushion avoids floating-point rounding below the normalized minimum
        // when the rectangle is converted back from source pixels.
        val minWidth = maxOf(minimumExtent * sourceWidth, minimumExtent * sourceHeight * targetAspectRatio) + 2f
        val minHeight = minWidth / targetAspectRatio

        fun result(newLeft: Float, newTop: Float, newRight: Float, newBottom: Float): NormalizedCropRect? {
            val normalized = NormalizedCropRect(
                newLeft / sourceWidth,
                newTop / sourceHeight,
                newRight / sourceWidth,
                newBottom / sourceHeight,
            )
            return normalized.clamped(minimumExtent)
        }

        val isLeft = handle in setOf(
            FreeformCropHandle.TOP_LEFT,
            FreeformCropHandle.LEFT,
            FreeformCropHandle.BOTTOM_LEFT,
        )
        val isRight = handle in setOf(
            FreeformCropHandle.TOP_RIGHT,
            FreeformCropHandle.RIGHT,
            FreeformCropHandle.BOTTOM_RIGHT,
        )
        val isTop = handle in setOf(
            FreeformCropHandle.TOP_LEFT,
            FreeformCropHandle.TOP,
            FreeformCropHandle.TOP_RIGHT,
        )
        val isBottom = handle in setOf(
            FreeformCropHandle.BOTTOM_LEFT,
            FreeformCropHandle.BOTTOM,
            FreeformCropHandle.BOTTOM_RIGHT,
        )

        return when (handle) {
            FreeformCropHandle.TOP_LEFT,
            FreeformCropHandle.TOP_RIGHT,
            FreeformCropHandle.BOTTOM_RIGHT,
            FreeformCropHandle.BOTTOM_LEFT -> {
                val anchorX = if (isLeft) right else left
                val anchorY = if (isTop) bottom else top
                val availableWidth = if (isLeft) anchorX else sourceWidth - anchorX
                val availableHeight = if (isTop) anchorY else sourceHeight - anchorY
                val maxWidth = minOf(availableWidth, availableHeight * targetAspectRatio)
                if (maxWidth < minWidth) return null
                val requestedWidth = maxOf(abs(x - anchorX), abs(y - anchorY) * targetAspectRatio)
                val width = requestedWidth.coerceIn(minWidth, maxWidth)
                val height = width / targetAspectRatio
                val newLeft = if (isLeft) anchorX - width else anchorX
                val newTop = if (isTop) anchorY - height else anchorY
                result(newLeft, newTop, newLeft + width, newTop + height)
            }
            FreeformCropHandle.LEFT, FreeformCropHandle.RIGHT -> {
                val anchorX = if (isLeft) right else left
                val centerY = (top + bottom) / 2f
                val availableWidth = if (isLeft) anchorX else sourceWidth - anchorX
                val availableHeight = 2f * minOf(centerY, sourceHeight - centerY)
                val maxWidth = minOf(availableWidth, availableHeight * targetAspectRatio)
                if (maxWidth < minWidth) return null
                val width = abs(x - anchorX).coerceIn(minWidth, maxWidth)
                val height = width / targetAspectRatio
                val newLeft = if (isLeft) anchorX - width else anchorX
                result(newLeft, centerY - height / 2f, newLeft + width, centerY + height / 2f)
            }
            FreeformCropHandle.TOP, FreeformCropHandle.BOTTOM -> {
                val anchorY = if (isTop) bottom else top
                val centerX = (left + right) / 2f
                val availableHeight = if (isTop) anchorY else sourceHeight - anchorY
                val availableWidth = 2f * minOf(centerX, sourceWidth - centerX)
                val maxHeight = minOf(availableHeight, availableWidth / targetAspectRatio)
                if (maxHeight < minHeight) return null
                val height = abs(y - anchorY).coerceIn(minHeight, maxHeight)
                val width = height * targetAspectRatio
                val newTop = if (isTop) anchorY - height else anchorY
                result(centerX - width / 2f, newTop, centerX + width / 2f, newTop + height)
            }
        }
    }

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
        // Float cushion prevents the final clamp rejecting an exact minimum-size edge.
        val resizeMinimumExtent = minimumExtent + 0.00001f
        val next = when (handle) {
            FreeformCropHandle.TOP_LEFT -> current.copy(
                left = x.coerceAtMost(current.right - resizeMinimumExtent),
                top = y.coerceAtMost(current.bottom - resizeMinimumExtent),
            )
            FreeformCropHandle.TOP -> current.copy(top = y.coerceAtMost(current.bottom - resizeMinimumExtent))
            FreeformCropHandle.TOP_RIGHT -> current.copy(
                right = x.coerceAtLeast(current.left + resizeMinimumExtent),
                top = y.coerceAtMost(current.bottom - resizeMinimumExtent),
            )
            FreeformCropHandle.RIGHT -> current.copy(right = x.coerceAtLeast(current.left + resizeMinimumExtent))
            FreeformCropHandle.BOTTOM_RIGHT -> current.copy(
                right = x.coerceAtLeast(current.left + resizeMinimumExtent),
                bottom = y.coerceAtLeast(current.top + resizeMinimumExtent),
            )
            FreeformCropHandle.BOTTOM -> current.copy(bottom = y.coerceAtLeast(current.top + resizeMinimumExtent))
            FreeformCropHandle.BOTTOM_LEFT -> current.copy(
                left = x.coerceAtMost(current.right - resizeMinimumExtent),
                bottom = y.coerceAtLeast(current.top + resizeMinimumExtent),
            )
            FreeformCropHandle.LEFT -> current.copy(left = x.coerceAtMost(current.right - resizeMinimumExtent))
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
