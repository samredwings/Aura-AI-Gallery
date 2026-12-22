package ai.sakana.aura.gallery.data.agent

import com.google.gson.JsonParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.InternalCoroutinesApi
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resumeWithException
import okhttp3.Callback
import okhttp3.RequestBody.Companion.asRequestBody
import java.io.File
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Call
import okhttp3.Request
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.SocketTimeoutException
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Keeps the OkHttp call cancellable for the entire response read, not merely until headers arrive.
 */
@OptIn(InternalCoroutinesApi::class)
internal suspend fun <T> executeCancellable(call: Call, readResponse: (Response) -> T): T =
    suspendCancellableCoroutine { continuation ->
        continuation.invokeOnCancellation { call.cancel() }
        try {
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    val token = continuation.tryResumeWithException(e)
                    if (token != null) continuation.completeResume(token)
                }
                override fun onResponse(call: Call, response: Response) {
                    try {
                        val result = response.use(readResponse)
                        val token = continuation.tryResume(result)
                        if (token != null) continuation.completeResume(token)
                    } catch (error: Throwable) {
                        val token = continuation.tryResumeWithException(error)
                        if (token != null) continuation.completeResume(token)
                        if (error is Error) throw error
                    }
                }
            })
        } catch (error: Throwable) {
            val token = continuation.tryResumeWithException(error)
            if (token != null) continuation.completeResume(token)
            if (error is Error) throw error
        }
    }

data class ColabBridgeHealth(
    val model: String,
    val modelLoaded: Boolean,
    val gpu: String,
)

/**
 * HTTP client for the authenticated Aura Colab bridge.
 *
 * The singleton OkHttp instance is injected by NetworkModule so health checks and image
 * uploads share a connection pool. Redirects remain disabled: bearer tokens and private
 * image bytes are never forwarded to a tunnel redirect target.
 */
@Singleton
class ColabBridgeClient @Inject constructor(
    private val client: OkHttpClient,
) {
    suspend fun checkConnection(
        baseUrl: String,
        token: String,
        onCallCreated: (Call) -> Unit = {},
    ): ColabBridgeHealth = withContext(Dispatchers.IO) {
        val normalizedBaseUrl = validateCredentials(baseUrl, token)
        val request = Request.Builder()
            .url(buildEndpoint(normalizedBaseUrl, "/health"))
            .header("Authorization", "Bearer $token")
            .header("Accept", "application/json")
            .get()
            .build()
        val call = client.newCall(request).apply {
            timeout().timeout(HEALTH_TIMEOUT_MS.toLong(), TimeUnit.MILLISECONDS)
        }
        // The owner can cancel the socket immediately when the app backgrounds.
        onCallCreated(call)

        try {
            call.execute().use { response ->
                when (response.code) {
                    401, 403 -> throw IOException(
                        "Colab rejected the access token. Copy the latest token from the running notebook."
                    )
                }
                if (!response.isSuccessful) {
                    throw IOException(
                        "Colab returned HTTP ${response.code}. Check that the notebook server is running."
                    )
                }
                val payload = readResponseBody(
                    response = response,
                    maxBytes = MAX_HEALTH_RESPONSE_BYTES,
                    errorMessage = "Colab health response is too large.",
                ).toString(Charsets.UTF_8)
                parseHealthResponse(payload)
            }
        } catch (error: SocketTimeoutException) {
            throw IOException("Timed out while checking the Colab bridge.", error)
        }
    }

    suspend fun executeInpaint(
        baseUrl: String,
        token: String,
        prompt: String,
        imageBytes: ByteArray,
        maskBytes: ByteArray,
    ): ByteArray = withContext(Dispatchers.IO) {
        val normalizedBaseUrl = validateCredentials(baseUrl, token)
        require(prompt.isNotBlank()) { "Describe the edit before starting inpainting." }
        require(imageBytes.isNotEmpty()) { "The source image is empty." }
        require(maskBytes.isNotEmpty()) { "The inpainting mask is empty." }
        require(imageBytes.size <= MAX_UPLOAD_BYTES) {
            "The selected image exceeds the 15 MB upload limit."
        }
        require(maskBytes.size <= MAX_UPLOAD_BYTES) { "The mask exceeds the 15 MB upload limit." }

        val imageMime = detectImageMimeType(imageBytes)
        val maskMime = detectImageMimeType(maskBytes)
        val imageExtension = if (imageMime == "image/png") "png" else "jpg"
        val maskExtension = if (maskMime == "image/png") "png" else "jpg"
        val body = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart("prompt", prompt)
            .addFormDataPart("steps", DEFAULT_STEPS.toString())
            .addFormDataPart("guidance_scale", DEFAULT_GUIDANCE_SCALE.toString())
            .addFormDataPart("strength", DEFAULT_STRENGTH.toString())
            .addFormDataPart(
                "image",
                "image.$imageExtension",
                imageBytes.toRequestBody(imageMime.toMediaType()),
            )
            .addFormDataPart(
                "mask",
                "mask.$maskExtension",
                maskBytes.toRequestBody(maskMime.toMediaType()),
            )
            .build()
        val request = Request.Builder()
            .url(buildEndpoint(normalizedBaseUrl, "/v1/edit"))
            .header("Authorization", "Bearer $token")
            .header("Accept", "image/png, image/jpeg, application/octet-stream")
            .post(body)
            .build()

        try {
            executeCancellable(client.newCall(request)) { response ->
                when (response.code) {
                    401, 403 -> throw IOException(
                        "Colab authentication failed (HTTP ${response.code}). " +
                            "Copy the latest access token from the running notebook." +
                            readErrorBody(response).asSuffix()
                    )
                    413 -> throw IOException(
                        "Colab rejected the upload as too large (HTTP 413). " +
                            "Image and mask must each be 15 MB or smaller." +
                            readErrorBody(response).asSuffix()
                    )
                    422 -> throw IOException(
                        "Colab could not validate the inpainting request (HTTP 422)." +
                            readErrorBody(response).asSuffix()
                    )
                }
                if (!response.isSuccessful) {
                    throw IOException(
                        "Colab inpainting failed with HTTP ${response.code}." +
                            readErrorBody(response).asSuffix()
                    )
                }

                val contentType = response.header("Content-Type")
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
                    throw IOException("Colab returned an unsupported response type: $contentType.")
                }

                val result = readResponseBody(
                    response = response,
                    maxBytes = MAX_RESPONSE_BYTES,
                    errorMessage = "Colab returned an image larger than 40 MB.",
                )
                if (result.isEmpty()) throw IOException("Colab returned an empty inpainting result.")
                try {
                    detectImageMimeType(result)
                } catch (error: IllegalArgumentException) {
                    throw IOException(
                        "Colab returned data that is not a supported PNG or JPEG image.",
                        error,
                    )
                }
                result
            }
        } catch (error: SocketTimeoutException) {
            throw IOException(
                "Colab GPU processing timed out. Try again when the bridge is responsive.",
                error,
            )
        }
    }

    /**
     * Streams a bounded video to Colab. Cancelling this coroutine cancels the underlying OkHttp call.
     */
    suspend fun executeVideoEdit(
        baseUrl: String,
        token: String,
        videoFile: File,
        operation: String,
        maskFile: File?,
        startMillis: Long,
        endMillis: Long,
        anchorMillis: Long,
        replacementText: String,
        outputFile: File,
        speedStart: Float = 0.75f,
        speedEnd: Float = 1.75f,
        audioFile: File? = null,
        overlayFile: File? = null,
        overlayPosition: String = "bottom_right",
        overlaySize: Float = 0.3f,
    ): File = withContext(Dispatchers.IO) {
        val normalized = validateCredentials(baseUrl, token)
        require(videoFile.isFile && videoFile.length() in 1..MAX_VIDEO_UPLOAD_BYTES) {
            "Choose a video smaller than 120 MB."
        }
        require(operation in VIDEO_OPERATIONS) { "Unsupported video operation." }
        require(startMillis >= 0L && endMillis > startMillis) { "Choose a valid video range." }
        require(replacementText.length <= 160) { "Replacement text must be 160 characters or fewer." }
        if (operation == "speed_ramp") {
            require(speedStart.isFinite() && speedEnd.isFinite() &&
                speedStart in 0.5f..2f && speedEnd in 0.5f..2f) {
                "Speed ramp must stay between 0.5x and 2.0x."
            }
        }
        if (operation == "audio_replace") {
            require(audioFile?.isFile == true && audioFile.length() in 1..MAX_VIDEO_AUDIO_UPLOAD_BYTES) {
                "Choose an audio track smaller than 30 MiB."
            }
        }
        if (operation == "pip_overlay") {
            require(overlayFile?.isFile == true && overlayFile.length() in 1..MAX_PIP_OVERLAY_UPLOAD_BYTES) {
                "Choose an overlay video smaller than 60 MiB."
            }
            require(overlayPosition in PIP_POSITIONS && overlaySize.isFinite() && overlaySize in 0.15f..0.45f) {
                "Choose a supported picture-in-picture position and size."
            }
        }
        if (operation == "text_remove" || operation == "text_replace") {
            require(maskFile?.isFile == true && maskFile.length() > 0L) {
                "Paint over the text body in the preview before continuing."
            }
        }
        val form = MultipartBody.Builder().setType(MultipartBody.FORM)
            .addFormDataPart("operation", operation)
            .addFormDataPart("start_ms", startMillis.toString())
            .addFormDataPart("end_ms", endMillis.toString())
            .addFormDataPart("anchor_ms", anchorMillis.toString())
            .addFormDataPart("replacement_text", replacementText)
            .addFormDataPart("speed_start", speedStart.toString())
            .addFormDataPart("speed_end", speedEnd.toString())
            .addFormDataPart("video", videoFile.name, videoFile.asRequestBody("video/mp4".toMediaType()))
        maskFile?.let { form.addFormDataPart("mask", it.name, it.asRequestBody("image/png".toMediaType())) }
        audioFile?.let { form.addFormDataPart("audio_track", it.name, it.asRequestBody("application/octet-stream".toMediaType())) }
        overlayFile?.let { form.addFormDataPart("overlay_clip", it.name, it.asRequestBody("video/mp4".toMediaType())) }
        form.addFormDataPart("overlay_position", overlayPosition)
        form.addFormDataPart("overlay_size", overlaySize.toString())
        val request = Request.Builder()
            .url(buildEndpoint(normalized, "/v1/video/edit"))
            .header("Authorization", "Bearer $token")
            .header("Accept", "video/mp4, application/octet-stream")
            .post(form.build())
            .build()
        outputFile.parentFile?.mkdirs()
        outputFile.delete()
        try {
            val call = client.newCall(request).apply {
                timeout().timeout(VIDEO_TIMEOUT_MS.toLong(), TimeUnit.MILLISECONDS)
            }
            executeCancellable(call) { response ->
                if (response.code == 401 || response.code == 403) {
                    throw IOException("Colab authentication failed. Reconnect the bridge.")
                }
                if (response.code == 413) {
                    val details = readErrorBody(response)
                    if (details.contains("Video edits are limited to 10 minutes", ignoreCase = true)) {
                        throw IOException("This video is longer than Colab's 10-minute edit limit. Trim it below 10 minutes and try again.")
                    }
                    throw IOException(
                        "Colab rejected this video request (HTTP 413). Check the 120 MiB source limit, " +
                            "2560 px / 4.2 MP frame limit, 10-minute duration limit and 15 MiB mask limit." +
                            details.asSuffix(),
                    )
                }
                if (response.code == 422) {
                    throw IOException(
                        "Colab could not validate the video edit (HTTP 422)." + readErrorBody(response).asSuffix(),
                    )
                }
                if (!response.isSuccessful) {
                    throw IOException("Colab video processing failed with HTTP ${response.code}." + readErrorBody(response).asSuffix())
                }
                val type = response.header("Content-Type").orEmpty().substringBefore(";").trim().lowercase()
                if (type.isNotBlank() && type != "video/mp4" && type != "application/octet-stream") {
                    throw IOException("Colab returned an unsupported video response type: $type.")
                }
                val input = response.body?.byteStream() ?: throw IOException("Colab returned an empty video.")
                var total = 0L
                try {
                    outputFile.outputStream().buffered().use { output ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            val count = input.read(buffer)
                            if (count < 0) break
                            total += count
                            if (total > MAX_VIDEO_RESPONSE_BYTES) throw IOException("Edited video exceeds the 500 MB limit.")
                            output.write(buffer, 0, count)
                        }
                    }
                } finally {
                    input.close()
                }
                if (total == 0L) throw IOException("Colab returned an empty video.")
                outputFile
            }
        } catch (error: Throwable) {
            outputFile.delete()
            if (error is SocketTimeoutException) {
                throw IOException("Video processing timed out. Try a shorter clip.", error)
            }
            throw error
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
            throw IOException("The URL did not return an Aura Colab bridge health response.")
        }
        fun stringValue(key: String, default: String): String {
            val value = json.get(key)
            return if (value != null && value.isJsonPrimitive && value.asJsonPrimitive.isString) {
                value.asString
            } else default
        }
        fun booleanValue(key: String, default: Boolean): Boolean {
            val value = json.get(key)
            return if (value != null && value.isJsonPrimitive && value.asJsonPrimitive.isBoolean) {
                value.asBoolean
            } else default
        }
        return ColabBridgeHealth(
            model = stringValue("model", "SDXL Inpainting"),
            modelLoaded = booleanValue("model_loaded", false),
            gpu = stringValue("gpu", "GPU status unavailable"),
        )
    }

    private fun validateCredentials(baseUrl: String, token: String): String {
        require(baseUrl.isNotBlank()) { "Enter the Colab bridge URL." }
        require(token.isNotBlank()) { "Enter the Colab access token." }
        return ColabEndpointRules.normalizeBaseUrl(baseUrl)
    }

    private fun buildEndpoint(baseUrl: String, path: String): String =
        "${baseUrl.trim().trimEnd('/')}$path"

    private fun readResponseBody(response: Response, maxBytes: Int, errorMessage: String): ByteArray {
        val stream = response.body?.byteStream() ?: return byteArrayOf()
        return stream.use { input -> readBounded(input, maxBytes, errorMessage) }
    }

    private fun readErrorBody(response: Response): String {
        val body = response.body ?: return ""
        return runCatching {
            body.byteStream().use { input ->
                readBounded(input, MAX_ERROR_BODY_BYTES, "Colab error response is too large.")
                    .toString(Charsets.UTF_8)
            }
        }.getOrNull()?.trim()?.takeIf(String::isNotBlank).orEmpty()
    }

    private fun readBounded(input: InputStream, maxBytes: Int, errorMessage: String): ByteArray {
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
        val isPng = bytes.size >= PNG_SIGNATURE.size &&
            PNG_SIGNATURE.indices.all { bytes[it] == PNG_SIGNATURE[it] }
        if (isPng) return "image/png"
        val isJpeg = bytes.size >= 3 &&
            bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte() && bytes[2] == 0xFF.toByte()
        if (isJpeg) return "image/jpeg"
        throw IllegalArgumentException("Unsupported image format. Use PNG or JPEG.")
    }

    private fun String.asSuffix(): String = if (isBlank()) "" else " Details: $this"

    companion object {
        const val HEALTH_TIMEOUT_MS = 12_000
        const val CONNECT_TIMEOUT_MS = 20_000
        const val READ_TIMEOUT_MS = 10 * 60_000
        const val WRITE_TIMEOUT_MS = 120_000
        const val INFERENCE_CALL_TIMEOUT_MS = 12 * 60_000
        const val DEFAULT_STEPS = 25
        const val DEFAULT_GUIDANCE_SCALE = 7.5
        const val DEFAULT_STRENGTH = 0.95
        const val MAX_UPLOAD_BYTES = 15 * 1024 * 1024
        const val MAX_VIDEO_UPLOAD_BYTES = 120L * 1024L * 1024L
        const val MAX_VIDEO_AUDIO_UPLOAD_BYTES = 30L * 1024L * 1024L
        const val MAX_PIP_OVERLAY_UPLOAD_BYTES = 60L * 1024L * 1024L
        private val PIP_POSITIONS = setOf("top_left", "top_right", "bottom_left", "bottom_right")
        const val VIDEO_TIMEOUT_MS = 20 * 60_000
        private const val MAX_VIDEO_RESPONSE_BYTES = 500L * 1024L * 1024L
        private val VIDEO_OPERATIONS = setOf("text_remove", "text_replace", "light_fix", "restore", "enhance", "upscale", "speed_ramp", "audio_replace", "pip_overlay")
        private const val MAX_RESPONSE_BYTES = 40 * 1024 * 1024
        private const val MAX_HEALTH_RESPONSE_BYTES = 64 * 1024
        private const val MAX_ERROR_BODY_BYTES = 500
        private val PNG_SIGNATURE = byteArrayOf(
            0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
        )
    }
}
