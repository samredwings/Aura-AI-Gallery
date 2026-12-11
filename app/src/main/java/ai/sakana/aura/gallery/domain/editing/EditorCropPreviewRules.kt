package ai.sakana.aura.gallery.domain.editing

/** Crop frame coordinates relative to the preview canvas. */
data class CropPreviewFrame(val left: Float, val top: Float, val right: Float, val bottom: Float)

/** Maps the centred export crop onto the source image as it is fitted into a preview viewport. */
object EditorCropPreviewRules {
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
