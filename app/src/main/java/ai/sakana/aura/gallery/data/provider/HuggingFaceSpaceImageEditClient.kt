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
    val requiresReferenceImage: Boolean,
    val maxPromptChars: Int,
)

internal object HuggingFaceSpaceTargets {
    val QWEN_FLUX = HuggingFaceSpaceTarget(
        spaceId = "AST-1320/Qwen-2511-Plus-Flux.2-klein-BF16",
        baseUrl = "https://ast-1320-qwen-2511-plus-flux-2-klein-bf16.hf.space",
        host = "ast-1320-qwen-2511-plus-flux-2-klein-bf16.hf.space",
        requiresReferenceImage = true,
        maxPromptChars = 2_000,
    )
    val NOCT_Q = HuggingFaceSpaceTarget(
        spaceId = "reeky/noct-q-uncensored-demo",
        baseUrl = "https://reeky-noct-q-uncensored-demo.hf.space",
        host = "reeky-noct-q-uncensored-demo.hf.space",
        requiresReferenceImage = false,
        maxPromptChars = 4_000,
    )
}

/**
 * Direct Gradio client for Aura's configured Hugging Face image Spaces.
 *
 * Each request cross-checks /gradio_api/info against /config and rejects changed or ambiguous
 * endpoint dependencies before uploading a photo. This runtime schema guard is separate from
 * the upstream repository revision pin, which must only be updated after source review.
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
        onStatus: (String) -> Unit = {},
    ): GeneratedImagePayload = runSpace(
        target = HuggingFaceSpaceTargets.QWEN_FLUX,
        token = token,
        referenceBytes = imageBytes,
        prompt = prompt,
        overrides = emptyMap(),
        onStatus = onStatus,
    )

    suspend fun generateNoctQ(
        token: String,
        referenceBytes: ByteArray?,
        prompt: String,
        negativePrompt: String,
        size: String,
        steps: Int,
        guidance: Float,
        onStatus: (String) -> Unit = {},
    ): GeneratedImagePayload {
        require(size in NOCT_Q_SIZES) { "Choose a supported Noct-Q canvas size." }
        require(steps in 4..30) { "Noct-Q supports 4–30 inference steps." }
        require(guidance.isFinite() && guidance in 1f..5f) {
            "Noct-Q guidance must be between 1 and 5."
        }
        require(negativePrompt.length <= 4_000) {
            "Noct-Q negative prompt must be 4,000 characters or fewer."
        }
        val overrides = buildMap<String, Any> {
            if (negativePrompt.isNotBlank()) put("negative_prompt", negativePrompt.trim())
            put("size", size)
            put("steps", steps)
            put("guidance", guidance.toDouble())
        }
        return runSpace(
            target = HuggingFaceSpaceTargets.NOCT_Q,
            token = token,
            referenceBytes = referenceBytes,
            prompt = prompt,
            overrides = overrides,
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
        // Discover the endpoint contract, then independently verify the Gradio app config.
        // Both checks run before upload so a renamed/reordered component cannot receive a photo.
        val infoRequest = Request.Builder()
            .url(spaceUrl(target, "gradio_api/info"))
            .header("X-HF-Authorization", authorizationHeader(target, token))
            .header("Accept", "application/json")
            .get()
            .build()
        val info = executeCancellable(safeClient.newCall(infoRequest).withTimeout(API_TIMEOUT_MS)) { response ->
            requireSuccessful(response, "API schema")
            JSONObject(readBounded(
                response.body?.byteStream() ?: throw IOException("The Space returned an empty API schema."),
                MAX_JSON_BYTES,
            ).toString(Charsets.UTF_8))
        }
        val contract = HuggingFaceSpaceContract.fromInfo(info)

        val configRequest = Request.Builder()
            .url(spaceUrl(target, "config"))
            .header("X-HF-Authorization", authorizationHeader(target, token))
            .header("Accept", "application/json")
            .get()
            .build()
        val config = executeCancellable(safeClient.newCall(configRequest).withTimeout(API_TIMEOUT_MS)) { response ->
            requireSuccessful(response, "Space configuration")
            JSONObject(readBounded(
                response.body?.byteStream() ?: throw IOException("The Space returned an empty configuration."),
                MAX_JSON_BYTES,
            ).toString(Charsets.UTF_8))
        }
        HuggingFaceSpaceContract.validateConfig(config, target.spaceId, contract)
        return contract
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
    ): JSONObject {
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
        return JSONObject().apply {
            contract.parameters.forEach { parameter ->
                val value = when (parameter.kind) {
                    SpaceParameterKind.IMAGE -> fileData ?: run {
                        require(parameter.hasDefault) {
                            "The " + parameter.name + " input requires a reference photo."
                        }
                        JSONObject.NULL
                    }
                    SpaceParameterKind.PROMPT -> prompt
                    SpaceParameterKind.DEFAULT -> overrideFor(parameter.name, overrides)
                        ?: parameter.defaultValue
                        ?: JSONObject.NULL
                }
                put(parameter.name, value)
            }
        }
    }

    private fun overrideFor(name: String, overrides: Map<String, Any>): Any? {
        overrides[name]?.let { return it }
        val normalized = name.lowercase().filter(Char::isLetterOrDigit)
        val key = when {
            normalized.contains("negative") && normalized.contains("prompt") -> "negative_prompt"
            normalized == "size" || normalized.contains("canvas") || normalized.contains("resolution") -> "size"
            normalized.contains("step") -> "steps"
            normalized.contains("guidance") || normalized == "cfg" || normalized.contains("cfgscale") -> "guidance"
            normalized.contains("random") && normalized.contains("seed") -> "randomize_seed"
            normalized == "seed" -> "seed"
            else -> return null
        }
        return overrides[key]
    }

    private suspend fun submit(
        target: HuggingFaceSpaceTarget,
        token: String,
        endpoint: String,
        arguments: JSONObject,
    ): String {
        val request = Request.Builder()
            .url(spaceUrl(target, "gradio_api/call/v2/$endpoint"))
            .header("X-HF-Authorization", authorizationHeader(target, token))
            .header("Accept", "application/json")
            .post(arguments.toString().toRequestBody(JSON_MEDIA_TYPE))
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
        val NOCT_Q_SIZES = setOf(
            "Square · 1024 × 1024",
            "Portrait · 1024 × 1536",
            "Phone · 768 × 1344",
            "Landscape · 1536 × 1024",
            "Widescreen · 1344 × 768",
        )
    }
}

internal enum class SpaceParameterKind { IMAGE, PROMPT, DEFAULT }

internal data class SpaceParameter(
    val name: String,
    val kind: SpaceParameterKind,
    val defaultValue: Any? = null,
    val hasDefault: Boolean = false,
)

internal data class SpaceEndpointContract(
    val endpoint: String,
    val parameters: List<SpaceParameter>,
    val imageOutputIndexes: List<Int>,
    val outputCount: Int,
)

internal object HuggingFaceSpaceContract {
    const val SPACE_ID = "AST-1320/Qwen-2511-Plus-Flux.2-klein-BF16"
    const val BASE_URL = "https://ast-1320-qwen-2511-plus-flux-2-klein-bf16.hf.space"
    const val SPACE_HOST = "ast-1320-qwen-2511-plus-flux-2-klein-bf16.hf.space"
    const val NOCT_Q_SPACE_ID = "reeky/noct-q-uncensored-demo"
    const val NOCT_Q_BASE_URL = "https://reeky-noct-q-uncensored-demo.hf.space"
    const val NOCT_Q_HOST = "reeky-noct-q-uncensored-demo.hf.space"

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

            val imageOutputs = (0 until outputs.length()).filter { index ->
                val output = outputs.optJSONObject(index) ?: return@filter false
                val component = output.optString("component").lowercase()
                val type = output.optJSONObject("type")?.optString("type").orEmpty().lowercase()
                component == "image" || component == "gallery" || (type == "filepath" && component.contains("image"))
            }
            if (imageOutputs.isEmpty()) continue

            val parameters = mutableListOf<SpaceParameter>()
            var compatible = true
            for (index in 0 until inputs.length()) {
                val parameter = inputs.optJSONObject(index)
                if (parameter == null) {
                    compatible = false
                    break
                }
                val name = parameter.optString("parameter_name").takeIf(String::isNotBlank)
                if (name == null || !isValidParameterName(name)) {
                    compatible = false
                    break
                }
                when (index) {
                    imageIndexes.single() -> {
                        val hasDefault = parameter.optBoolean(
                            "parameter_has_default",
                            parameter.has("parameter_default"),
                        )
                        val default = if (parameter.has("parameter_default")) parameter.opt("parameter_default") else null
                        parameters += SpaceParameter(name, SpaceParameterKind.IMAGE, default, hasDefault)
                    }
                    promptIndex -> parameters += SpaceParameter(name, SpaceParameterKind.PROMPT)
                    else -> {
                        val hasDefault = parameter.optBoolean(
                            "parameter_has_default",
                            parameter.has("parameter_default"),
                        )
                        if (!hasDefault) {
                            compatible = false
                            break
                        }
                        val default = if (parameter.has("parameter_default")) {
                            parameter.opt("parameter_default")
                        } else {
                            JSONObject.NULL
                        }
                        parameters += SpaceParameter(name, SpaceParameterKind.DEFAULT, default, hasDefault = true)
                    }
                }
            }
            if (compatible) candidates += SpaceEndpointContract(endpoint, parameters, imageOutputs, outputs.length())
        }

        return when (candidates.size) {
            1 -> candidates.single()
            0 -> throw IOException(
                "Aura could not find one unambiguous Space API that accepts a photo and an edit prompt and returns an image. " +
                    "The Space's published API may have changed or may require unsupported inputs."
            )
            else -> throw IOException(
                "The Space publishes multiple photo-edit APIs. Aura stopped to avoid calling the wrong model endpoint."
            )
        }
    }

    /**
     * Cross-check Gradio's UI dependency graph against the separately published API schema.
     * The selected endpoint must map to exactly one dependency with the same ordered inputs
     * and outputs. Missing, reordered, or type-changed controls stop the request before upload.
     */
    fun validateConfig(
        config: JSONObject,
        expectedSpaceId: String,
        contract: SpaceEndpointContract,
    ) {
        if (config.optString("space_id") != expectedSpaceId) {
            throw IOException("The Hugging Face Space identity did not match the configured Space.")
        }
        if (config.optString("api_prefix") != "/gradio_api") {
            throw IOException("The Space Gradio API prefix changed. Review the new deployment before using it.")
        }

        val components = config.optJSONArray("components")
            ?: throw IOException("The Space configuration did not publish its component schema.")
        val componentsById = HashMap<Int, JSONObject>()
        for (index in 0 until components.length()) {
            val component = components.optJSONObject(index) ?: continue
            val id = component.optInt("id", -1)
            if (id >= 0 && componentsById.put(id, component) != null) {
                throw IOException("The Space configuration contained duplicate component IDs.")
            }
        }

        val dependencies = config.optJSONArray("dependencies")
            ?: throw IOException("The Space configuration did not publish its API dependencies.")
        val selectedDependencies = (0 until dependencies.length())
            .mapNotNull { dependencies.optJSONObject(it) }
            .filter { dependency ->
                dependency.optString("api_name").removePrefix("/").trim('/') == contract.endpoint
            }
        if (selectedDependencies.size != 1) {
            throw IOException("The Space API endpoint was missing or ambiguous in its configuration.")
        }
        val dependency = selectedDependencies.single()
        val inputs = dependency.optJSONArray("inputs")
            ?: throw IOException("The Space endpoint input list is missing.")
        val outputs = dependency.optJSONArray("outputs")
            ?: throw IOException("The Space endpoint output list is missing.")
        if (inputs.length() != contract.parameters.size || outputs.length() != contract.outputCount) {
            throw IOException("The Space endpoint input/output count changed. Review the deployment before using it.")
        }

        contract.parameters.forEachIndexed { index, parameter ->
            val componentId = inputs.optInt(index, -1)
            val component = componentsById[componentId]
                ?: throw IOException("The Space endpoint references a missing input component.")
            val type = component.optString("type").lowercase()
            val compatible = when (parameter.kind) {
                SpaceParameterKind.IMAGE -> type == "image" || type == "imageeditor"
                SpaceParameterKind.PROMPT -> type == "textbox" || type == "textarea" || type == "text_area"
                SpaceParameterKind.DEFAULT -> type.isNotBlank()
            }
            if (!compatible) {
                throw IOException("The Space endpoint input order or component type changed at ${parameter.name}.")
            }
        }

        contract.imageOutputIndexes.forEach { index ->
            val componentId = outputs.optInt(index, -1)
            val component = componentsById[componentId]
                ?: throw IOException("The Space endpoint references a missing image output component.")
            val type = component.optString("type").lowercase()
            if (type != "image" && type != "gallery") {
                throw IOException("The Space image output component type changed.")
            }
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
        expectedHost: String = SPACE_HOST,
    ): String? =
        token?.takeIf {
            host.equals(expectedHost, ignoreCase = true) &&
                it.startsWith("hf_") &&
                it.length in 10..256 &&
                it.none(Char::isWhitespace)
        }?.let { "Bearer $it" }

    fun isTrustedResultUrl(value: String, expectedHost: String = SPACE_HOST): Boolean = runCatching {
        val url = value.toHttpUrl()
        url.isHttps &&
            url.host.equals(expectedHost, ignoreCase = true) &&
            url.port == 443 &&
            url.encodedUsername.isEmpty() &&
            url.encodedPassword.isEmpty()
    }.getOrDefault(false)
}
