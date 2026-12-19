package ai.sakana.aura.gallery.domain.editing

/** Crop frame coordinates relative to the preview canvas. */
data class CropPreviewFrame(val left: Float, val top: Float, val right: Float, val bottom: Float)
data class CropPreviewSourceSize(val width: Int, val height: Int)

/** Maps the centred export crop onto the source image as it is fitted into a preview viewport. */
object EditorCropPreviewRules {
    /** Returns dimensions after the editor's explicit clockwise rotation. */
    fun rotatedSourceSize(sourceWidth: Int, sourceHeight: Int, rotationDegrees: Int): CropPreviewSourceSize? {
        if (sourceWidth <= 0 || sourceHeight <= 0) return null
        return if (EditorCropRules.normalizeRotation(rotationDegrees) in setOf(90, 270)) {
            CropPreviewSourceSize(sourceHeight, sourceWidth)
        } else {
            CropPreviewSourceSize(sourceWidth, sourceHeight)
        }
    }

    fun imageFrame(
        containerWidth: Float,
        containerHeight: Float,
        sourceWidth: Int,
        sourceHeight: Int,
    ): CropPreviewFrame? {
        if (containerWidth <= 0f || containerHeight <= 0f || sourceWidth <= 0 || sourceHeight <= 0) return null
        val sourceRatio = sourceWidth.toFloat() / sourceHeight
        val containerRatio = containerWidth / containerHeight
        val imageWidth: Float
        val imageHeight: Float
        if (sourceRatio > containerRatio) {
            imageWidth = containerWidth
            imageHeight = containerWidth / sourceRatio
        } else {
            imageHeight = containerHeight
            imageWidth = containerHeight * sourceRatio
        }
        val left = (containerWidth - imageWidth) / 2f
        val top = (containerHeight - imageHeight) / 2f
        return CropPreviewFrame(left, top, left + imageWidth, top + imageHeight)
    }

    fun frame(
        containerWidth: Float,
        containerHeight: Float,
        sourceWidth: Int,
        sourceHeight: Int,
        targetAspectRatio: Float,
    ): CropPreviewFrame? {
        if (containerWidth <= 0f || containerHeight <= 0f || sourceWidth <= 0 || sourceHeight <= 0 ||
            !targetAspectRatio.isFinite() || targetAspectRatio <= 0f
        ) return null

        val sourceRatio = sourceWidth.toFloat() / sourceHeight
        val containerRatio = containerWidth / containerHeight
        val imageWidth: Float
        val imageHeight: Float
        val imageLeft: Float
        val imageTop: Float
        if (sourceRatio > containerRatio) {
            imageWidth = containerWidth
            imageHeight = containerWidth / sourceRatio
            imageLeft = 0f
            imageTop = (containerHeight - imageHeight) / 2f
        } else {
            imageHeight = containerHeight
            imageWidth = containerHeight * sourceRatio
            imageLeft = (containerWidth - imageWidth) / 2f
            imageTop = 0f
        }

        val cropWidth: Float
        val cropHeight: Float
        if (sourceRatio > targetAspectRatio) {
            cropHeight = imageHeight
            cropWidth = imageHeight * targetAspectRatio
        } else {
            cropWidth = imageWidth
            cropHeight = imageWidth / targetAspectRatio
        }
        val left = imageLeft + (imageWidth - cropWidth) / 2f
        val top = imageTop + (imageHeight - cropHeight) / 2f
        return CropPreviewFrame(left, top, left + cropWidth, top + cropHeight)
    }
}
