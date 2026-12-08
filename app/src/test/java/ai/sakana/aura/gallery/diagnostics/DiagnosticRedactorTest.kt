package ai.sakana.aura.gallery.diagnostics

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DiagnosticRedactorTest {
    @Test
    fun `redacts media uri bearer token and key-like assignments`() {
        val input = "uri=content://media/external/images/media/99 Authorization: Bearer abc123 token=private-value"
        val result = DiagnosticRedactor.redact(input)

        assertTrue(result.contains("<redacted-media-uri>"))
        assertTrue(result.contains("Authorization: Bearer <redacted>"))
        assertTrue(result.contains("Bearer <redacted>"))
        assertTrue(result.contains("token=<redacted>"))
        assertFalse(result.contains("media/99"))
        assertFalse(result.contains("abc123"))
        assertFalse(result.contains("private-value"))
    }
}
