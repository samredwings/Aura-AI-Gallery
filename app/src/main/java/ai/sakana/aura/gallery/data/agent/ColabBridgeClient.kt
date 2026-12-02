package ai.sakana.aura.gallery.data.agent

import com.google.gson.JsonParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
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
 * Endpoints:
 * GET  /health
 * POST /v1/edit
 *
 * The injectable connection factory keeps both operations testable
 * without requiring a live Colab runtime.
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
        validateCredentials(baseUrl, token)

        val connection = connectionFactory(buildEndpoint(baseUrl, "/health")).apply {
            requestMethod = "GET"
            connectTimeout = HEALTH_TIMEOUT_MS
            readTimeout = HEALTH_TIMEOUT_MS
            useCaches = false
            setRequestProperty("Authorization", "Bearer $token")
            setRequestProperty("Accept", "application/json")
        }

        try {
            val status = connection.responseCode
            when (status) {
                HttpURLConnection.HTTP_UNAUTHORIZED,
                HttpURLConnection.HTTP_FORBIDDEN -> throw IOException(
                    "Colab rejected the access token. Copy the latest token from the running notebook."
                )
            }

            if (status !in 200..299) {
                throw IOException(
                    "Colab returned HTTP $status. Check that the notebook server is running."
                )
            }

            val payload = connection.inputStream.use { input ->
                readBounded(
                    input = input,
                    maxBytes = MAX_HEALTH_RESPONSE_BYTES,
                    errorMessage = "Colab health response is too large."
                ).toString(Charsets.UTF_8)
            }

            parseHealthResponse(payload)
        } catch (error: SocketTimeoutException) {
            throw IOException("Timed out while checking the Colab bridge.", error)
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
        validateCredentials(baseUrl, token)

        require(prompt.isNotBlank()) {
            "Describe the edit before starting inpainting."
        }
        require(imageBytes.isNotEmpty()) { "The source image is empty." }
        require(maskBytes.isNotEmpty()) { "The inpainting mask is empty." }
        require(imageBytes.size <= MAX_UPLOAD_BYTES) {
            "The selected image exceeds the 15 MB upload limit."
        }
        require(maskBytes.size <= MAX_UPLOAD_BYTES) {
            "The mask exceeds the 15 MB upload limit."
        }

        val imageMime = detectImageMimeType(imageBytes)
        val maskMime = detectImageMimeType(maskBytes)
        val boundary = "AuraBoundary-${UUID.randomUUID()}"

        val connection = connectionFactory(buildEndpoint(baseUrl, "/v1/edit")).apply {
            requestMethod = "POST"
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            doOutput = true
            doInput = true
            useCaches = false
            setRequestProperty("Authorization", "Bearer $token")
            setRequestProperty(
                "Accept",
                "image/png, image/jpeg, application/octet-stream"
            )
            setRequestProperty(
                "Content-Type",
                "multipart/form-data; boundary=$boundary"
            )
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
                        DEFAULT_GUIDANCE_SCALE.toString()
                    )
                    writeTextPart(
                        output,
                        boundary,
                        "strength",
                        DEFAULT_STRENGTH.toString()
                    )
                    writeFilePart(output, boundary, "image", imageMime, imageBytes)
                    writeFilePart(output, boundary, "mask", maskMime, maskBytes)
                    output.write("--$boundary--\r\n".toByteArray(Charsets.UTF_8))
                    output.flush()
                }
            } catch (error: SocketTimeoutException) {
                throw IOException(
                    "Timed out while uploading the image to the Colab bridge.",
                    error
                )
            }

            val status = try {
                connection.responseCode
            } catch (error: SocketTimeoutException) {
                throw IOException(
                    "Colab GPU processing timed out. Try again when the bridge is responsive.",
                    error
                )
            }

            when (status) {
                HttpURLConnection.HTTP_UNAUTHORIZED,
                HttpURLConnection.HTTP_FORBIDDEN -> throw IOException(
                    "Colab authentication failed (HTTP $status). " +
                        "Copy the latest access token from the running notebook." +
                        readErrorBody(connection).asSuffix()
                )

                HttpURLConnection.HTTP_ENTITY_TOO_LARGE -> throw IOException(
                    "Colab rejected the upload as too large (HTTP 413). " +
                        "Image and mask must each be 15 MB or smaller." +
                        readErrorBody(connection).asSuffix()
                )

                422 -> throw IOException(
                    "Colab could not validate the inpainting request (HTTP 422)." +
                        readErrorBody(connection).asSuffix()
                )
            }

            if (status !in 200..299) {
                throw IOException(
                    "Colab inpainting failed with HTTP $status." +
                        readErrorBody(connection).asSuffix()
                )
            }

            val contentType = connection.contentType
                .orEmpty()
                .substringBefore(";")
                .trim()
                .lowercase()

            if (
                contentType.isNotBlank() &&
                contentType != "image/png" &&
                contentType != "image/jpeg" &&
                contentType != "application/octet-stream"
            ) {
                throw IOException(
                    "Colab returned an unsupported response type: $contentType."
                )
            }

            val result = connection.inputStream.use { input ->
                readBounded(
                    input = input,
                    maxBytes = MAX_RESPONSE_BYTES,
                    errorMessage = "Colab returned an image larger than 40 MB."
                )
            }

            if (result.isEmpty()) {
                throw IOException("Colab returned an empty inpainting result.")
            }

            try {
                detectImageMimeType(result)
            } catch (error: IllegalArgumentException) {
                throw IOException(
                    "Colab returned data that is not a supported PNG or JPEG image.",
                    error
                )
            }

            result
        } catch (error: SocketTimeoutException) {
            throw IOException(
                "Colab GPU processing timed out. Try again when the bridge is responsive.",
                error
            )
        } finally {
            connection.disconnect()
        }
    }

    private fun parseHealthResponse(payload: String): ColabBridgeHealth {
        val json = try {
            JsonParser.parseString(payload).asJsonObject
        } catch (error: Exception) {
            throw IOException("Colab returned an invalid health response.", error)
        }

        val status = json.get("status")
        if (
            status == null ||
            !status.isJsonPrimitive ||
            !status.asJsonPrimitive.isString ||
            status.asString != "ok"
        ) {
            throw IOException(
                "The URL did not return an Aura Colab bridge health response."
            )
        }

        fun stringValue(key: String, default: String): String {
            val value = json.get(key)
            return if (
                value != null &&
                value.isJsonPrimitive &&
                value.asJsonPrimitive.isString
            ) {
                value.asString
            } else {
                default
            }
        }

        fun booleanValue(key: String, default: Boolean): Boolean {
            val value = json.get(key)
            return if (
                value != null &&
                value.isJsonPrimitive &&
                value.asJsonPrimitive.isBoolean
            ) {
                value.asBoolean
            } else {
                default
            }
        }

        return ColabBridgeHealth(
            model = stringValue("model", "SDXL Inpainting"),
            modelLoaded = booleanValue("model_loaded", false),
            gpu = stringValue("gpu", "GPU status unavailable")
        )
    }

    private fun validateCredentials(baseUrl: String, token: String) {
        require(baseUrl.isNotBlank()) { "Enter the Colab bridge URL." }
        require(token.isNotBlank()) { "Enter the Colab access token." }

        val url = try {
            URL(baseUrl.trim().trimEnd('/'))
        } catch (error: Exception) {
            throw IllegalArgumentException("Enter a valid Colab bridge URL.", error)
        }

        require(
            (url.protocol == "http" || url.protocol == "https") &&
                url.host.isNotBlank() &&
                url.userInfo == null &&
                url.query == null &&
                url.ref == null
        ) {
            "The Colab bridge URL must be a valid HTTP or HTTPS base URL."
        }
    }

    private fun buildEndpoint(baseUrl: String, path: String): URL =
        try {
            URL("${baseUrl.trim().trimEnd('/')}$path")
        } catch (error: Exception) {
            throw IllegalArgumentException(
                "Unable to construct the Colab endpoint URL.",
                error
            )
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
        mimeType: String,
        bytes: ByteArray,
    ) {
        val extension = if (mimeType == "image/png") "png" else "jpg"
        output.write("--$boundary\r\n".toByteArray(Charsets.UTF_8))
        output.write(
            (
                "Content-Disposition: form-data; name=\"$fieldName\"; " +
                    "filename=\"$fieldName.$extension\"\r\n"
                ).toByteArray(Charsets.UTF_8)
        )
        output.write(
            "Content-Type: $mimeType\r\n\r\n".toByteArray(Charsets.UTF_8)
        )
        output.write(bytes)
        output.write("\r\n".toByteArray(Charsets.UTF_8))
    }

    private fun readBounded(
        input: InputStream,
        maxBytes: Int,
        errorMessage: String,
    ): ByteArray {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(16 * 1024)
        var total = 0

        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            if (read > maxBytes - total) throw IOException(errorMessage)
            total += read
            output.write(buffer, 0, read)
        }

        return output.toByteArray()
    }

    private fun detectImageMimeType(bytes: ByteArray): String {
        val isPng =
            bytes.size >= PNG_SIGNATURE.size &&
                PNG_SIGNATURE.indices.all { bytes[it] == PNG_SIGNATURE[it] }

        if (isPng) return "image/png"

        val isJpeg =
            bytes.size >= 3 &&
                bytes[0] == 0xFF.toByte() &&
                bytes[1] == 0xD8.toByte() &&
                bytes[2] == 0xFF.toByte()

        if (isJpeg) return "image/jpeg"

        throw IllegalArgumentException("Unsupported image format. Use PNG or JPEG.")
    }

    private fun readErrorBody(connection: HttpURLConnection): String {
        val stream = connection.errorStream ?: return ""
        return runCatching {
            stream.use { input ->
                readBounded(
                    input = input,
                    maxBytes = MAX_ERROR_BODY_BYTES,
                    errorMessage = "Colab error response is too large."
                ).toString(Charsets.UTF_8)
            }
        }.getOrNull()?.trim()?.takeIf { it.isNotBlank() }.orEmpty()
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
        private const val MAX_HEALTH_RESPONSE_BYTES = 64 * 1024
        private const val MAX_ERROR_BODY_BYTES = 500

        private val PNG_SIGNATURE = byteArrayOf(
            0x89.toByte(),
            0x50,
            0x4E,
            0x47,
            0x0D,
            0x0A,
            0x1A,
            0x0A
        )
    }
}
