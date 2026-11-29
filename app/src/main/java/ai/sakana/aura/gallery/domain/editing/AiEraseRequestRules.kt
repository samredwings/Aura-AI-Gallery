package ai.sakana.aura.gallery.domain.editing

/** Deterministic routing rules for choosing the safest local selection workflow. */
internal object AiEraseRequestRules {
    private val textRemovalTerms = Regex(
        pattern = "\\b(text|writing|watermarks?|captions?|subtitles?|letters|words|typography)\\b",
        option = RegexOption.IGNORE_CASE,
    )

    /**
     * Text and watermark requests can start with on-device OCR selection. The detected areas are
     * only highlighted for review; the user must still confirm the mask before inpainting/export.
     */
    fun shouldAutoDetectText(prompt: String): Boolean =
        prompt.isNotBlank() && textRemovalTerms.containsMatchIn(prompt)
}
