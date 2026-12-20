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
    SPEED_RAMP("speed_ramp", "Speed ramp", "Ease from slow motion to fast motion across the selected range while keeping source audio in sync."),
    AUDIO_REPLACE("audio_replace", "Replace audio", "Choose a soundtrack for the full video. The source picture is preserved without re-encoding."),
    PIP_OVERLAY("pip_overlay", "Picture in picture", "Place a second video in a corner over the selected timeline range."),
}

object VideoEditRequestRules {
    const val MAX_DURATION_MS = 10 * 60 * 1_000L
    const val MAX_REPLACEMENT_LENGTH = 160
    const val MIN_SPEED_FACTOR = 0.5f
    const val MAX_SPEED_FACTOR = 2f
    const val MIN_PIP_SIZE = 0.15f
    const val MAX_PIP_SIZE = 0.45f
    val PIP_POSITIONS = setOf("top_left", "top_right", "bottom_left", "bottom_right")

    fun validate(
        durationMillis: Long,
        startMillis: Long,
        endMillis: Long,
        operation: VideoEditOperation,
        hasMask: Boolean,
        replacementText: String,
        anchorMillis: Long? = null,
        speedStart: Float = 1f,
        speedEnd: Float = 1f,
        hasAudioTrack: Boolean = false,
        hasOverlayVideo: Boolean = false,
        overlayPosition: String = "bottom_right",
        overlaySizeFraction: Float = 0.3f,
    ): String? {
        if (durationMillis <= 0L || durationMillis > MAX_DURATION_MS) return "Choose a video up to 10 minutes long."
        if (startMillis < 0L || endMillis <= startMillis || endMillis > durationMillis) return "Choose a valid timeline range."
        if (operation.requiresMask && !hasMask) return "Paint over the text body in the preview before continuing."
        if (operation.requiresMask && anchorMillis != null && anchorMillis !in startMillis until endMillis) {
            return "Choose a tracking frame inside the selected edit range."
        }
        if (operation == VideoEditOperation.TEXT_REPLACE && replacementText.isBlank()) return "Enter the replacement text."
        if (replacementText.length > MAX_REPLACEMENT_LENGTH) return "Replacement text must be 160 characters or fewer."
        if (operation == VideoEditOperation.AUDIO_REPLACE && !hasAudioTrack) {
            return "Choose an audio track before replacing the soundtrack."
        }
        if (operation == VideoEditOperation.AUDIO_REPLACE && (startMillis != 0L || endMillis != durationMillis)) {
            return "Soundtrack replacement applies to the full video."
        }
        if (operation == VideoEditOperation.PIP_OVERLAY && !hasOverlayVideo) {
            return "Choose a second video for the picture-in-picture overlay."
        }
        if (operation == VideoEditOperation.PIP_OVERLAY && overlayPosition !in PIP_POSITIONS) {
            return "Choose one of the four picture-in-picture corners."
        }
        if (operation == VideoEditOperation.PIP_OVERLAY &&
            (!overlaySizeFraction.isFinite() || overlaySizeFraction !in MIN_PIP_SIZE..MAX_PIP_SIZE)
        ) return "Picture-in-picture size must stay between 15% and 45%."
        if (operation == VideoEditOperation.SPEED_RAMP &&
            (!speedStart.isFinite() || !speedEnd.isFinite() ||
                speedStart !in MIN_SPEED_FACTOR..MAX_SPEED_FACTOR ||
                speedEnd !in MIN_SPEED_FACTOR..MAX_SPEED_FACTOR)
        ) return "Speed ramp must stay between 0.5x and 2.0x."
        return null
    }
}
