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
                    contentType != "