package ai.sakana.aura.gallery.domain.agent

/** Input limits for the optional remote CLIPSeg region-proposal step. */
object ClipSegRequestPolicy {
    const val MAX_REGION_PROMPT_LENGTH = 120

    fun normalizeRegionPrompt(value: String): String? {
        val normalized = value.trim()
        if (normalized.isBlank() || normalized.length > MAX_REGION_PROMPT_LENGTH) return null
        if (normalized.any { it.code < 0x20 || it.code == 0x7f }) return null
        return normalized
    }
}
