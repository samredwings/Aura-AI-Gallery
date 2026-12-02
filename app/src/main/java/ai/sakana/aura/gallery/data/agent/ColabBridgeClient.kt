package ai.sakana.aura.gallery.data.agent

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.util.UUID

data class ColabBridgeHealth(
    val model: String,
    val modelLoaded: Boolean,
    val gpu: String,
)

/**
 * HTTP client for the authenticated Aura Colab bridge.
 *
 * The /health handshake is used by the Connect button, while /v1/edit
 * performs multipart inpainting. The injectable connection factory keeps
 * both operations testable without a live Colab runtime.
 */
class ColabBridgeClient(
    private val connectionFactory: (URL) -> HttpURLConnection = {
        it.openConnection() as HttpURLConnection
    },
) {
    suspend fun checkConnection(
        baseUrl: String,
        token: String,
    ): ColabBridgeHealth = withContext(Dispatchers.IO) {
        require(baseUrl.isNotBlank()) { "Enter the Colab bridge URL." }
        val endpoint = URL("${baseUrl.trimEnd('/')}/health")
        val connection = connectionFactory(endpoint).apply {
            requestMethod = "GET"
            connectTimeout = HEALTH_TIMEOUT_MS
            readTimeout = HEALTH_TIMEOUT_MS
            setRequestProperty("Authorization", "Bearer $token")
            setRequestProperty("Accept", "application/json")
        }

        try {
            val status = connection.responseCode
            if (
                status == HttpURLConnection.HTTP_UNAUTHORIZED ||
                status == HttpURLConnection.HTTP_FORBIDDEN
            ) {
                error(
                    "Colab rejected the access token. Copy the latest token from the running notebook."
                )
            }
            if (status !in 200..299) {
                error(
                    "Colab returned HTTP $status. Check that the notebook server is still running."
                )
            }

            val payload = connection.inputStream.bufferedReader().use { it.readText() }
            val json = JSONObject(payload)
            check(json.optString("status") == "ok") {
                "The URL did not return an Aura Colab bridge health response."
            }

            ColabBridgeHealth(
                model = json.optString("model", "SDXL Inpainting"),
                modelLoaded = json.optBoolean("model_loaded", false),
                gpu = json.optString("gpu", "GPU status unavailable"),
            )
        } finally {
            connection.disconnect()
        }
    }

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
        require(imageBytes.size <= MAX_UPLOAD_BYTES) {
            "The selected image is larger than the 15 MB bridge limit."
        }
        require(maskBytes.size <= MAX_UPLOAD_BYTES) {
            "The mask is larger than the 15 MB bridge limit."
        }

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
                    writeTextPart(
                        output,
                        boundary,
                        "guidance_scale",
                        DEFAULT_GUIDANCE_SCALE.toString(),
                    )
                    writeTextPart(output, boundary, "strength", DEFAULT_STRENGTH.toString())
                    writeFilePart(output, boundary, "image", "image", imageBytes)
                    writeFilePart(output, boundary, "mask", "mask", maskBytes)
                    output.write("--$boundary--\r\n".toByteArray(Charsets.UTF_8))
                    output.flush()
                }
            } catch (error: SocketTimeoutException) {
                throw IOException(
                    "Timed out while uploading the image to the Colab bridge.",
                    error,
                )
            }

            val status = try {
                connection.responseCode
            } catch (error: SocketTimeoutException) {
                throw IOException(
                    "Colab GPU processing timed out. Try again when the bridge is responsive.",
                    error,
                )
            }

            when (status) {
                HttpURLConnection.HTTP_UNAUTHORIZED,
                HttpURLConnection.HTTP_FORBIDDEN -> {
                    val detail = readErrorBody(connection)
                    throw IOException(
                        "Colab authentication failed (HTTP $status). " +
                            "Copy the latest access token from the running notebook." +
                            detail.asSuffix(),
                    )
                }

                HttpURLConnection.HTTP_ENTITY_TOO_LARGE -> {
                    val detail = readErrorBody(connection)
                    throw IOException(
                        "Colab rejected the upload as too large (HTTP 413). " +
                            "Image and mask must each be 15 MB or smaller." +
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
                throw IOException(
                    "Colab inpainting failed with HTTP $status." + detail.asSuffix()
                )
            }

            val contentType = connection.contentType.orEmpty().lowercase()
            if (
                contentType.isNotBlank() &&
                !contentType.startsWith("image/") &&
                !contentType.startsWith("application/octet-stream")
            ) {
                throw IOException(
                    "Colab returned an unexpected response type: $contentType."
                )
            }

            readResponseBytes(connection).also { result ->
                if (result.isEmpty()) {
                    throw IOException("Colab returned an empty inpainting result.")
                }
            }
        } catch (error: SocketTimeoutException) {
            throw IOException(
                "Colab GPU processing timed out. Try again when the bridge is responsive.",
                error,
            )
        } finally {
            connection.disconnect()
        }
    }

    private fun writeTextPart(
        output: OutputStream,
        boundary: String,
        name: String,
        value: String,
    ) {
        output.write("--$boundary\r\n".toByteArray(Charsets.UTF_8))
        output.write(
            "Content-Disposition: form-data; name=\"$name\"\r\n\r\n"
                .toByteArray(Charsets.UTF_8)
        )
        output.write(value.toByteArray(Charsets.UTF_8))
        output.write("\r\n".toByteArray(Charsets.UTF_8))
    }

    private fun writeFilePart(
        output: OutputStream,
        boundary: String,
        fieldName: String,
        fileNamePrefix: String,
        bytes: ByteArray,
    ) {
        val mimeType = detectImageMimeType(bytes)
        val extension = if (mimeType == "image/png") "png" else "jpg"

        output.write("--$boundary\r\n".toByteArray(Charsets.UTF_8))
        output.write(
            (
                "Content-Disposition: form-data; name=\"$fieldName\"; " +
                    "filename=\"$fileNamePrefix.$extension\"\r\n"
            ).toByteArray(Charsets.UTF_8)
        )
        output.write("Content-Type: $mimeType\r\n\r\n".toByteArray(Charsets.UTF_8))
        output.write(bytes)
        output.write("\r\n".toByteArray(Charsets.UTF_8))
    }

    private fun readResponseBytes(connection: HttpURLConnection): ByteArray =
        connection.inputStream.use { input ->
            val sink = ByteArrayOutputStream()
            val buffer = ByteArray(16 * 1024)
            var total = 0

            while (true) {
                val read = input.read(buffer)
                if (read < 0) break

                total += read
                if (total > MAX_RESPONSE_BYTES) {
                    throw IOException(
                        "Colab returned an unexpectedly large inpainting result."
                    )
                }
                sink.write(buffer, 0, read)
            }

            sink.toByteArray()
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
        val body = runCatching {
            stream.bufferedReader().use { it.readText() }
        }.getOrNull()?.trim().orEmpty()

        return body.takeIf(String::isNotBlank)?.take(MAX_ERROR_BODY_CHARS) ?: ""
    }

    private fun String.asSuffix(): String =
        if (isBlank()) "" else " Details: $this"

    companion object {
        const val HEALTH_TIMEOUT_MS = 12_000
        const val CONNECT_TIMEOUT_MS = 20_000
        const val READ_TIMEOUT_MS = 120_000

        const val DEFAULT_STEPS = 25
        const val DEFAULT_GUIDANCE_SCALE = 7.5
        const val DEFAULT_STRENGTH = 0.95

        private const val MAX_UPLOAD_BYTES = 15 * 1024 * 1024
        private const val MAX_RESPONSE_BYTES = 40 * 1024 * 1024
        private const val MAX_ERROR_BODY_CHARS = 500

        private val PNG_SIGNATURE = byteArrayOf(
            0x89.toByte(),
            0x50,
            0x4E,
            0x47,
            0x0D,
            0x0A,
            0x1A,
            0x0A,
        )
    }
}
