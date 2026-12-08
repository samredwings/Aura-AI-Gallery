package ai.sakana.aura.gallery.data.credential

import org.junit.Assert.assertEquals
import org.junit.Test

class SecureCredentialReadTest {
    @Test
    fun missingCredentialIsDifferentFromUnreadableSecureStorage() {
        val missing: SecureCredentialRead<String?> = SecureCredentialRead.capture { null }
        val unreadable: SecureCredentialRead<String?> = SecureCredentialRead.capture {
            throw IllegalStateException("keystore internals must not escape")
        }

        assertEquals(SecureCredentialRead.Value<String?>(null), missing)
        assertEquals(
            SecureCredentialRead.Unreadable(SecureCredentialRead.ERROR_MESSAGE),
            unreadable,
        )
    }

    @Test
    fun successfulReadReturnsTheCredentialValue() {
        val result = SecureCredentialRead.capture { "encrypted-token" }
        assertEquals(SecureCredentialRead.Value("encrypted-token"), result)
    }
}
