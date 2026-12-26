package ai.sakana.aura.gallery.data.provider

import android.graphics.BitmapFactory
import ai.sakana.aura.gallery.data.agent.executeCancellable
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.Base64
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/** A narrowly pinned adapter for the public CLIPSeg Space. It only proposes a mask, never edits pixels. */
@Singleton
class HuggingFaceClipSegClient private constructor(
    private val client: OkHttpClient,
    private val tokenProvider: () -> String?,
    @Suppress("UNUSED_PARAMETER") testableConstructor: Unit,
) {
    @Inject
    constructor(client: OkHttpClient, credentialStore: HuggingFaceCredentialStore) :
        this(client, credentialStore::token, Unit)

    internal constructor(client: OkHttpClient, tokenProvider: () -> String?) :
        this(client, tokenProvider, Unit)
    suspend fun createMask(
        imageBytes: ByteArray,
        prompt: String,
        expectedWidth: Int,
        expectedHeight: Int,
    ): ByteArray {
        require(imageBytes.isNotEmpty() && imageBytes.size <= MAX_INPUT_BYTES) {
            "The photo is too large to prepare for region detection."
        }
        require(expectedWidth in 1..MAX_IMAGE_EDGE && expectedHeight in 1..MAX_IMAGE_EDGE) {
            "The region preview dimensions are outside the supported range."
        }
        val target = prompt.trim()
        require(target.isNotBlank() && target.length <= MAX_PROMPT_LENGTH && target.none { it.code < 0x20 }) {
            "Enter a short description of the region to find, such as 'the dress'."
        }

        // Hugging Face's Spaces gateway consumes X-HF-Authorization before the request reaches
        // the Space. This uses the user's encrypted token/quota without exposing it to app code.
        val hfToken = tokenProvider()?.takeIf(String::isNotBlank)
        val dataUrl = "data:image/jpeg;base64," + Base64.getEncoder().encodeToString(imageBytes)
        val imageData = JSONObject()
            .put("path", JSONObject.NULL)
            .put("url", dataUrl)
            .put("size", imageBytes.size)
            .put("orig_name", "aura-region-preview.jpg")
            .put("mime_type", "image/jpeg")
            .put("is_stream", false)
            .put("meta", JSONObject().put("_type", "gradio.FileData"))
        val requestJson = JSONObject().put(
            "data",
            JSONArray().put(imageData).put(target).put(DEFAULT_THRESHOLD).put(DEFAULT_ALPHA).put(false),
        )

        val callClient = client.newBuilder()
            .callTimeout(QUEUE_TIMEOUT_SECONDS.toLong(), TimeUnit.SECONDS)
            .readTimeout(QUEUE_TIMEOUT_SECONDS.toLong(), TimeUnit.SECONDS)
            .build()
        val queueRequest = authorizedRequest("$SPACE_ORIGIN/gradio_api/call/process_image", hfToken)
            .header("Accept", "application/json")
            .post(requestJson.toString().toRequestBody(JSON_MEDIA_TYPE))
            .build()
        val eventId = executeCancellable(callClient.newCall(queueRequest), ::readEventIdResponse)

        val eventRequest = authorizedRequest("$SPACE_ORIGIN/gradio_api/call/process_image/$eventId", hfToken)
            .header("Accept", "text/event-stream")
            .get()
            .build()
        val maskUrl = executeCancellable(callClient.newCall(eventRequest), ::readEventStreamResponse)

        val maskRequest = authorizedRequest(maskUrl, hfToken)
            .header("Accept", "image/png, image/jpeg, image/webp")
            .get()
            .build()
        val bytes = executeCancellable(callClient.newCall(maskRequest), ::readMaskResponse)
        validateMaskDimensions(bytes, expectedWidth, expectedHeight)
        return bytes
    }

    private fun authorizedRequest(url: String, hfToken: String?): Request.Builder =
        Request.Builder().url(url).apply {
            hfToken?.let { header("X-HF-Authorization", "Bearer $it") }
        }

    private fun readEventIdResponse(response: Response): String {
        if (!response.isSuccessful) throw providerFailure(response.code)
        val body = response.body ?: throw IOException("CLIPSeg returned an empty queue response.")
        val bytes = body.use { readBounded(it.byteStream(), MAX_EVENT_BYTES) }
        return ClipSegGradioResponseParser.parseEventId(bytes.toString(Charsets.UTF_8))
    }

    private fun readEventStreamResponse(response: Response): String {
        if (!response.isSuccessful) throw providerFailure(response.code)
        val body = response.body ?: throw IOException("CLIPSeg returned an empty progress stream.")
        val bytes = body.use { readBounded(it.byteStream(), MAX_EVENT_BYTES) }
        return ClipSegGradioResponseParser.parseMaskUrl(bytes.toString(Charsets.UTF_8))
    }

    private fun readMaskResponse(response: Response): ByteArray {
        if (!response.isSuccessful) throw providerFailure(response.code)
        val body = response.body ?: throw IOException("CLIPSeg returned an empty mask file.")
        val mimeType = body.contentType()?.type?.lowercase() to body.contentType()?.subtype?.lowercase()
        if (mimeType.first != "image" || mimeType.second !in SUPPORTED_IMAGE_SUBTYPES) {
            throw IOException("CLIPSeg returned an unsupported mask format.")
        }
        return body.use { readBounded(it.byteStream(), MAX_MASK_BYTES) }.also {
            if (it.isEmpty()) throw IOException("CLIPSeg returned an empty mask image.")
        }
    }

    private fun validateMaskDimensions(bytes: ByteArray, width: Int, height: Int) {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth != width || bounds.outHeight != height) {
            throw IOException("CLIPSeg returned a mask with unexpected dimensions. The image was not edited.")
        }
    }

    private fun readBounded(input: java.io.InputStream, maxBytes: Int): ByteArray {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        var total = 0
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            total += count
            if (total > maxBytes) throw IOException("CLIPSeg response exceeded Aura's safe file limit.")
            output.write(buffer, 0, count)
        }
        return output.toByteArray()
    }

    private fun providerFailure(statusCode: Int): IOException = when (statusCode) {
        401, 403 -> IOException("CLIPSeg rejected the request. The Space may require authentication.")
        429 -> IOException("CLIPSeg is rate-limited. Try again later.")
        503 -> IOException("CLIPSeg is loading or temporarily unavailable. Try again shortly.")
        else -> IOException("CLIPSeg could not create a region mask (HTTP $statusCode).")
    }

    private companion object {
        const val SPACE_ORIGIN = "https://taesiri-clipseg.hf.space"
        const val DEFAULT_THRESHOLD = 0.4
        const val DEFAULT_ALPHA = 0.5
        const val MAX_INPUT_BYTES = 8 * 1024 * 1024
        const val MAX_MASK_BYTES = 8 * 1024 * 1024
        const val MAX_EVENT_BYTES = 2 * 1024 * 1024
        const val MAX_IMAGE_EDGE = 2048
        const val MAX_PROMPT_LENGTH = 120
        const val QUEUE_TIMEOUT_SECONDS = 240
        val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
        val SUPPORTED_IMAGE_SUBTYPES = setOf("png", "jpeg", "jpg", "webp")
    }
}
