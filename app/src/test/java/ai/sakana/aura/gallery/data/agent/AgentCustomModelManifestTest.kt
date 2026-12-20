package ai.sakana.aura.gallery.data.agent

import java.io.File
import java.security.MessageDigest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentCustomModelManifestTest {
    @Test
    fun manifestRoundTripsSourceIdentityRuntimeAndUnverifiedCapabilities() {
        val manifest = AgentCustomModelManifest(
            sourceDisplayName = "BI-1s-int4.litertlm",
            installedFileName = "custom-model.litertlm",
            byteCount = 1_103_462_400L,
            sha256 = "a".repeat(64),
            importedAtEpochMillis = 1_797_000_000_000L,
            runtimeVersion = AgentModelCatalog.LITERT_LM_RUNTIME_VERSION,
        )

        val decoded = AgentCustomModelManifestCodec.decode(AgentCustomModelManifestCodec.encode(manifest))

        assertEquals(manifest, decoded)
        assertEquals(AgentCustomModelManifest.ToolCallingCapability.UNVERIFIED, decoded?.toolCallingCapability)
    }

    @Test
    fun manifestRejectsUnknownSchemaAndInvalidHashes() {
        assertNull(AgentCustomModelManifestCodec.decode("{}"))
        val invalidHash = AgentCustomModelManifestCodec.encode(
            AgentCustomModelManifest("model.litertlm", "custom-model.litertlm", 100L, "bad", 1L, AgentModelCatalog.LITERT_LM_RUNTIME_VERSION),
        )
        assertNull(AgentCustomModelManifestCodec.decode(invalidHash))
        assertNull(AgentCustomModelManifestCodec.decode(null))
    }

    @Test
    fun duplicateImportIsSkippedOnlyWhenStoredIdentityAndInstalledFileHashBothMatch() {
        val existing = File.createTempFile("aura-model", ".litertlm")
        try {
            existing.writeBytes("same model bytes".toByteArray())
            val hash = sha256(existing)

            assertTrue(AgentModelImportPolicy.isDuplicateImport(existing, hash, hash.uppercase()))
            assertFalse(AgentModelImportPolicy.isDuplicateImport(existing, "b".repeat(64), hash))
            assertFalse(AgentModelImportPolicy.isDuplicateImport(existing, null, hash))
            existing.writeText("different bytes")
            assertFalse(AgentModelImportPolicy.isDuplicateImport(existing, hash, hash))
        } finally {
            existing.delete()
        }
    }

    private fun sha256(file: File): String = MessageDigest.getInstance("SHA-256")
        .digest(file.readBytes()).joinToString("") { "%02x".format(it) }
}
