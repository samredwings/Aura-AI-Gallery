package ai.sakana.aura.gallery.data.agent

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.util.UUID

/**
 * HTTP client for the authenticated Aura Colab bridge.
 *
 * The injected connection factory keeps the multipart protocol testable without
 * requiring a live Colab runtime.
 */
class ColabBridgeClient(
    private val connectionFactory: (URL) -> HttpURLConnection = {
        it.openConnection() as HttpURLConnection
    },
) {
    suspend fun executeInpaint(
        baseUrl: String,
        token: String,
        prompt: String,
        imageBytes: ByteArray,
        maskBytes: ByteArray,
    ): ByteArray = withContext(Dispatchers.IO) {
        require(baseUrl.isNotBlank()) { "Enter the Colab bridge URL." }
        require(token.isNotBlank()) { "Enter the Colab access token." }
        require(prompt.isNotBlank()) { "Describe the edit before starting inpainting." }
        require(imageBytes.isNotEmpty()) { "The source image is empty." }
        require(maskBytes.isNotEmpty()) { "The inpainting mask is empty." }

        val boundary = "AuraBoundary-${UUID.randomUUID()}"
        val endpoint = URL("${baseUrl.trimEnd('/')}/v1/edit")
        val connection = connectionFactory(endpoint).apply {
            requestMethod = "POST"
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            doOutput = true
            doInput = true
            useCaches = false
            setRequestProperty("Authorization", "Bearer $token")
            setRequestProperty("Accept", "image/png, image/jpeg, application/octet-stream")
            setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
            setChunkedStreamingMode(64 * 1024)
        }

        try {
            try {
                connection.outputStream.use { output ->
                    writeTextPart(output, boundary, "prompt", prompt)
                    writeTextPart(output, boundary, "steps", DEFAULT_STEPS.toString())
                    // Send both names: the bridge's current FastAPI contract uses "guidance",
                    // while clients implementing the public request spec use "guidance_scale".
                    writeTextPart(output, boundary, "guidance", DEFAULT_GUIDANCE_SCALE.toString())
                    writeTextPart(output, boundary, "guidance_scale", DEFAULT_GUIDANCE_SCALE.toString())
                    writeTextPart(output, boundary, "strength", DEFAULT_STRENGTH.toString())
                    writeFilePart(output, boundary, "image", "image", imageBytes)
                    writeFilePart(output, boundary, "mask", "mask", maskBytes)
                    output.write("--$boundary--\r\n".toByteArray(Charsets.UTF_8))
                    output.flush()
                }
            } catch (error: SocketTimeoutException) {
                throw IOException("Timed out while uploading the image to the Colab bridge.", error)
            }

            val status = try {
                connection.responseCode
            } catch (error: SocketTimeoutException) {
                throw IOException("Colab GPU processing timed out. Try again when the bridge is responsive.", error)
            }

            when (status) {
                HttpURLConnection.HTTP_UNAUTHORIZED,
                HttpURLConnection.HTTP_FORBIDDEN -> {
                    val detail = readErrorBody(connection)
                    throw IOException(
                        "Colab authentication failed (HTTP $status). Copy the latest access token from the running notebook." +
                            detail.asSuffix(),
                    )
                }
                HttpURLConnection.HTTP_UNPROCESSABLE_ENTITY -> {
                    val detail = readErrorBody(connection)
                    throw IOException(
                        "Colab could not validate the inpainting request (HTTP 422)." +
                            detail.asSuffix(),
                    )
                }
            }

            if (status !in 200..299) {
                val detail = readErrorBody(connection)
                throw IOException("Colab inpainting failed with HTTP $status." + detail.asSuffix())
            }

            val contentType = connection.contentType.orEmpty().lowercase()
            if (contentType.isNotBlank() &&
                !contentType.startsWith("image/") &&
                !contentType.startsWith("application/octet-stream")
            ) {
                throw IOException("Colab returned an unexpected response type: $contentType.")
            }

            connection.inputStream.use { it.readBytes() }.also { result ->
                if (result.isEmpty()) throw IOException("Colab returned an empty inpainting result.")
            }
        } catch (error: SocketTimeoutException) {
            throw IOException("Colab GPU processing timed out. Try again when the bridge is responsive.", error)
        } finally {
            connection.disconnect()
        }
    }

    private fun writeTextPart(
        output: java.io.OutputStream,
        boundary: String,
        name: String,
        value: String,
    ) {
        output.write("--$boundary\r\n".toByteArray(Charsets.UTF_8))
        output.write("Content-Disposition: form-data; name=\"$name\"\r\n\r\n".toByteArray(Charsets.UTF_8))
        output.write(value.toByteArray(Charsets.UTF_8))
        output.write("\r\n".toByteArray(Charsets.UTF_8))
    }

    private fun writeFilePart(
        output: java.io.OutputStream,
        boundary: String,
        fieldName: String,
        fileNamePrefix: String,
        bytes: ByteArray,
    ) {
        val mimeType = detectImageMimeType(bytes)
        val extension = if (mimeType == "image/png") "png" else "jpg"
        output.write("--$boundary\r\n".toByteArray(Charsets.UTF_8))
        output.write(
            "Content-Disposition: form-data; name=\"$fieldName\"; filename=\"$fileNamePrefix.$extension\"\r\n".toByteArray(Charsets.UTF_8),
        )
        output.write("Content-Type: $mimeType\r\n\r\n".toByteArray(Charsets.UTF_8))
        output.write(bytes)
        output.write("\r\n".toByteArray(Charsets.UTF_8))
    }

    private fun detectImageMimeType(bytes: ByteArray): String =
        if (
            bytes.size >= PNG_SIGNATURE.size &&
            PNG_SIGNATURE.indices.all { bytes[it] == PNG_SIGNATURE[it] }
        ) {
            "image/png"
        } else {
            "image/jpeg"
        }

    private fun readErrorBody(connection: HttpURLConnection): String {
        val stream = runCatching { connection.errorStream }.getOrNull() ?: return ""
        val body = runCatching { stream.bufferedReader().use { it.readText() } }.getOrNull()
            ?.trim()
            .orEmpty()
        return body.takeIf(String::isNotBlank)?.take(MAX_ERROR_BODY_CHARS) ?: ""
    }

    private fun String.asSuffix(): String = if (isBlank()) "" else " Details: $this"

    companion object {
        const val CONNECT_TIMEOUT_MS = 20_000
        const val READ_TIMEOUT_MS = 120_000
        const val DEFAULT_STEPS = 25
        const val DEFAULT_GUIDANCE_SCALE = 7.5
        const val DEFAULT_STRENGTH = 0.95

        private const val MAX_ERROR_BODY_CHARS = 500
        private val PNG_SIGNATURE = byteArrayOf(
            0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
        )
    }
}
