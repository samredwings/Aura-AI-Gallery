package ai.sakana.aura.gallery.domain.generation

import com.google.gson.JsonParser
import java.security.MessageDigest

/** Normalized, non-executable metadata extracted from an allowlisted generator format. */
data class ParsedGenerationMetadata(
    val providerId: String,
    val modelId: String?,
    val seed: String?,
    val promptHash: String?,
    val metadataTrust: String = "UNVERIFIED",
) {
    /** Raw prompts are deliberately never retained. */
    val prompt: String? get() = null
}

/**
 * Parses only the documented scalar fields used by Automatic1111 and ComfyUI.
 * Workflow graphs are never executed or persisted. All embedded data remains UNVERIFIED.
 */
object GenerationMetadataParser {
    const val MAX_METADATA_CHARS = 1_048_576
    private const val MAX_GRAPH_NODES = 2_048
    private const val MAX_TEXT_LENGTH = 4_096
    private const val MAX_IDENTIFIER_LENGTH = 200

    fun parseAutomatic1111(parameters: String): ParsedGenerationMetadata? {
        if (parameters.isBlank() || parameters.length > MAX_METADATA_CHARS) return null
        val lines = parameters.lineSequence().take(4).toList()
        val firstLine = lines.firstOrNull().orEmpty()
        val hasSettingsOnFirstLine = firstLine.trimStart().startsWith("Steps:", ignoreCase = true)
        val prompt = if (hasSettingsOnFirstLine) "" else firstLine
            .substringBefore("Negative prompt:")
            .trim().take(MAX_TEXT_LENGTH)
        val fields = (if (hasSettingsOnFirstLine) lines else lines.drop(1))
            .joinToString(" ").split(',').mapNotNull { field ->
            val separator = field.indexOf(':')
            if (separator <= 0) null else field.substring(0, separator).trim().lowercase() to field.substring(separator + 1).trim()
        }.toMap()
        val seed = fields["seed"]?.take(128)
        val model = fields["model"]?.take(MAX_IDENTIFIER_LENGTH)
        if (prompt.isBlank() && seed == null && model == null) return null
        return ParsedGenerationMetadata(
            providerId = "automatic1111",
            modelId = model,
            seed = seed,
            promptHash = prompt.takeIf(String::isNotBlank)?.let(::sha256),
        )
    }

    fun parseComfyUiPrompt(promptJson: String): ParsedGenerationMetadata? {
        if (promptJson.isBlank() || promptJson.length > MAX_METADATA_CHARS) return null
        val root = runCatching { JsonParser.parseString(promptJson) }.getOrNull()?.takeIf { it.isJsonObject }?.asJsonObject
            ?: return null
        if (root.size() > MAX_GRAPH_NODES) return null

        var modelId: String? = null
        var seed: String? = null
        val promptTexts = ArrayList<String>()
        root.entrySet().forEach { (_, node) ->
            if (!node.isJsonObject) return@forEach
            val graphNode = node.asJsonObject
            val classType = graphNode.get("class_type")?.takeIf { it.isJsonPrimitive }?.asString.orEmpty()
            val inputs = graphNode.get("inputs")?.takeIf { it.isJsonObject }?.asJsonObject ?: return@forEach
            when (classType) {
                "CheckpointLoaderSimple", "CheckpointLoader", "UNETLoader" -> {
                    modelId = scalarString(inputs, "ckpt_name")
                        ?: scalarString(inputs, "unet_name")
                        ?: scalarString(inputs, "config_name")
                        ?: modelId
                }
                "KSampler", "KSamplerAdvanced" -> {
                    seed = scalarString(inputs, "seed") ?: scalarString(inputs, "noise_seed") ?: seed
                }
                "CLIPTextEncode", "CLIPTextEncodeSDXL", "TextEncodeQwenImageEdit", "FluxGuidance" -> {
                    scalarString(inputs, "text")?.takeIf(String::isNotBlank)?.let(promptTexts::add)
                }
            }
        }
        val promptText = promptTexts.joinToString("\n").take(MAX_TEXT_LENGTH)
        if (modelId == null && seed == null && promptText.isBlank()) return null
        return ParsedGenerationMetadata(
            providerId = "comfyui",
            modelId = modelId?.take(MAX_IDENTIFIER_LENGTH),
            seed = seed?.take(128),
            promptHash = promptText.takeIf(String::isNotBlank)?.let(::sha256),
        )
    }

    private fun scalarString(inputs: com.google.gson.JsonObject, key: String): String? {
        val value = inputs.get(key)?.takeIf { it.isJsonPrimitive }?.asJsonPrimitive ?: return null
        if (!value.isString && !value.isNumber) return null
        return runCatching { value.asString }.getOrNull()?.takeIf(String::isNotBlank)
    }

    private fun sha256(value: String): String = MessageDigest.getInstance("SHA-256")
        .digest(value.toByteArray(Charsets.UTF_8))
        .joinToString("") { byte -> "%02x".format(byte) }
}
