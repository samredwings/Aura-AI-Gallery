package ai.sakana.aura.gallery.data.provider

import ai.sakana.aura.gallery.data.agent.executeCancellable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import ai.sakana.aura.gallery.domain.provider.HuggingFaceImageRules
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.net.SocketTimeoutException
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Image-to-video adapter for Hugging Face's Fal queue provider.
 * Provider model IDs are resolved from the Hub's inferenceProviderMapping rather than guessed.
 * The image is sent as a request-scoped data URL and is never persisted by this client.
 */
@Singleton
class HuggingFaceVideoClient @Inject constructor(
    private val httpClient: OkHttpClient,
) {
    suspend fun generate(
        token: String,
        modelId: String,
        imageBytes: ByteArray,
        prompt: String,
        negativePrompt: String,
        numFrames: Int,
        steps: Int,
        guidanceScale: Float,
        seed: Long?,
        outputFile: File,
    ): File = withContext(Dispatchers.IO) {
        require(HuggingFaceImageRules.isValidToken(token)) { "A valid Hugging Face token is required." }
        require(modelId.matches(MODEL_ID_PATTERN)) { "Enter a valid Hugging Face model ID, such as Wan-AI/Wan2.2-I2V-A14B." }
        require(imageBytes.isNotEmpty() && imageBytes.size <= MAX_IMAGE_BYTES) { "Choose an image no larger than 12 MB after preparation." }
        require(prompt.isNotBlank() && prompt.length <= MAX_PROMPT_LENGTH) { "Enter a motion prompt between 1 and 2000 characters." }
        require(negativePrompt.length <= MAX_NEGATIVE_PROMPT_LENGTH) { "Negative prompt must be 1000 characters or fewer." }
        require(numFrames in 17..81) { "Choose between 17 and 81 frames." }
        require(steps in 10..40) { "Choose between 10 and 40 inference steps." }
        require(guidanceScale.isFinite() && guidanceScale in 1f..12f) { "Guidance scale must be between 1 and 12." }

        val providerModelId = resolveFalModelId(token, modelId)
        val base64 = android.util.Base64.encodeToString(imageBytes, android.util.Base64.NO_WRAP)
        val parameters = JSONObject()
            .put("image_url", "data:image/jpeg;base64,$base64")
            .put("prompt", prompt.trim())
            .put("num_frames", numFrames)
            .put("num_inference_steps", steps)
            .put("guidance_scale", guidanceScale.toDouble())
        if (negativePrompt.isNotBlank()) parameters.put("negative_prompt", negativePrompt.trim())
        if (seed != null && seed >= 0) parameters.put("seed", seed)

        val submitUrl = "https://router.huggingface.co/fal-ai/${providerModelId.trimStart('/')}?_subdomain=queue".toHttpUrl()
        val submit = Request.Builder()
            .url(submitUrl)
            .header("Authorization", "Bearer $token")
            .header("Accept", "application/json")
            .post(parameters.toString().toRequestBody(JSON_MEDIA_TYPE))
            .build()
        val queued = try {
            executeCancellable(httpClient.newCall(submit)) { response ->
                if (response.code == 401 || response.code == 403) throw IOException("Hugging Face rejected the token or it lacks Inference Providers permission.")
                if (response.code == 402) throw IOException("The Fal video provider requires available Inference Providers credits or billing.")
                if (response.code == 404) throw IOException("This model is not currently available through Fal image-to-video inference.")
                if (response.code == 429) throw IOException("The video provider is rate-limited. Try again later.")
                if (!response.isSuccessful) throw IOException("Hugging Face could not queue this video request (HTTP ${response.code}).")
                JSONObject(readBounded(response.body?.byteStream() ?: throw IOException("The provider returned an empty queue response."), MAX_JSON_BYTES).toString(Charsets.UTF_8))
            }
        } catch (error: SocketTimeoutException) {
            throw IOException("Timed out while submitting the image-to-video request.", error)
        }
        val requestId = queued.optString("request_id").takeIf(String::isNotBlank)
            ?: throw IOException("The provider did not return a video request ID.")
        val responseUrl = queued.optString("response_url").takeIf(String::isNotBlank)
            ?: throw IOException("The provider did not return a queue response URL.")
        val responsePath = providerResponsePath(responseUrl)
        val routerBase = "https://router.huggingface.co/fal-ai"
        // The HF router uses the queue subdomain for both status and result retrieval.
        val statusUrl = (routerBase + responsePath.trimEnd('/') + "/status?_subdomain=queue").toHttpUrl()
        val resultUrl = (routerBase + responsePath + "?_subdomain=queue").toHttpUrl()
        val deadline = System.nanoTime() + VIDEO_TIMEOUT_NANOS
        var completed = false
        while (!completed) {
            if (System.nanoTime() >= deadline) throw IOException("Image-to-video generation timed out. Try a shorter prompt or another available model.")
            delay(POLL_INTERVAL_MS)
            val statusRequest = Request.Builder().url(statusUrl).header("Authorization", "Bearer $token").get().build()
            val status = executeCancellable(httpClient.newCall(statusRequest)) { response ->
                if (response.code == 401 || response.code == 403) throw IOException("Hugging Face authorization expired while waiting for the video.")
                if (!response.isSuccessful) throw IOException("The video provider status check failed (HTTP ${response.code}).")
                JSONObject(readBounded(response.body?.byteStream() ?: throw IOException("The provider returned an empty status response."), MAX_JSON_BYTES).toString(Charsets.UTF_8))
            }
            when (status.optString("status").uppercase()) {
                "COMPLETED" -> completed = true
                "FAILED", "CANCELLED" -> throw IOException(status.optString("error").takeIf(String::isNotBlank) ?: "The video provider could not complete this generation.")
                "IN_QUEUE", "IN_PROGRESS", "QUEUED", "RUNNING", "" -> Unit
                else -> throw IOException("The video provider returned an unknown job state.")
            }
        }

        val resultRequest = Request.Builder().url(resultUrl).header("Authorization", "Bearer $token").get().build()
        val result = executeCancellable(httpClient.newCall(resultRequest)) { response ->
            if (!response.isSuccessful) throw IOException("The video provider could not retrieve the completed result (HTTP ${response.code}).")
            JSONObject(readBounded(response.body?.byteStream() ?: throw IOException("The provider returned an empty result response."), MAX_JSON_BYTES).toString(Charsets.UTF_8))
        }
        val videoUrl = result.optJSONObject("video")?.optString("url")?.takeIf(String::isNotBlank)
            ?: throw IOException("The provider completed the request but returned no video URL.")
        val parsedVideoUrl = runCatching { videoUrl.toHttpUrl() }.getOrElse { throw IOException("The provider returned an invalid video URL.", it) }
        require(
            parsedVideoUrl.isHttps &&
                parsedVideoUrl.host.isNotBlank() &&
                parsedVideoUrl.encodedUsername.isEmpty() &&
                parsedVideoUrl.encodedPassword.isEmpty() &&
                VideoHostRules.isAllowed(parsedVideoUrl.host, parsedVideoUrl.host),
        ) { "The provider returned an insecure or disallowed video URL." }
        val downloadClient = httpClient.newBuilder()
            .followRedirects(false)
            .followSslRedirects(false)
            .build()
        outputFile.parentFile?.mkdirs()
        outputFile.delete()
        try {
            var currentUrl = parsedVideoUrl
            var redirects = 0
            val seenUrls = mutableSetOf(currentUrl.toString())
            while (true) {
                val request = Request.Builder()
                    .url(currentUrl)
                    .header("Accept", "video/mp4, application/octet-stream")
                    .get()
                    .build()
                val nextUrl: okhttp3.HttpUrl? = executeCancellable(downloadClient.newCall(request)) { response ->
                    if (response.isRedirect) {
                        val location = response.header("Location")?.takeIf(String::isNotBlank)
                            ?: throw IOException("The video redirect response did not include a target URL.")
                        val resolved = currentUrl.resolve(location)
                            ?: throw IOException("The video redirect target URL is invalid.")
                        if (!resolved.isHttps || resolved.host.isBlank()) {
                            throw IOException("Blocked insecure HTTPS-to-HTTP video redirect.")
                        }
                        if (resolved.encodedUsername.isNotEmpty() || resolved.encodedPassword.isNotEmpty()) {
                            throw IOException("Blocked video redirect containing URL credentials.")
                        }
                        if (!VideoHostRules.isAllowed(parsedVideoUrl.host, resolved.host)) {
                            throw IOException("Blocked video redirect to an unapproved host.")
                        }
                        if (++redirects > MAX_REDIRECTS) {
                            throw IOException("The video download exceeded the maximum number of redirects.")
                        }
                        if (!seenUrls.add(resolved.toString())) {
                            throw IOException("Detected a redirect loop while downloading the generated video.")
                        }
                        return@executeCancellable resolved
                    }
                if (!response.isSuccessful) throw IOException("The generated video could not be downloaded (HTTP ${response.code}).")
                val contentType = response.header("Content-Type").orEmpty().substringBefore(';').trim().lowercase()
                if (contentType.isNotBlank() && contentType != "video/mp4" && contentType != "application/octet-stream") {
                    throw IOException("The provider returned an unsupported video format: $contentType.")
                }
                val input = response.body?.byteStream() ?: throw IOException("The provider returned an empty video response.")
                input.use { source ->
                    outputFile.outputStream().buffered().use { destination ->
                        val buffer = ByteArray(64 * 1024)
                        var total = 0L
                        while (true) {
                            val count = source.read(buffer)
                            if (count < 0) break
                            total += count
                            if (total > MAX_VIDEO_BYTES) throw IOException("The generated video exceeds Aura's 350 MB limit.")
                            destination.write(buffer, 0, count)
                        }
                    }
                }
                if (outputFile.length() < 12L) throw IOException("The provider returned an incomplete video.")
                val header = ByteArray(12)
                FileInputStream(outputFile).use { inputStream ->
                    var offset = 0
                    while (offset < header.size) {
                        val read = inputStream.read(header, offset, header.size - offset)
                        if (read < 0) break
                        offset += read
                    }
                }
                if (!GeneratedVideoRules.isMp4(header)) throw IOException("The provider response is not a valid MP4 video (missing the ftyp file type box).")
                null
            }
            if (nextUrl == null) break
            currentUrl = nextUrl
            }
            outputFile
        } catch (error: Throwable) {
            outputFile.delete()
            throw error
        }
    }

    private suspend fun resolveFalModelId(token: String, modelId: String): String {
        val url = "https://huggingface.co/api/models/${modelId.trim().split('/').joinToString("/")}?expand%5B%5D=inferenceProviderMapping".toHttpUrl()
        val request = Request.Builder().url(url).header("Authorization", "Bearer $token").header("Accept", "application/json").get().build()
        val response = executeCancellable(httpClient.newCall(request)) { result ->
            if (result.code == 404) throw IOException("The Hugging Face model ID was not found.")
            if (!result.isSuccessful) throw IOException("Aura couldn't check which provider serves this image-to-video model (HTTP ${result.code}).")
            JSONObject(readBounded(result.body?.byteStream() ?: throw IOException("The Hub returned an empty model-mapping response."), MAX_JSON_BYTES).toString(Charsets.UTF_8))
        }
        val mapping = response.optJSONObject("inferenceProviderMapping")?.optJSONObject("fal-ai")
            ?: throw IOException("This model has no Fal image-to-video provider mapping. Choose a model that lists Fal under Inference Providers.")
        if (mapping.optString("task").lowercase() != "image-to-video") {
            throw IOException("Fal does not expose this model for image-to-video generation.")
        }
        if (mapping.optString("status").lowercase() != "live") {
            throw IOException("Fal is not currently serving this model. Check its provider availability on Hugging Face.")
        }
        val providerModelId = mapping.optString("providerId").takeIf(String::isNotBlank)
            ?: throw IOException("Hugging Face did not return the provider model ID for this model.")
        require(providerModelId.matches(PROVIDER_MODEL_PATTERN)) { "Hugging Face returned an invalid provider model mapping." }
        return providerModelId
    }

    private fun providerResponsePath(responseUrl: String): String {
        val parsed = responseUrl.toHttpUrlOrNullCompat()
            ?: throw IOException("The provider returned an invalid queue response URL.")
        require(parsed.isHttps && parsed.host == ROUTER_HOST) {
            "The provider returned an unexpected queue host. Aura only follows Hugging Face router links."
        }
        val path = parsed.encodedPath
        val normalized = if (path.startsWith("/fal-ai/")) path.removePrefix("/fal-ai") else path
        require(
            normalized.startsWith('/') && !normalized.contains("..") &&
                normalized.contains("/requests/"),
        ) { "The provider returned an invalid queue response path." }
        return normalized
    }

    private fun readBounded(input: java.io.InputStream, maxBytes: Int): ByteArray = input.use { source ->
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(64 * 1024)
        var total = 0
        while (true) {
            val count = source.read(buffer)
            if (count < 0) break
            total += count
            if (total > maxBytes) throw IOException("The video provider response exceeds Aura's size limit.")
            output.write(buffer, 0, count)
        }
        output.toByteArray()
    }

    private fun String.toHttpUrlOrNullCompat() = runCatching { toHttpUrl() }.getOrNull()

    private companion object {
        val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
        val VIDEO_TIMEOUT_NANOS = TimeUnit.MINUTES.toNanos(18)
        const val POLL_INTERVAL_MS = 1_000L
        const val MAX_REDIRECTS = 5
        const val MAX_IMAGE_BYTES = 12 * 1024 * 1024
        const val MAX_VIDEO_BYTES = 350 * 1024 * 1024
        const val MAX_JSON_BYTES = 1 * 1024 * 1024
        const val MAX_PROMPT_LENGTH = 2_000
        const val MAX_NEGATIVE_PROMPT_LENGTH = 1_000
        const val ROUTER_HOST = "router.huggingface.co"
        val MODEL_ID_PATTERN = Regex("^[A-Za-z0-9_.-]{1,80}/[A-Za-z0-9_.-]{1,120}$")
        val PROVIDER_MODEL_PATTERN = Regex("^[A-Za-z0-9_.-]+(/[A-Za-z0-9_.-]+){1,3}$")
    }
}


/** Lightweight container validation applied before generated bytes are published to MediaStore. */
internal object GeneratedVideoRules {
    fun isMp4(bytes: ByteArray): Boolean =
        bytes.size >= 12 && bytes[4] == 'f'.code.toByte() && bytes[5] == 't'.code.toByte() &&
            bytes[6] == 'y'.code.toByte() && bytes[7] == 'p'.code.toByte()
}


/** Explicit provider boundary for result URLs and every redirect in the generated-video path. */
internal object VideoHostRules {
    private val exactHosts = setOf("router.huggingface.co", "huggingface.co", "fal.media")
    private val trustedSuffixes = setOf(".huggingface.co", ".hf.co", ".fal.media")

    fun isAllowed(initialHost: String, targetHost: String): Boolean =
        isTrustedProviderHost(initialHost) && isTrustedProviderHost(targetHost)

    private fun isTrustedProviderHost(host: String): Boolean {
        val normalized = host.lowercase()
        return normalized in exactHosts || trustedSuffixes.any(normalized::endsWith)
    }
}
