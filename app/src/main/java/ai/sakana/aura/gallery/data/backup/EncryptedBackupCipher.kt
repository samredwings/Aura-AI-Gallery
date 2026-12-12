package ai.sakana.aura.gallery.data.backup

import java.io.BufferedInputStream
import java.io.DataInputStream
import java.io.InputStream
import java.io.IOException
import java.io.OutputStream
import java.nio.ByteBuffer
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.CipherOutputStream
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/** Password-encrypted streaming container for local Aura database snapshots. */
internal object EncryptedBackupCipher {
    private val magic = "AURABK01".toByteArray(Charsets.US_ASCII)
    private const val FORMAT_VERSION = 1
    private const val KDF_ITERATIONS = 310_000
    private const val MIN_KDF_ITERATIONS = 100_000
    private const val MAX_KDF_ITERATIONS = 1_000_000
    private const val SALT_BYTES = 16
    private const val NONCE_BYTES = 12
    private const val TAG_BITS = 128
    private const val KEY_BITS = 256
    private const val MIN_PASSWORD_LENGTH = 12
    private const val MAX_PLAINTEXT_BYTES = 4L * 1024L * 1024L * 1024L
    private val random = SecureRandom()
    private const val HEADER_BYTES = 8 + 1 + 4 + SALT_BYTES + NONCE_BYTES

    fun encrypt(input: InputStream, output: OutputStream, password: CharArray) {
        encrypt(output, password) { encrypted -> input.copyTo(encrypted) }
    }

    /** Streams plaintext directly into the authenticated archive; callers never need a plaintext temp file. */
    fun encrypt(output: OutputStream, password: CharArray, writePlaintext: (OutputStream) -> Unit) {
        require(password.size >= MIN_PASSWORD_LENGTH) { "Use a backup password with at least 12 characters." }
        val salt = ByteArray(SALT_BYTES).also(random::nextBytes)
        val nonce = ByteArray(NONCE_BYTES).also(random::nextBytes)
        val header = ByteBuffer.allocate(HEADER_BYTES)
            .put(magic)
            .put(FORMAT_VERSION.toByte())
            .putInt(KDF_ITERATIONS)
            .put(salt)
            .put(nonce)
            .array()
        val cipher = createCipher(Cipher.ENCRYPT_MODE, password, salt, nonce, KDF_ITERATIONS, header)
        output.write(header)
        CipherOutputStream(output, cipher).use { encrypted ->
            writePlaintext(LimitedOutputStream(encrypted, MAX_PLAINTEXT_BYTES))
        }
    }

    /** Opens an authenticated streaming reader; consumers must read to EOF to verify the GCM tag. */
    fun openDecryptedInputStream(input: InputStream, password: CharArray): InputStream {
        require(password.size >= MIN_PASSWORD_LENGTH) { "Enter the password used when this backup was created." }
        val buffered = if (input is BufferedInputStream) input else BufferedInputStream(input)
        val header = ByteArray(HEADER_BYTES)
        DataInputStream(buffered).readFully(header)
        val headerBuffer = ByteBuffer.wrap(header)
        val actualMagic = ByteArray(magic.size).also(headerBuffer::get)
        require(actualMagic.contentEquals(magic)) { "This is not an Aura Gallery backup." }
        val version = headerBuffer.get().toInt() and 0xff
        require(version == FORMAT_VERSION) { "This Aura backup format is not supported by this version of the app." }
        val iterations = headerBuffer.int
        require(iterations in MIN_KDF_ITERATIONS..MAX_KDF_ITERATIONS) { "The backup encryption parameters are invalid." }
        val salt = ByteArray(SALT_BYTES).also(headerBuffer::get)
        val nonce = ByteArray(NONCE_BYTES).also(headerBuffer::get)
        val cipher = createCipher(Cipher.DECRYPT_MODE, password, salt, nonce, iterations, header)
        return AuthenticatedDecryptingInputStream(buffered, cipher, MAX_PLAINTEXT_BYTES)
    }

    fun decrypt(input: InputStream, output: OutputStream, password: CharArray) {
        openDecryptedInputStream(input, password).use { decrypted ->
            decrypted.copyTo(LimitedOutputStream(output, MAX_PLAINTEXT_BYTES))
        }
        output.flush()
    }

    private fun createCipher(
        mode: Int,
        password: CharArray,
        salt: ByteArray,
        nonce: ByteArray,
        iterations: Int,
        authenticatedHeader: ByteArray,
    ): Cipher {
        val passwordSpec = PBEKeySpec(password, salt, iterations, KEY_BITS)
        val keyBytes = try {
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(passwordSpec).encoded
        } finally {
            passwordSpec.clearPassword()
        }
        return try {
            Cipher.getInstance("AES/GCM/NoPadding").apply {
                init(mode, SecretKeySpec(keyBytes, "AES"), GCMParameterSpec(TAG_BITS, nonce))
                updateAAD(authenticatedHeader)
            }
        } finally {
            keyBytes.fill(0)
        }
    }
}

private class AuthenticatedDecryptingInputStream(
    private val source: InputStream,
    private val cipher: Cipher,
    private val maxPlaintextBytes: Long,
) : InputStream() {
    private val ciphertextBuffer = ByteArray(64 * 1024)
    private var plaintextBuffer = ByteArray(0)
    private var plaintextOffset = 0
    private var totalPlaintextBytes = 0L
    private var finalized = false
    private var closed = false

    override fun read(): Int {
        val single = ByteArray(1)
        val count = read(single, 0, 1)
        return if (count < 0) -1 else single[0].toInt() and 0xff
    }

    override fun read(target: ByteArray, offset: Int, length: Int): Int {
        if (closed) throw IOException("The encrypted backup stream is closed.")
        if (offset < 0 || length < 0 || length > target.size - offset) throw IndexOutOfBoundsException()
        if (length == 0) return 0
        if (!preparePlaintext()) return -1

        val count = minOf(length, plaintextBuffer.size - plaintextOffset)
        plaintextBuffer.copyInto(target, offset, plaintextOffset, plaintextOffset + count)
        plaintextOffset += count
        return count
    }

    private fun preparePlaintext(): Boolean {
        while (plaintextOffset >= plaintextBuffer.size && !finalized) {
            plaintextBuffer.fill(0)
            plaintextBuffer = ByteArray(0)
            plaintextOffset = 0

            val count = source.read(ciphertextBuffer)
            if (count < 0) {
                val finalBytes = try {
                    cipher.doFinal()
                } catch (failure: Exception) {
                    throw IOException("The backup password is incorrect or the encrypted file was modified.", failure)
                }
                accountPlaintext(finalBytes.size)
                plaintextBuffer = finalBytes
                finalized = true
            } else if (count > 0) {
                val next = cipher.update(ciphertextBuffer, 0, count)
                if (next != null && next.isNotEmpty()) {
                    accountPlaintext(next.size)
                    plaintextBuffer = next
                }
            }
        }
        return plaintextOffset < plaintextBuffer.size
    }

    private fun accountPlaintext(count: Int) {
        totalPlaintextBytes += count
        require(totalPlaintextBytes <= maxPlaintextBytes) { "The encrypted backup is larger than Aura supports." }
    }

    override fun close() {
        if (closed) return
        closed = true
        plaintextBuffer.fill(0)
        ciphertextBuffer.fill(0)
        source.close()
    }
}

private class LimitedOutputStream(
    private val delegate: OutputStream,
    private val maxBytes: Long,
) : OutputStream() {
    private var written = 0L

    override fun write(value: Int) {
        checkLimit(1)
        delegate.write(value)
        written++
    }

    override fun write(buffer: ByteArray, offset: Int, length: Int) {
        checkLimit(length)
        delegate.write(buffer, offset, length)
        written += length
    }

    override fun flush() = delegate.flush()

    override fun close() = flush()

    private fun checkLimit(length: Int) {
        require(length >= 0 && written + length <= maxBytes) {
            "The encrypted backup is larger than Aura supports."
        }
    }
}
