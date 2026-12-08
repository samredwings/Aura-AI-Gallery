package ai.sakana.aura.gallery.domain.provider

/** Validation limits for the first-party Hugging Face Inference text-to-image adapter. */
object HuggingFaceImageRules {
    private val modelPattern = Regex("^[A-Za-z0-9][A-Za-z0-9_.-]{0,63}/[A-Za-z0-9][A-Za-z0-9_.-]{0,127}$")

    fun isValidModelId(value: String): Boolean = value.length <= 200 && modelPattern.matches(value)

    fun validate(
        modelId: String,
        prompt: String,
        negativePrompt: String,
        width: Int,
        height: Int,
        steps: Int,
        guidanceScale: Float,
    ): String? = when {
        !isValidModelId(modelId.trim()) -> "Enter a valid Hugging Face model ID in owner/model format."
        prompt.isBlank() || prompt.length > 2_000 -> "Prompt must contain 1–2,000 characters."
        negativePrompt.length > 1_000 -> "Negative prompt must be 1,000 characters or less."
        width !in 512..1536 || height !in 512..1536 || width % 64 != 0 || height % 64 != 0 ->
            "Image dimensions must be multiples of 64 between 512 and 1,536 pixels."
        width.toLong() * height > 1_572_864L -> "The requested image exceeds Aura's 1.5-megapixel output budget."
        steps !in 1..50 -> "Inference steps must be between 1 and 50."
        !guidanceScale.isFinite() || guidanceScale !in 0f..20f -> "Guidance scale must be between 0 and 20."
        else -> null
    }

    fun isValidToken(token: String): Boolean = token.startsWith("hf_") && token.length in 10..256 && token.none(Char::isWhitespace)

    fun isSupportedImageMimeType(value: String?): Boolean =
        value?.substringBefore(';')?.trim()?.lowercase() in setOf("image/png", "image/jpeg", "image/webp")
}
