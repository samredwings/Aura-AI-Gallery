package ai.sakana.aura.gallery.data.provider

import android.graphics.BitmapFactory
import ai.sakana.aura.gallery.data.agent.executeCancellable
import ai.sakana.aura.gallery.domain.provider.HuggingFaceImageRules
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

internal data class HuggingFaceSpaceTarget(
    val spaceId: String,
    val baseUrl: String,
    val host: String,
    val expectedRevision: String,
    val requiresReferenceImage: Boolean,
    val maxPromptChars: Int,
)

internal object HuggingFaceSpaceTargets {
    val QWEN_FLUX = HuggingFaceSpaceTarget(
        spaceId = "AST-1320/Qwen-2511-Plus-Flux.2-klein-BF16",
        baseUrl = "https://ast-1320-qwen-2511-plus-flux-2-klein-bf16.hf.space",
        host = "ast-1320-qwen-2511-plus-flux-2-klein-bf16.hf.space",
        expectedRevision = "22aafb5a91b1bb4e880fe989c791744942604873",
        requiresReferenceImage = true,
        maxPromptChars = 2_000,
    )
    val NOCT_Q = HuggingFaceSpaceTarget(
        spaceId = "reeky/noct-q-uncensored-demo",
        baseUrl = "https://reeky-noct-q-uncensored-demo.hf.space",
        host = "reeky-noct-q-uncensored-demo.hf.space",
        expectedRevision = "89a6f0e118d901b93176f4db39b36045efe8210f",
        requiresReferenceImage = false,
        maxPromptChars = 4_000,
    )
}

/**
 * Direct Gradio client for the two reviewed Hugging Face Spaces.
 *
 * The Hub SHA is pinned per Space. Before any photo upload, Aura verifies that pin and
 * cross-checks the live Gradio dependency order against the reviewed Space-specific contract.
 */
@Singleton
class HuggingFaceSpaceImageEditClient @Inject constructor(
    private val httpClient: OkHttpClient,
) {
    private val safeClient by lazy(LazyThreadSafetyMode.NONE) {
        httpClient.newBuilder()
            .followRedirects(false)
            .followSslRedirects(false)
            .build()
    }

    suspend fun edit(
        token: String,
        imageBytes: ByteArray,
        prompt: String,
        adultConsentConfirmed: Boolean,
        onStatus: (String) -> Unit = {},
    ): GeneratedImagePayload {
        require(adultConsentConfirmed) {
            "Confirm that you are 18+ and that uploaded images contain only consenting adults."
        }
        return runSpace(
            target = HuggingFaceSpaceTargets.QWEN_FLUX,
            token = token,
            referenceBytes = imageBytes,
            prompt = prompt,
            overrides = mapOf("consent" to true),
            onStatus = onStatus,
        )
    }

    suspend fun generateNoctQ(
        token: String,
        referenceBytes: ByteArray?,
        prompt: String,
        steps: Int,
        width: Int,
        height: Int,
        onStatus: (String) -> Unit = {},
    ): GeneratedImagePayload {
        require(steps in 10..50) { "Noct-Q supports 10–50 inference steps." }
        require(width in 512..1536 && height in 512..1536) {
            "Noct-Q width and height must each be between 512 and 1,536 pixels."
        }
        return runSpace(
            target = HuggingFaceSpaceTargets.NOCT_Q,
            token = token,
            referenceBytes = referenceBytes,
            prompt = prompt,
            overrides = mapOf(
                "steps" to steps,
                "seed" to 0,
                "width" to width,
                "height" to height,
            ),
            onStatus = onStatus,
        )
    }

    private suspend fun runSpace(
        target: HuggingFaceSpaceTarget,
        token: String,
        referenceBytes: ByteArray?,
        prompt: String,
        overrides: Map<String, Any>,
        onStatus: (String) -> Unit,
    ): GeneratedImagePayload = withContext(Dispatchers.IO) {
        require(HuggingFaceImageRules.isValidToken(token)) {
            "Save a valid Hugging Face access token before using this Space."
        }
        require(prompt.isNotBlank() && prompt.length <= target.maxPromptChars) {
            "Prompt must contain 1–" + target.maxPromptChars + " characters."
        }
        if (target.requiresReferenceImage) {
            require(referenceBytes != null) { "Choose a source photo before starting this edit." }
        }
        referenceBytes?.let {
            require(it.isNotEmpty() && it.size <= MAX_UPLOAD_BYTES) {
                "The prepared source photo must be between 1 byte and 12 MB."
            }
        }

        onStatus("Checking " + target.spaceId + " API compatibility…")
        val contract = loadContract(target, token)
        val uploadedPath = referenceBytes?.let { bytes ->
            onStatus("Uploading the selected photo to " + target.spaceId + "…")
            uploadImage(target, token, bytes)
        }
        val arguments = buildArguments(contract, uploadedPath, prompt.trim(), overrides)
        onStatus("Submitting the request to " + target.spaceId + "…")
        val eventId = submit(target, token, contract.endpoint, arguments)
        onStatus("Waiting for " + target.spaceId + " to finish…")
        val completedData = poll(target, token, contract.endpoint, eventId)
        val resultUrl = extractResultUrl(target, completedData, contract.imageOutputIndexes)
        onStatus("Downloading and validating the returned image…")
        downloadImage(target, token, resultUrl)
    }

    private suspend fun loadContract(
        target: HuggingFaceSpaceTarget,
        token: String,
    ): SpaceEndpointContract {
        verifyPinnedRevision(target)
        val config = fetchSpaceJson(target, token, "config", "Space configuration")
        if (target == HuggingFaceSpaceTargets.QWEN_FLUX) {
            return HuggingFaceSpaceContract.fromQwenConfig(config, target.spaceId)
        }

        val info = fetchSpaceJson(target, token, "gradio_api/info", "API schema")
        val contract = HuggingFaceSpaceContract.fromInfo(info)
        HuggingFaceSpaceContract.validateConfig(config, target.spaceId, contract)
        return contract
    }

    private suspend fun verifyPinnedRevision(target: HuggingFaceSpaceTarget) {
        val hubUrl = ("https://huggingface.co/api/spaces/${target.spaceId}")
            .toHttpUrl()
            .newBuilder()
            .addQueryParameter("expand[]", "sha")
            .build()
        val request = Request.Builder()
            .url(hubUrl)
            .header("Accept", "application/json")
            .get()
            .build()
        val metadata = executeCancellable(safeClient.newCall(request).withTimeout(API_TIMEOUT_MS)) { response ->
            requireSuccessful(response, "Hub revision check")
            JSONObject(readBounded(
                response.body?.byteStream() ?: throw IOException("Hugging Face Hub returned empty Space metadata."),
                MAX_JSON_BYTES,
            ).toString(Charsets.UTF_8))
        }
        val returnedId = metadata.optString("id")
        val actualRevision = metadata.optString("sha")
        if (returnedId != target.spaceId || actualRevision != target.expectedRevision) {
            throw IOException(
                "The Hugging Face Space source changed. Expected ${target.spaceId} at revision ${target.expectedRevision}, " +
                    "but Hub returned ${returnedId.ifBlank { "an unknown Space" }} at ${actualRevision.ifBlank { "an unknown revision" }}. " +
                    "Aura stopped before uploading your photo. Review the new Space source and model terms before updating the pin."
            )
        }
    }

    private suspend fun fetchSpaceJson(
        target: HuggingFaceSpaceTarget,
        token: String,
        path: String,
        operation: String,
    ): JSONObject {
        val request = Request.Builder()
            .url(spaceUrl(target, path))
            .header("X-HF-Authorization", authorizationHeader(target, token))
            .header("Accept", "application/json")
            .get()
            .build()
        return executeCancellable(safeClient.newCall(request).withTimeout(API_TIMEOUT_MS)) { response ->
            requireSuccessful(response, operation)
            JSONObject(readBounded(
                response.body?.byteStream() ?: throw IOException("The Space returned an empty ${operation.lowercase()}."),
                MAX_JSON_BYTES,
            ).toString(Charsets.UTF_8))
        }
    }

    private suspend fun uploadImage(
        target: HuggingFaceSpaceTarget,
        token: String,
        imageBytes: ByteArray,
    ): String {
        val body = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart(
                "files",
                "aura-source.jpg",
                imageBytes.toRequestBody("image/jpeg".toMediaType()),
            )
            .build()
        val request = Request.Builder()
            .url(spaceUrl(target, "gradio_api/upload"))
            .header("X-HF-Authorization", authorizationHeader(target, token))
            .header("Accept", "application/json")
            .post(body)
            .build()
        val response = executeCancellable(safeClient.newCall(request).withTimeout(API_TIMEOUT_MS)) { result ->
            requireSuccessful(result, "photo upload")
            JSONArray(readBounded(
                result.body?.byteStream() ?: throw IOException("The Space returned an empty upload response."),
                MAX_JSON_BYTES,
            ).toString(Charsets.UTF_8))
        }
        val path = response.optString(0).takeIf(String::isNotBlank)
            ?: throw IOException("Hugging Face did not return an uploaded photo path.")
        require(path.startsWith("/") && !path.contains('\n') && !path.contains('\r')) {
            "Hugging Face returned an invalid upload reference."
        }
        return path
    }

    private fun buildArguments(
        contract: SpaceEndpointContract,
        uploadedPath: String?,
        prompt: String,
        overrides: Map<String, Any>,
    ): JSONArray {
        val fileData = uploadedPath?.let {
            JSONObject()
                .put("path", it)
                .put("url", JSONObject.NULL)
                .put("orig_name", "aura-source.jpg")
                .put("size", JSONObject.NULL)
                .put("mime_type", "image/jpeg")
                .put("is_stream", false)
                .put("meta", JSONObject().put("_type", "gradio.FileData"))
        }
        var imageAssigned = false
        return JSONArray().apply {
            contract.parameters.forEach { parameter ->
                val value = when (parameter.kind) {
                    SpaceParameterKind.IMAGE -> {
                        if (!imageAssigned && fileData != null) {
                            imageAssigned = true
                            fileData
                        } else {
                            if (!parameter.hasDefault) {
                                throw IOException("The ${parameter.name} input requires a reference photo.")
                            }
                            parameter.defaultValue ?: JSONObject.NULL
                        }
                    }
                    SpaceParameterKind.PROMPT -> prompt
                    SpaceParameterKind.DEFAULT -> overrides[parameter.name]
                        ?: parameter.defaultValue
                        ?: JSONObject.NULL
                }
                put(value)
            }
        }
    }

    private suspend fun submit(
        target: HuggingFaceSpaceTarget,
        token: String,
        endpoint: String,
        arguments: JSONArray,
    ): String {
        val requestBody = JSONObject().put("data", arguments).toString()
        val request = Request.Builder()
            .url(spaceUrl(target, "gradio_api/call/$endpoint"))
            .header("X-HF-Authorization", authorizationHeader(target, token))
            .header("Accept", "application/json")
            .post(requestBody.toRequestBody(JSON_MEDIA_TYPE))
            .build()
        val response = executeCancellable(safeClient.newCall(request).withTimeout(JOB_TIMEOUT_MS)) { result ->
            requireSuccessful(result, "edit request")
            JSONObject(readBounded(
                result.body?.byteStream() ?: throw IOException("The Space returned an empty job response."),
                MAX_JSON_BYTES,
            ).toString(Charsets.UTF_8))
        }
        val eventId = response.optString("event_id").takeIf(String::isNotBlank)
            ?: throw IOException("Hugging Face did not return an edit job ID.")
        require(eventId.matches(EVENT_ID_PATTERN)) {
            "Hugging Face returned an invalid edit job ID."
        }
        return eventId
    }

    private suspend fun poll(
        target: HuggingFaceSpaceTarget,
        token: String,
        endpoint: String,
        eventId: String,
    ): String {
        val request = Request.Builder()
            .url(spaceUrl(target, "gradio_api/call/$endpoint/$eventId"))
            .header("X-HF-Authorization", authorizationHeader(target, token))
            .header("Accept", "text/event-stream")
            .get()
            .build()
        return executeCancellable(safeClient.newCall(request).withTimeout(JOB_TIMEOUT_MS)) { response ->
            requireSuccessful(response, "edit result")
            val stream = response.body?.byteStream()
                ?: throw IOException("The Space returned an empty edit event stream.")
            readCompletionEvent(stream)
        }
    }

    private fun extractResultUrl(
        target: HuggingFaceSpaceTarget,
        completedData: String,
        imageOutputIndexes: List<Int>,
    ): String {
        val root: Any = when (completedData.trim().firstOrNull()) {
            '[' -> JSONArray(completedData)
            '{' -> JSONObject(completedData)
            else -> throw IOException("The Space returned an unreadable edit result.")
        }

        val candidate = if (root is JSONArray) {
            imageOutputIndexes.firstNotNullOfOrNull { index ->
                if (index in 0 until root.length()) findFileReference(root.opt(index)) else null
            }
        } else {
            findFileReference(root)
        } ?: throw IOException("The Space completed the edit but did not return an image file.")

        val rawUrl = candidate.optString("url").takeIf(String::isNotBlank)
        val rawPath = candidate.optString("path").takeIf(String::isNotBlank)
        val url = when {
            rawUrl != null -> resolveSpaceFileUrl(target, rawUrl)
            rawPath != null -> resolveSpaceFileUrl(target, "gradio_api/file=$rawPath")
            else -> throw IOException("The Space returned an image without a downloadable file reference.")
        }
        require(HuggingFaceSpaceContract.isTrustedResultUrl(url.toString(), target.host)) {
            "Blocked the Space result because its download URL was outside the configured Hugging Face Space."
        }
        return url.toString()
    }

    private suspend fun downloadImage(
        target: HuggingFaceSpaceTarget,
        token: String,
        resultUrl: String,
    ): GeneratedImagePayload {
        val request = Request.Builder()
            .url(resultUrl)
            .header("X-HF-Authorization", authorizationHeader(target, token))
            .header("Accept", "image/png, image/jpeg, image/webp")
            .get()
            .build()
        return executeCancellable(safeClient.newCall(request).withTimeout(DOWNLOAD_TIMEOUT_MS)) { response ->
            requireSuccessful(response, "edited image download")
            val body = response.body ?: throw IOException("The Space returned an empty image.")
            val mimeType = body.contentType()?.toString()?.substringBefore(';')?.lowercase()
            require(HuggingFaceImageRules.isSupportedImageMimeType(mimeType)) {
                "The Space returned an unsupported image format. Expected PNG, JPEG or WebP."
            }
            val bytes = readBounded(body.byteStream(), MAX_IMAGE_BYTES)
            if (bytes.isEmpty()) throw IOException("The Space returned an empty edited image.")
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            require(
                bounds.outWidth in 1..MAX_IMAGE_EDGE &&
                    bounds.outHeight in 1..MAX_IMAGE_EDGE &&
                    bounds.outWidth.toLong() * bounds.outHeight <= MAX_IMAGE_PIXELS
            ) {
                "The edited image dimensions exceed Aura's safe image-decoding limits."
            }
            GeneratedImagePayload(bytes, requireNotNull(mimeType), bounds.outWidth, bounds.outHeight)
        }
    }

    private fun requireSuccessful(response: Response, operation: String) {
        if (response.isSuccessful) return
        val detail = when (response.code) {
            401, 403 -> "Hugging Face denied access. Check that the saved token has read access to this Space."
            402 -> "Hugging Face requires an eligible account or available Space credits for this request."
            404 -> "The Space API route was not found. Its published Gradio API may have changed."
            413 -> "The selected photo is too large for this Space."
            429 -> "The Hugging Face Space or your ZeroGPU quota is rate-limited. Try again later."
            503 -> "The Hugging Face Space is loading or temporarily unavailable. Try again shortly."
            else -> "Hugging Face $operation failed (HTTP ${response.code})."
        }
        throw IOException(detail)
    }

    private fun readCompletionEvent(input: InputStream): String {
        val text = readBounded(input, MAX_EVENT_STREAM_BYTES).toString(Charsets.UTF_8)
        var eventName = ""
        text.lineSequence().forEach { line ->
            when {
                line.startsWith("event:") -> eventName = line.substringAfter(':').trim()
                line.startsWith("data:") -> {
                    val data = line.substringAfter(':').trim()
                    when (eventName) {
                        "error" -> throw IOException("The Hugging Face Space could not complete this edit.")
                        "complete" -> return data
                    }
                }
            }
        }
        throw IOException("The Hugging Face Space closed the job without returning a completed image.")
    }

    private fun findFileReference(value: Any?): JSONObject? = when (value) {
        is JSONObject -> {
            val url = value.optString("url").takeIf(String::isNotBlank)
            val path = value.optString("path").takeIf(String::isNotBlank)
            if (url != null || (path != null && value.optJSONObject("meta")?.optString("_type") == "gradio.FileData")) {
                value
            } else {
                val keys = value.keys()
                var found: JSONObject? = null
                while (keys.hasNext() && found == null) found = findFileReference(value.opt(keys.next()))
                found
            }
        }
        is JSONArray -> {
            var found: JSONObject? = null
            for (index in 0 until value.length()) {
                if (found != null) break
                found = findFileReference(value.opt(index))
            }
            found
        }
        is String -> when {
            value.startsWith("https://") -> JSONObject().put("url", value)
            value.startsWith("/") && !value.contains("\n") && !value.contains("\r") ->
                JSONObject()
                    .put("path", value)
                    .put("meta", JSONObject().put("_type", "gradio.FileData"))
            else -> null
        }
        else -> null
    }

    private fun resolveSpaceFileUrl(target: HuggingFaceSpaceTarget, value: String): HttpUrl {
        val base = target.baseUrl.toHttpUrl()
        val resolved = if (value.startsWith("https://") || value.startsWith("http://")) {
            runCatching { value.toHttpUrl() }.getOrElse {
                throw IOException("The Space returned an invalid result URL.", it)
            }
        } else {
            base.resolve(value) ?: throw IOException("The Space returned an invalid result path.")
        }
        require(HuggingFaceSpaceContract.isTrustedResultUrl(resolved.toString(), target.host)) {
            "The Space returned a result URL outside the configured Space host."
        }
        return resolved
    }

    private fun spaceUrl(target: HuggingFaceSpaceTarget, path: String) =
        target.baseUrl.toHttpUrl().newBuilder().addPathSegments(path).build()

    private fun okhttp3.Call.withTimeout(timeoutMs: Long): okhttp3.Call = apply {
        timeout().timeout(timeoutMs, TimeUnit.MILLISECONDS)
    }

    private fun readBounded(input: InputStream, maxBytes: Int): ByteArray {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        var total = 0
        input.use { source ->
            while (true) {
                val count = source.read(buffer)
                if (count < 0) break
                total += count
                if (total > maxBytes) throw IOException("The Hugging Face Space response exceeded Aura's size limit.")
                output.write(buffer, 0, count)
            }
        }
        return output.toByteArray()
    }

    private fun authorizationHeader(target: HuggingFaceSpaceTarget, token: String): String =
        HuggingFaceSpaceContract.authorizationHeader(target.host, token, target.host)
            ?: throw IOException("Hugging Face token is not valid for the selected Space host.")

    private companion object {
        val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
        val EVENT_ID_PATTERN = Regex("^[A-Za-z0-9_-]{1,128}$")
        const val MAX_PROMPT_LENGTH = 4_000
        const val MAX_UPLOAD_BYTES = 12 * 1024 * 1024
        const val MAX_IMAGE_BYTES = 40 * 1024 * 1024
        const val MAX_IMAGE_EDGE = 8_192
        const val MAX_IMAGE_PIXELS = 25_000_000L
        const val MAX_JSON_BYTES = 2 * 1024 * 1024
        const val MAX_EVENT_STREAM_BYTES = 2 * 1024 * 1024
        const val API_TIMEOUT_MS = 30_000L
        const val JOB_TIMEOUT_MS = 12 * 60 * 1_000L
        const val DOWNLOAD_TIMEOUT_MS = 90_000L

    }
}

internal enum class SpaceParameterKind { IMAGE, PROMPT, DEFAULT }

internal data class SpaceParameter(
    val name: String,
    val kind: SpaceParameterKind,
    val defaultValue: Any? = null,
    val hasDefault: Boolean = false,
    val componentType: String,
    val componentLabel: String = "",
)

internal data class SpaceOutput(
    val componentType: String,
    val componentLabel: String = "",
)

internal data class SpaceEndpointContract(
    val endpoint: String,
    val parameters: List<SpaceParameter>,
    val imageOutputIndexes: List<Int>,
    val outputs: List<SpaceOutput>,
    val requirePrivateEndpoint: Boolean = false,
)

internal object HuggingFaceSpaceContract {
    const val QWEN_ENDPOINT = "run_qwen_and_flux"
    const val NOCT_Q_ENDPOINT = "generate"

    private data class ExpectedInput(
        val name: String,
        val componentType: String,
        val label: String,
        val kind: SpaceParameterKind,
    )

    private val QWEN_INPUTS = listOf(
        ExpectedInput("image_1", "image", "Image 1", SpaceParameterKind.IMAGE),
        ExpectedInput("image_2", "image", "Image 2 (optional)", SpaceParameterKind.IMAGE),
        ExpectedInput("image_3", "image", "Image 3 (optional)", SpaceParameterKind.IMAGE),
        ExpectedInput("prompt", "textbox", "Prompt 🪄", SpaceParameterKind.PROMPT),
        ExpectedInput("qwen_seed", "slider", "Qwen Seed", SpaceParameterKind.DEFAULT),
        ExpectedInput("randomize_qwen_seed", "checkbox", "Randomize Qwen seed", SpaceParameterKind.DEFAULT),
        ExpectedInput("flux_seed", "slider", "FLUX seed", SpaceParameterKind.DEFAULT),
        ExpectedInput("randomize_flux_seed", "checkbox", "Randomize FLUX seed", SpaceParameterKind.DEFAULT),
        ExpectedInput("qwen_guidance", "slider", "Qwen Guidance", SpaceParameterKind.DEFAULT),
        ExpectedInput("qwen_steps", "slider", "Qwen Steps", SpaceParameterKind.DEFAULT),
        ExpectedInput("flux_guidance", "slider", "FLUX Guidance", SpaceParameterKind.DEFAULT),
        ExpectedInput("flux_steps", "slider", "FLUX Steps", SpaceParameterKind.DEFAULT),
        ExpectedInput("output_size", "radio", "Output Size", SpaceParameterKind.DEFAULT),
        ExpectedInput("target_pixels", "radio", "Target pixel (Megapixels)", SpaceParameterKind.DEFAULT),
        ExpectedInput("output_format", "radio", "Output Format", SpaceParameterKind.DEFAULT),
        ExpectedInput("duplicate_image_1", "checkbox", "Duplicate image 1", SpaceParameterKind.DEFAULT),
        ExpectedInput("run_flux", "checkbox", "Run FLUX", SpaceParameterKind.DEFAULT),
        ExpectedInput("gpu_duration", "slider", "GPU duration (seconds)", SpaceParameterKind.DEFAULT),
        ExpectedInput("generation_speed", "radio", "Generation speed", SpaceParameterKind.DEFAULT),
        ExpectedInput("width", "slider", "Width", SpaceParameterKind.DEFAULT),
        ExpectedInput("height", "slider", "Height", SpaceParameterKind.DEFAULT),
        ExpectedInput("resolution", "radio", "Resolution", SpaceParameterKind.DEFAULT),
        ExpectedInput("consent", "checkbox", "I am 18+ and will use only images of consenting adults", SpaceParameterKind.DEFAULT),
        ExpectedInput("custom_mp", "textbox", "Custom MP", SpaceParameterKind.DEFAULT),
    )
    private val QWEN_OUTPUTS = listOf(
        SpaceOutput("gallery", "Result"),
        SpaceOutput("gallery", "FLUX Result"),
        SpaceOutput("slider", "Qwen Seed"),
        SpaceOutput("slider", "FLUX seed"),
    )

    fun fromInfo(info: JSONObject): SpaceEndpointContract {
        val endpoints = info.optJSONObject("named_endpoints")
            ?: throw IOException("The Hugging Face Space did not publish named Gradio API endpoints.")
        val candidates = mutableListOf<SpaceEndpointContract>()
        val keys = endpoints.keys()
        while (keys.hasNext()) {
            val endpointKey = keys.next()
            val endpoint = endpointKey.removePrefix("/").trim('/')
            if (!isValidEndpointName(endpoint)) continue
            val definition = endpoints.optJSONObject(endpointKey) ?: continue
            val inputs = definition.optJSONArray("parameters") ?: continue
            val outputs = definition.optJSONArray("returns") ?: continue

            val imageIndexes = (0 until inputs.length()).filter { index ->
                val parameter = inputs.optJSONObject(index) ?: return@filter false
                isImageInput(
                    parameter.optString("component"),
                    parameter.optJSONObject("type")?.optString("type").orEmpty(),
                    parameter.optString("label"),
                    parameter.optString("parameter_name"),
                )
            }
            if (imageIndexes.size != 1) continue

            val textIndexes = (0 until inputs.length()).filter { index ->
                val parameter = inputs.optJSONObject(index) ?: return@filter false
                isPromptInput(
                    parameter.optString("component"),
                    parameter.optJSONObject("type")?.optString("type").orEmpty(),
                    parameter.optString("label"),
                    parameter.optString("parameter_name"),
                )
            }
            val namedPromptIndexes = textIndexes.filter { index ->
                val parameter = inputs.optJSONObject(index) ?: return@filter false
                val identity = "${parameter.optString("label")} ${parameter.optString("parameter_name")}".lowercase()
                (identity.contains("prompt") && !identity.contains("negative")) || identity.contains("instruction")
            }
            val promptIndex = when {
                namedPromptIndexes.size == 1 -> namedPromptIndexes.single()
                namedPromptIndexes.size > 1 -> null
                textIndexes.size == 1 -> textIndexes.single()
                else -> null
            } ?: continue

            val outputSchemas = mutableListOf<SpaceOutput>()
            val imageIndexesOut = mutableListOf<Int>()
            var outputSchemaValid = true
            for (index in 0 until outputs.length()) {
                val output = outputs.optJSONObject(index)
                val component = output?.optString("component").orEmpty()
                if (component.isBlank()) {
                    outputSchemaValid = false
                    break
                }
                outputSchemas += SpaceOutput(component, output.optString("label"))
                val normalized = component.lowercase()
                if (normalized == "image" || normalized == "gallery") imageIndexesOut += index
            }
            if (!outputSchemaValid || imageIndexesOut.isEmpty()) continue

            val parameters = mutableListOf<SpaceParameter>()
            var compatible = true
            for (index in 0 until inputs.length()) {
                val parameter = inputs.optJSONObject(index)
                if (parameter == null) {
                    compatible = false
                    break
                }
                val name = parameter.optString("parameter_name").takeIf(String::isNotBlank)
                val component = parameter.optString("component").takeIf(String::isNotBlank)
                if (name == null || component == null || !isValidParameterName(name)) {
                    compatible = false
                    break
                }
                val label = parameter.optString("label")
                when (index) {
                    imageIndexes.single() -> {
                        val hasDefault = parameter.optBoolean(
                            "parameter_has_default",
                            parameter.has("parameter_default"),
                        )
                        val default = if (parameter.has("parameter_default")) parameter.opt("parameter_default") else null
                        parameters += SpaceParameter(name, SpaceParameterKind.IMAGE, default, hasDefault, component, label)
                    }
                    promptIndex -> parameters += SpaceParameter(name, SpaceParameterKind.PROMPT, componentType = component, componentLabel = label)
                    else -> {
                        val hasDefault = parameter.optBoolean(
                            "parameter_has_default",
                            parameter.has("parameter_default"),
                        )
                        if (!hasDefault) {
                            compatible = false
                            break
                        }
                        val default = if (parameter.has("parameter_default")) parameter.opt("parameter_default") else JSONObject.NULL
                        parameters += SpaceParameter(name, SpaceParameterKind.DEFAULT, default, true, component, label)
                    }
                }
            }
            if (compatible) {
                candidates += SpaceEndpointContract(endpoint, parameters, imageIndexesOut, outputSchemas)
            }
        }

        return when (candidates.size) {
            1 -> candidates.single()
            0 -> throw IOException(
                "Aura could not find one unambiguous photo/prompt API returning an image. " +
                    "The Space may have changed or may require unsupported inputs."
            )
            else -> throw IOException(
                "The Space publishes multiple photo-edit APIs. Aura stopped to avoid calling the wrong endpoint."
            )
        }
    }

    fun fromQwenConfig(config: JSONObject, expectedSpaceId: String): SpaceEndpointContract {
        validateConfigIdentity(config, expectedSpaceId)
        val componentMap = componentsById(config)
        val dependency = findUniqueDependency(config, QWEN_ENDPOINT)
        if (dependency.optString("api_visibility") != "private") {
            throw IOException("The Qwen Space endpoint visibility changed. Review its API before updating Aura.")
        }
        if (!dependency.optBoolean("queue", false) || !dependency.optBoolean("backend_fn", false)) {
            throw IOException("The Qwen Space no longer exposes the expected queued backend function.")
        }
        val inputIds = dependency.optJSONArray("inputs")
            ?: throw IOException("The Qwen Space input list is missing.")
        val outputIds = dependency.optJSONArray("outputs")
            ?: throw IOException("The Qwen Space output list is missing.")
        if (inputIds.length() != QWEN_INPUTS.size || outputIds.length() != QWEN_OUTPUTS.size) {
            throw IOException("The Qwen Space input/output count changed. No photo was uploaded.")
        }

        val parameters = QWEN_INPUTS.mapIndexed { index, expected ->
            val id = inputIds.optInt(index, -1)
            val component = componentMap[id]
                ?: throw IOException("The Qwen Space input component at position ${index + 1} is missing.")
            val props = component.optJSONObject("props")
                ?: throw IOException("The Qwen Space input properties at position ${index + 1} are missing.")
            validateComponent(component, props, expected.componentType, expected.label, "input", index)
            val defaultValue = if (props.has("value")) props.opt("value") else JSONObject.NULL
            SpaceParameter(
                name = expected.name,
                kind = expected.kind,
                defaultValue = defaultValue,
                hasDefault = true,
                componentType = expected.componentType,
                componentLabel = expected.label,
            )
        }

        QWEN_OUTPUTS.forEachIndexed { index, expected ->
            val id = outputIds.optInt(index, -1)
            val component = componentMap[id]
                ?: throw IOException("The Qwen Space output component at position ${index + 1} is missing.")
            val props = component.optJSONObject("props") ?: JSONObject()
            validateComponent(component, props, expected.componentType, expected.componentLabel, "output", index)
        }
        return SpaceEndpointContract(
            endpoint = QWEN_ENDPOINT,
            parameters = parameters,
            imageOutputIndexes = listOf(0, 1),
            outputs = QWEN_OUTPUTS,
            requirePrivateEndpoint = true,
        )
    }

    fun validateConfig(config: JSONObject, expectedSpaceId: String, contract: SpaceEndpointContract) {
        validateConfigIdentity(config, expectedSpaceId)
        val componentMap = componentsById(config)
        val dependency = findUniqueDependency(config, contract.endpoint)
        if (!dependency.optBoolean("queue", false)) {
            throw IOException("The Space endpoint no longer uses the expected Gradio queue.")
        }
        if (contract.requirePrivateEndpoint && dependency.optString("api_visibility") != "private") {
            throw IOException("The Space endpoint visibility changed.")
        }
        if (!contract.requirePrivateEndpoint && dependency.optString("api_visibility") == "private") {
            throw IOException("The Space API is now private and cannot be called through its published client contract.")
        }
        val inputs = dependency.optJSONArray("inputs")
            ?: throw IOException("The Space endpoint input list is missing.")
        val outputs = dependency.optJSONArray("outputs")
            ?: throw IOException("The Space endpoint output list is missing.")
        if (inputs.length() != contract.parameters.size || outputs.length() != contract.outputs.size) {
            throw IOException("The Space endpoint input/output count changed. Review the deployment before using it.")
        }

        contract.parameters.forEachIndexed { index, parameter ->
            val id = inputs.optInt(index, -1)
            val component = componentMap[id]
                ?: throw IOException("The Space endpoint references a missing input component.")
            val props = component.optJSONObject("props") ?: JSONObject()
            validateComponent(
                component,
                props,
                parameter.componentType,
                parameter.componentLabel,
                "input",
                index,
            )
        }
        contract.outputs.forEachIndexed { index, output ->
            val id = outputs.optInt(index, -1)
            val component = componentMap[id]
                ?: throw IOException("The Space endpoint references a missing output component.")
            val props = component.optJSONObject("props") ?: JSONObject()
            validateComponent(component, props, output.componentType, output.componentLabel, "output", index)
        }
    }

    private fun validateConfigIdentity(config: JSONObject, expectedSpaceId: String) {
        if (config.optString("space_id") != expectedSpaceId) {
            throw IOException("The Hugging Face Space identity did not match the configured Space.")
        }
        if (config.optString("api_prefix") != "/gradio_api") {
            throw IOException("The Space Gradio API prefix changed. Review the new deployment before using it.")
        }
    }

    private fun componentsById(config: JSONObject): Map<Int, JSONObject> {
        val components = config.optJSONArray("components")
            ?: throw IOException("The Space configuration did not publish its component schema.")
        val map = HashMap<Int, JSONObject>()
        for (index in 0 until components.length()) {
            val component = components.optJSONObject(index) ?: continue
            val id = component.optInt("id", -1)
            if (id >= 0 && map.put(id, component) != null) {
                throw IOException("The Space configuration contained duplicate component IDs.")
            }
        }
        return map
    }

    private fun findUniqueDependency(config: JSONObject, endpoint: String): JSONObject {
        val dependencies = config.optJSONArray("dependencies")
            ?: throw IOException("The Space configuration did not publish its API dependencies.")
        val matching = (0 until dependencies.length())
            .mapNotNull { dependencies.optJSONObject(it) }
            .filter { it.optString("api_name").removePrefix("/").trim('/') == endpoint }
        if (matching.size != 1) {
            throw IOException("The Gradio endpoint '$endpoint' was missing or ambiguous.")
        }
        return matching.single()
    }

    private fun validateComponent(
        component: JSONObject,
        props: JSONObject,
        expectedType: String,
        expectedLabel: String,
        role: String,
        index: Int,
    ) {
        val actualType = component.optString("type")
        val actualLabel = props.optString("label")
        if (!actualType.equals(expectedType, ignoreCase = true) || actualLabel != expectedLabel) {
            throw IOException(
                "The Space $role schema changed at position ${index + 1}. " +
                    "Expected $expectedType / '$expectedLabel', got $actualType / '$actualLabel'."
            )
        }
    }

    fun isImageInput(component: String, type: String, label: String, parameterName: String): Boolean {
        val normalizedComponent = component.lowercase()
        val identity = "$label $parameterName".lowercase()
        return normalizedComponent == "image" || normalizedComponent == "imageeditor" ||
            (type.equals("filepath", ignoreCase = true) && identity.contains("image"))
    }

    fun isPromptInput(component: String, type: String, label: String, parameterName: String): Boolean {
        val normalizedComponent = component.lowercase()
        val identity = "$label $parameterName".lowercase()
        return normalizedComponent == "textbox" || normalizedComponent == "textarea" ||
            normalizedComponent == "text_area" ||
            (type.equals("string", ignoreCase = true) &&
                (identity.contains("prompt") || identity.contains("instruction")))
    }

    fun isValidEndpointName(value: String): Boolean =
        value.matches(Regex("^[A-Za-z0-9_-]{1,96}$"))

    fun isValidParameterName(value: String): Boolean =
        value.matches(Regex("^[A-Za-z_][A-Za-z0-9_]{0,80}$"))

    fun authorizationHeader(
        host: String?,
        token: String?,
        expectedHost: String = HuggingFaceSpaceTargets.QWEN_FLUX.host,
    ): String? =
        token?.takeIf {
            host.equals(expectedHost, ignoreCase = true) &&
                it.startsWith("hf_") &&
                it.length in 10..256 &&
                it.none(Char::isWhitespace)
        }?.let { "Bearer $it" }

    fun isTrustedResultUrl(value: String, expectedHost: String): Boolean = runCatching {
        val url = value.toHttpUrl()
        url.isHttps &&
            url.host.equals(expectedHost, ignoreCase = true) &&
            url.port == 443 &&
            url.encodedUsername.isEmpty() &&
            url.encodedPassword.isEmpty()
    }.getOrDefault(false)
}
