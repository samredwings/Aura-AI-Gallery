package ai.sakana.aura.gallery.domain.editing

/** Operations supported by Aura's authenticated Colab video bridge. */
enum class VideoEditOperation(
    val wireValue: String,
    val title: String,
    val description: String,
    val requiresMask: Boolean = false,
) {
    TEXT_REMOVE("text_remove", "Remove text", "Paint over the letter shapes. Aura reconstructs those pixels in each frame; it does not blur them.", true),
    TEXT_REPLACE("text_replace", "Replace text", "Reconstruct the selected text area, then place replacement wording in the same region.", true),
    LIGHT_FIX("light_fix", "Lighting", "Balance shadows, highlights and local contrast with frame-consistent correction."),
    RESTORE("restore", "Restore", "Use AI super-resolution when available, or a conservative denoise/sharpen fallback."),
    ENHANCE("enhance", "Enhance", "AI detail recovery when available, plus local contrast, colour and sharpening."),
    UPSCALE("upscale", "2× upscale", "Increase frame resolution with the available super-resolution model."),
}

object VideoEditRequestRules {
    const val MAX_DURATION_MS = 10 * 60 * 1_000L
    const val MAX_REPLACEMENT_LENGTH = 160

    fun validate(
        durationMillis: Long,
        startMillis: Long,
        endMillis: Long,
        operation: VideoEditOperation,
        hasMask: Boolean,
        replacementText: String,
        anchorMillis: Long? = null,
    ): String? {
        if (durationMillis <= 0L || durationMillis > MAX_DURATION_MS) return "Choose a video up to 10 minutes long."
        if (startMillis < 0L || endMillis <= startMillis || endMillis > durationMillis) return "Choose a valid timeline range."
        if (operation.requiresMask && !hasMask) return "Paint over the text body in the preview before continuing."
        if (operation.requiresMask && anchorMillis != null && anchorMillis !in startMillis until endMillis) {
            return "Choose a tracking frame inside the selected edit range."
        }
        if (operation == VideoEditOperation.TEXT_REPLACE && replacementText.isBlank()) return "Enter the replacement text."
        if (replacementText.length > MAX_REPLACEMENT_LENGTH) return "Replacement text must be 160 characters or fewer."
        return null
    }
}
