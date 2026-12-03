package ai.sakana.aura.gallery.domain.editing

/** A deliberately explicit execution choice; cloud use never silently falls back to local. */
enum class AiEraseEngine {
    ON_DEVICE,
    COLAB_GPU,
}

object AiEraseEngineRules {
    fun canRun(
        engine: AiEraseEngine,
        localModelReady: Boolean,
        colabConfigured: Boolean,
    ): Boolean = when (engine) {
        AiEraseEngine.ON_DEVICE -> localModelReady
        AiEraseEngine.COLAB_GPU -> colabConfigured
    }
}

/** The returned image must preserve the geometry used to construct the user's reviewed mask. */
object ColabInpaintOutputRules {
    fun requireMatchingDimensions(
        sourceWidth: Int,
        sourceHeight: Int,
        outputWidth: Int,
        outputHeight: Int,
    ) {
        require(sourceWidth > 0 && sourceHeight > 0 && outputWidth > 0 && outputHeight > 0) {
            "The source or Colab result has invalid image dimensions."
        }
        require(sourceWidth == outputWidth && sourceHeight == outputHeight) {
            "Colab returned a different image size. The reviewed mask cannot be safely aligned to this result."
        }
    }
}
