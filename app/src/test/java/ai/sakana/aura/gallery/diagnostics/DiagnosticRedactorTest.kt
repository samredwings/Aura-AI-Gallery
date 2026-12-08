package ai.sakana.aura.gallery.diagnostics

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DiagnosticRedactorTest {
    @Test
    fun removesMediaReferencesAndCredentialValuesBeforePersistence() {
        val raw = "content://media/external/images/1 file:///storage/emulated/0/DCIM/photo.jpg " +
            "/storage/emulated/0/Pictures/private.png Bearer abc123 " +
            "hf_abcdefghijklmnopqrstuvwxyz123456 api_key=private-value"

        val redacted = DiagnosticRedactor.redact(raw)

        assertTrue(redacted.contains("<redacted-media-uri>"))
        assertTrue(redacted.contains("<redacted-file-uri>"))
        assertTrue(redacted.contains("<redacted-device-path>"))
        assertTrue(redacted.contains("Bearer <redacted>"))
        assertFalse(redacted.contains("photo.jpg"))
        assertFalse(redacted.contains("private.png"))
        assertFalse(redacted.contains("abc123"))
        assertFalse(redacted.contains("hf_abcdefghijklmnopqrstuvwxyz123456"))
        assertFalse(redacted.contains("private-value"))
    }

    @Test
    fun redactsCredentialAssignmentsAndAuthorizationHeaders() {
        val raw = "Authorization: Bearer secret-token access_token=another-secret"

        val redacted = DiagnosticRedactor.redact(raw)

        assertFalse(redacted.contains("secret-token"))
        assertFalse(redacted.contains("another-secret"))
        assertTrue(redacted.contains("<redacted>"))
    }

    @Test
    fun redactsPromptsQueriesOcrAndMediaNames() {
        val raw = """prompt="private photo prompt" query='family at home' ocr_text="address 123" filename=family.jpg"""

        val redacted = DiagnosticRedactor.redact(raw)

        assertFalse(redacted.contains("private photo prompt"))
        assertFalse(redacted.contains("family at home"))
        assertFalse(redacted.contains("address 123"))
        assertFalse(redacted.contains("family.jpg"))
        assertTrue(redacted.contains("<redacted-user-content>"))
    }
}
