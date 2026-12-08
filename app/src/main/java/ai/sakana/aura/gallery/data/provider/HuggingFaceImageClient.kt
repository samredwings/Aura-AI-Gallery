package ai.sakana.aura.gallery.data.provider

import android.graphics.BitmapFactory
import ai.sakana.aura.gallery.domain.provider.HuggingFaceImageRules
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

data class GeneratedImagePayload(
    val bytes: ByteArray,
    val mimeType: String,
    val width: Int,
    val height: Int,
)

internal class HuggingFaceProviderException(message: String, val statusCode: Int) : IOException(message)

/**
 * Direct adapter for the documented Hugging Face Inference Provider `hf-inference` task route.
 * This first iteration is text-to-image only; it never uploads a source photo or mask.
 */
@Singleton
class HuggingFaceImageClient @Inject constructor(
    private val httpClient: OkHttpClient,
) {
    suspend fun generate(
        token: String,
        modelId: String,
        prompt: String,
        negativePrompt: String,
        width: Int,
        height: Int,
        steps: Int,
        guidanceScale: Float,
        seed: Long?,
    ): GeneratedImagePayload = suspendCancellableCoroutine { continuation ->
        val validation = HuggingFaceImageRules.validate(
            modelId, prompt, negativePrompt, width, height, steps, guidanceScale,
        )
        if (validation != null || !HuggingFaceImageRules.isValidToken(token)) {
            continuation.resumeWithException(IllegalArgumentException(validation ?: "A valid Hugging Face token is required."))
            return@suspendCancellableCoroutine
        }

        val url = try {
            "https://router.huggingface.co".toHttpUrl().newBuilder()
                .addPathSegments("hf-inference/models/${modelId.trim()}")
                .build()
        } catch (_: IllegalArgumentException) {
            continuation.resumeWithException(IllegalArgumentException("The Hugging Face model ID is invalid."))
            return@suspendCancellableCoroutine
        }

        val parameters = JSONObject()
            .put("num_inference_steps", steps)
            .put("guidance_scale", guidanceScale.toDouble())
            .put("width", width)
            .put("height", height)
        if (negativePrompt.isNotBlank()) parameters.put("negative_prompt", negativePrompt.trim())
        if (seed != null && seed >= 0L) parameters.put("seed", seed)

        val body = JSONObject()
            .put("inputs", prompt.trim())
            .put("parameters", parameters)
            .toString()
            .toRequestBody(JSON_MEDIA_TYPE)

        val request = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $token")
            .header("Accept", "image/png, image/jpeg, image/webp")
            .post(body)
            .build()
        val call = httpClient.newCall(request)

        continuation.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, error: IOException) {
                if (continuation.isActive) {
                    continuation.resumeWithException(
                        IOException("Hugging Face request failed. Check your connection and provider availability."),
                    )
                }
            }

            override fun onResponse(call: Call, response: Response) {
                val result = runCatching { response.use(::readImageResponse) }
                result.fold(
                    onSuccess = { payload -> if (continuation.isActive) continuation.resume(payload) },
                    onFailure = { error -> if (continuation.isActive) continuation.resumeWithException(error) },
                )
            }
        })
    }

    private fun readImageResponse(response: Response): GeneratedImagePayload {
        val responseBody = response.body
        if (!response.isSuccessful) {
            val friendly = when (response.code) {
                400 -> "The model rejected this generation request. Check its supported parameters and model ID."
                401, 403 -> "Hugging Face rejected the token or it lacks Inference Providers permission."
                402 -> "The selected inference provider requires credits or billing."
                404 -> "This model is not available through the selected Hugging Face Inference provider."
                429 -> "Hugging Face rate limit reached. Try again later."
                503 -> "The model is loading or temporarily unavailable. Try again shortly."
                else -> "Hugging Face image generation failed (HTTP ${response.code})."
            }
            // Never echo arbitrary response text; provider errors may contain user input or secrets.
            throw HuggingFaceProviderException(friendly, response.code)
        }
        val body = requireNotNull(responseBody) { "Hugging Face returned an empty response." }
        val mimeType = body.contentType()?.toString()?.substringBefore(';')?.lowercase()
        require(HuggingFaceImageRules.isSupportedImageMimeType(mimeType)) {
            "Hugging Face returned an unsupported content type. Expected PNG, JPEG or WebP image bytes."
        }
        val bytes = body.byteStream().use { input ->
            val output = ByteArrayOutputStream()
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            var total = 0
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                total += count
                require(total <= MAX_IMAGE_BYTES) { "Generated image exceeds Aura's 20 MB output limit." }
                output.write(buffer, 0, count)
            }
            output.toByteArray()
        }
        require(bytes.isNotEmpty()) { "Hugging Face returned an empty image." }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        require(bounds.outWidth in 1..4096 && bounds.outHeight in 1..4096 &&
            bounds.outWidth.toLong() * bounds.outHeight <= MAX_IMAGE_PIXELS
        ) { "Generated image dimensions exceed Aura's safe decode limits." }
        return GeneratedImagePayload(bytes, requireNotNull(mimeType), bounds.outWidth, bounds.outHeight)
    }

    private companion object {
        val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
        const val MAX_IMAGE_BYTES = 20 * 1024 * 1024
        const val MAX_IMAGE_PIXELS = 16_777_216L
    }
}
