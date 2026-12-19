package ai.sakana.aura.gallery.data.agent

import com.google.gson.JsonObject
import com.google.gson.JsonParser

/** Provenance recorded at import time; unknown fields are deliberately not inferred from a filename. */
data class AgentCustomModelManifest(
    val sourceDisplayName: String,
    val installedFileName: String,
    val byteCount: Long,
    val sha256: String,
    val importedAtEpochMillis: Long,
    val runtimeVersion: String,
    val toolCallingCapability: ToolCallingCapability = ToolCallingCapability.UNVERIFIED,
) {
    enum class ToolCallingCapability { UNVERIFIED, VERIFIED_SUPPORTED, VERIFIED_UNSUPPORTED }
}

internal object AgentCustomModelManifestCodec {
    fun encode(manifest: AgentCustomModelManifest): String = JsonObject().apply {
        addProperty("schema_version", 1)
        addProperty("source_display_name", manifest.sourceDisplayName)
        addProperty("installed_file_name", manifest.installedFileName)
        addProperty("byte_count", manifest.byteCount)
        addProperty("sha256", manifest.sha256)
        addProperty("imported_at_epoch_ms", manifest.importedAtEpochMillis)
        addProperty("runtime_version", manifest.runtimeVersion)
        addProperty("tool_calling_capability", manifest.toolCallingCapability.name)
    }.toString()

    fun decode(raw: String?): AgentCustomModelManifest? = runCatching {
        val json = JsonParser.parseString(requireNotNull(raw)).asJsonObject
        require(json.get("schema_version").asInt == 1)
        AgentCustomModelManifest(
            sourceDisplayName = json.get("source_display_name").asString,
            installedFileName = json.get("installed_file_name").asString,
            byteCount = json.get("byte_count").asLong,
            sha256 = json.get("sha256").asString,
            importedAtEpochMillis = json.get("imported_at_epoch_ms").asLong,
            runtimeVersion = json.get("runtime_version").asString,
            toolCallingCapability = AgentCustomModelManifest.ToolCallingCapability.valueOf(
                json.get("tool_calling_capability")?.asString ?: "UNVERIFIED",
            ),
        ).takeIf { it.byteCount > 0L && it.sha256.matches(Regex("[a-fA-F0-9]{64}")) }
    }.getOrNull()
}

internal object AgentModelImportPolicy {
    /** Reuse an installed model only when both its stored identity and actual file hash agree. */
    fun isDuplicateImport(existingFile: java.io.File, storedSha256: String?, incomingSha256: String): Boolean =
        existingFile.isFile &&
            storedSha256?.matches(Regex("[a-fA-F0-9]{64}")) == true &&
            storedSha256.equals(incomingSha256, ignoreCase = true) &&
            AgentModelDownloadIntegrity.matchesSha256(existingFile, storedSha256)
}
