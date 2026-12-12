_STRENGTH.toString())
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
    ): File = withContext(Dispatchers.IO) {
        val normalized = validateCredentials(baseUrl, token)
        require(videoFile.isFile && videoFile.length() in 1..MAX_VIDEO_UPLOAD_BYTES) {
            "Choose a video smaller than 120 MB."
        }
        require(operation in VIDEO_OPERATIONS) { "Unsupported video operation." }
        require(startMillis >= 0L && endMillis > startMillis) { "Choose a valid video range." }
        require(replacementText.length <= 160) { "Replacement text must be 160 characters or fewer." }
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
            .addFormDataPart("video", videoFile.name, videoFile.asRequestBody("video/mp4".toMediaType()))
        maskFile?.let { form.addFormDataPart("mask", it.name, it.asRequestBody("image/png".toMediaType())) }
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
        const val VIDEO_TIMEOUT_MS = 20 * 60_000
        private const val MAX_VIDEO_RESPONSE_BYTES = 500L * 1024L * 1024L
        private val VIDEO_OPERATIONS = setOf("text_remove", "text_replace", "light_fix", "restore", "enhance", "upscale")
        private const val MAX_RESPONSE_BYTES = 40 * 1024 * 1024
        private const val MAX_HEALTH_RESPONSE_BYTES = 64 * 1024
        private const val MAX_ERROR_BODY_BYTES = 500
        private val PNG_SIGNATURE = byteArrayOf(
            0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
        )
    }
}
