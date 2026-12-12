package ai.sakana.aura.gallery.data.backup

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

class EncryptedBackupCipherTest {
    @Test
    fun encryptedArchiveRoundTripsWithoutExposingPlaintext() {
        val plain = "Aura Gallery database snapshot".repeat(2_000).toByteArray()
        val encrypted = ByteArrayOutputStream()

        EncryptedBackupCipher.encrypt(
            input = ByteArrayInputStream(plain),
            output = encrypted,
            password = "correct horse battery staple".toCharArray(),
        )

        val archive = encrypted.toByteArray()
        assertFalse(archive.contentEquals(plain))
        val restored = ByteArrayOutputStream()
        EncryptedBackupCipher.decrypt(
            input = ByteArrayInputStream(archive),
            output = restored,
            password = "correct horse battery staple".toCharArray(),
        )
        assertArrayEquals(plain, restored.toByteArray())
    }

    @Test
    fun authenticatedInputStreamReadsInChunksAndVerifiesTheFinalTag() {
        val plain = ByteArray(256 * 1024) { index -> (index % 251).toByte() }
        val encrypted = ByteArrayOutputStream()
        EncryptedBackupCipher.encrypt(
            ByteArrayInputStream(plain),
            encrypted,
            "correct horse battery staple".toCharArray(),
        )

        val restored = ByteArrayOutputStream()
        EncryptedBackupCipher.openDecryptedInputStream(
            ByteArrayInputStream(encrypted.toByteArray()),
            "correct horse battery staple".toCharArray(),
        ).use { stream ->
            val buffer = ByteArray(997)
            while (true) {
                val count = stream.read(buffer)
                if (count < 0) break
                restored.write(buffer, 0, count)
            }
        }
        assertArrayEquals(plain, restored.toByteArray())
    }

    @Test
    fun authenticatedInputStreamRejectsTamperingWhenReadToEnd() {
        val encrypted = ByteArrayOutputStream()
        EncryptedBackupCipher.encrypt(
            ByteArrayInputStream(ByteArray(128 * 1024) { it.toByte() }),
            encrypted,
            "correct horse battery staple".toCharArray(),
        )
        val tampered = encrypted.toByteArray().also { bytes ->
            bytes[bytes.lastIndex] = (bytes.last().toInt() xor 0x20).toByte()
        }

        assertThrows(Exception::class.java) {
            EncryptedBackupCipher.openDecryptedInputStream(
                ByteArrayInputStream(tampered),
                "correct horse battery staple".toCharArray(),
            ).use { stream ->
                val buffer = ByteArray(4096)
                while (stream.read(buffer) >= 0) Unit
            }
        }
    }

    @Test
    fun wrongPasswordCannotDecryptArchive() {
        val encrypted = ByteArrayOutputStream()
        EncryptedBackupCipher.encrypt(
            ByteArrayInputStream(byteArrayOf(1, 2, 3, 4)),
            encrypted,
            "correct horse battery staple".toCharArray(),
        )

        assertThrows(Exception::class.java) {
            EncryptedBackupCipher.decrypt(
                ByteArrayInputStream(encrypted.toByteArray()),
                ByteArrayOutputStream(),
                "wrong password".toCharArray(),
            )
        }
    }

    @Test
    fun modifiedCiphertextFailsAuthentication() {
        val encrypted = ByteArrayOutputStream()
        EncryptedBackupCipher.encrypt(
            ByteArrayInputStream("private gallery metadata".toByteArray()),
            encrypted,
            "correct horse battery staple".toCharArray(),
        )
        val tampered = encrypted.toByteArray().also { it[it.lastIndex] = (it.last().toInt() xor 0x01).toByte() }

        assertThrows(Exception::class.java) {
            EncryptedBackupCipher.decrypt(
                ByteArrayInputStream(tampered),
                ByteArrayOutputStream(),
                "correct horse battery staple".toCharArray(),
            )
        }
    }
}
