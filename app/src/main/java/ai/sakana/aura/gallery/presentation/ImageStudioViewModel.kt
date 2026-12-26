package ai.sakana.aura.gallery.presentation

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.lifecycle.ViewModel
import androidx.exifinterface.media.ExifInterface
import androidx.lifecycle.viewModelScope
import ai.sakana.aura.gallery.data.local.MediaVersionDao
import ai.sakana.aura.gallery.data.export.ExifOrientationTransform
import ai.sakana.aura.gallery.data.operation.OperationJobStore
import ai.sakana.aura.gallery.data.local.MediaVersionEntity
import ai.sakana.aura.gallery.data.provider.GeneratedImagePayload
import ai.sakana.aura.gallery.data.provider.MediaStoreVideoPublisher
import ai.sakana.aura.gallery.data.provider.HuggingFaceCredentialStore
import ai.sakana.aura.gallery.data.provider.HuggingFaceImageClient
import ai.sakana.aura.gallery.data.provider.HuggingFaceVideoClient
import ai.sakana.aura.gallery.data.provider.HuggingFaceSpaceImageEditClient
import ai.sakana.aura.gallery.data.provider.HuggingFaceSpaceTargets
import ai.sakana.aura.gallery.domain.provider.HuggingFaceImageRules
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.text.SimpleDateFormat
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.File
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.concurrent.atomic.AtomicReference
import javax.inject.Inject

data class ImageStudioUiState(
    val isGenerating: Boolean = false,
    val isTokenConfigured: Boolean = false,
    val secureStorageError: String? = null,
    val error: String? = null,
    val savedUri: String? = null,
    val status: String? = null,
    val savedIsVideo: Boolean = false,
)

data class ImageToVideoRequest(
    val modelId: String,
    val prompt: String,
    val negativePrompt: String,
    val frames: Int,
    val steps: Int,
    val guidanceScale: Float,
    val seed: Long? = null,
)

data class ImageStudioRequest(
    val modelId: String,
    val prompt: String,
    val negativePrompt: String,
    val width: Int,
    val height: Int,
    val steps: Int,
    val guidanceScale: Float,
    val seed: Long?,
)

@HiltViewModel
class ImageStudioViewModel @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val imageClient: HuggingFaceImageClient,
    private val videoClient: HuggingFaceVideoClient,
    private val spaceEditClient: HuggingFaceSpaceImageEditClient,
    private val videoPublisher: MediaStoreVideoPublisher,
    private val credentialStore: HuggingFaceCredentialStore,
    private val mediaVersionDao: MediaVersionDao,
    private val operationJobStore: OperationJobStore,
) : ViewModel() {
    private val _state = MutableStateFlow(
        ImageStudioUiState(
            isTokenConfigured = credentialStore.isConfigured(),
            secureStorageError = credentialStore.initializationError ?: credentialStore.readError,
        ),
    )
    val state: StateFlow<ImageStudioUiState> = _state.asStateFlow()
    private var generationJob: Job? = null

    fun saveToken(token: String) {
        runCatching { credentialStore.save(token.trim()) }
            .onSuccess {
                _state.value = _state.value.copy(
                    isTokenConfigured = true,
                    secureStorageError = null,
                    status = "Hugging Face token saved to encrypted device storage.",
                    error = null,
                )
            }
            .onFailure { error ->
                _state.value = _state.value.copy(error = error.message ?: "Token could not be saved securely.")
            }
    }

    fun removeToken() {
        runCatching { credentialStore.clear() }
            .onSuccess {
                _state.value = _state.value.copy(
                    isTokenConfigured = false,
                    secureStorageError = credentialStore.initializationError ?: credentialStore.readError,
                    status = "Hugging Face token removed.",
                    error = null,
                )
            }
            .onFailure { error -> _state.value = _state.value.copy(error = error.message ?: "Token could not be removed.") }
    }

    fun retrySecureStorage() {
        credentialStore.retryInitialization()
        _state.value = _state.value.copy(
            isTokenConfigured = credentialStore.isConfigured(),
            secureStorageError = credentialStore.initializationError ?: credentialStore.readError,
        )
    }

    fun generate(request: ImageStudioRequest) {
        if (_state.value.isGenerating) return
        val validationError = HuggingFaceImageRules.validate(
            request.modelId,
            request.prompt,
            request.negativePrompt,
            request.width,
            request.height,
            request.steps,
            request.guidanceScale,
        )
        if (validationError != null) {
            _state.value = _state.value.copy(error = validationError, savedUri = null)
            return
        }
        val token = credentialStore.token()
        if (token == null) {
            val storageError = credentialStore.initializationError ?: credentialStore.readError
            _state.value = _state.value.copy(
                isTokenConfigured = false,
                secureStorageError = storageError,
                error = storageError ?: "Save a Hugging Face token with Inference Providers permission first.",
                savedUri = null,
            )
            return
        }

        val operationJobId = operationJobStore.start("TEXT_TO_IMAGE", message = "Submitting image generation")
        _state.value = _state.value.copy(isGenerating = true, error = null, status = "Sending prompt to Hugging Face Inference…", savedUri = null, savedIsVideo = false)
        generationJob = viewModelScope.launch {
            var savedUri: Uri? = null
            operationJobStore.markRunning(operationJobId, "Generating image")
            try {
                val payload = imageClient.generate(
                    token = token,
                    modelId = request.modelId.trim(),
                    prompt = request.prompt.trim(),
                    negativePrompt = request.negativePrompt.trim(),
                    width = request.width,
                    height = request.height,
                    steps = request.steps,
                    guidanceScale = request.guidanceScale,
                    seed = request.seed,
                )
                _state.value = _state.value.copy(status = "Validating and saving a separate image…")
                val jobId = UUID.randomUUID().toString()
                savedUri = withContext(Dispatchers.IO) { saveGeneratedImage(payload, jobId, operationJobId) }
                try {
                    withContext(Dispatchers.IO) {
                        mediaVersionDao.insertVersion(
                            MediaVersionEntity(
                                sourceContentUri = "aura://image-studio/$jobId",
                                versionContentUri = savedUri.toString(),
                                operation = OPERATION_TEXT_TO_IMAGE,
                                prompt = request.prompt.trim().take(2_000),
                                modelId = "hf-inference:${request.modelId.trim()}",
                                createdAtEpochMillis = System.currentTimeMillis(),
                            ),
                        )
                    }
                } catch (error: Exception) {
                    withContext(NonCancellable + Dispatchers.IO) {
                        context.contentResolver.delete(requireNotNull(savedUri), null, null)
                    }
                    savedUri = null
                    throw error
                }
                operationJobStore.succeed(operationJobId, "Generated image saved")
                _state.value = _state.value.copy(
                    isGenerating = false,
                    isTokenConfigured = true,
                    error = null,
                    savedUri = savedUri.toString(),
                    status = "Generated ${payload.width}×${payload.height} image saved to Pictures/Aura AI Generated.",
                )
            } catch (cancelled: CancellationException) {
                operationJobStore.cancel(operationJobId, "Image generation cancelled")
                savedUri?.let { uri ->
                    withContext(NonCancellable + Dispatchers.IO) { context.contentResolver.delete(uri, null, null) }
                }
                throw cancelled
            } catch (error: Exception) {
                operationJobStore.fail(operationJobId, error.message ?: "Image generation failed")
                Timber.w(error, "Hugging Face text-to-image request failed")
                _state.value = _state.value.copy(
                    isGenerating = false,
                    error = error.message ?: "Hugging Face image generation failed.",
                    savedUri = null,
                    isTokenConfigured = credentialStore.isConfigured(),
                    secureStorageError = credentialStore.initializationError ?: credentialStore.readError,
                )
            } finally {
                if (_state.value.isGenerating) {
                    _state.value = _state.value.copy(isGenerating = false, status = "Generation cancelled or stopped.")
                }
                generationJob = null
            }
        }
    }


    /** Uploads only the photo the user selected to the pinned Hugging Face Gradio Space. */
    fun editWithSpace(
        sourceImageUri: String,
        prompt: String,
        adultConsentConfirmed: Boolean,
    ) {
        if (_state.value.isGenerating) return
        if (!adultConsentConfirmed) {
            _state.value = _state.value.copy(
                error = "Confirm that you are 18+ and that the uploaded image contains only consenting adults.",
                savedUri = null,
            )
            return
        }
        if (sourceImageUri.isBlank() || prompt.isBlank() || prompt.length > 2_000) {
            _state.value = _state.value.copy(
                error = "Choose a source photo and describe the edit in 1–2,000 characters.",
                savedUri = null,
            )
            return
        }
        val token = credentialStore.token()
        if (token == null) {
            val storageError = credentialStore.initializationError ?: credentialStore.readError
            _state.value = _state.value.copy(
                isTokenConfigured = false,
                secureStorageError = storageError,
                error = storageError ?: "Save a Hugging Face read token first. The Space uses your account's ZeroGPU quota.",
                savedUri = null,
            )
            return
        }

        val operationJobId = operationJobStore.start(
            OPERATION_IMAGE_TO_IMAGE,
            sourceImageUri,
            "Preparing the selected photo for Hugging Face Space editing",
        )
        _state.value = _state.value.copy(
            isGenerating = true,
            error = null,
            status = "Preparing the selected photo…",
            savedUri = null,
            savedIsVideo = false,
        )
        generationJob = viewModelScope.launch {
            var savedUri: Uri? = null
            operationJobStore.markRunning(operationJobId, "Editing the selected photo")
            try {
                val sourceBytes = withContext(Dispatchers.IO) {
                    prepareSourceImage(Uri.parse(sourceImageUri))
                }
                val payload = spaceEditClient.edit(
                    token = token,
                    imageBytes = sourceBytes,
                    prompt = prompt.trim(),
                    adultConsentConfirmed = adultConsentConfirmed,
                    onStatus = { status -> _state.update { it.copy(status = status) } },
                )
                _state.value = _state.value.copy(status = "Saving a separate edited image…")
                val jobId = UUID.randomUUID().toString()
                savedUri = withContext(Dispatchers.IO) {
                    saveGeneratedImage(payload, jobId, operationJobId)
                }
                try {
                    withContext(Dispatchers.IO) {
                        mediaVersionDao.insertVersion(
                            MediaVersionEntity(
                                sourceContentUri = sourceImageUri,
                                versionContentUri = requireNotNull(savedUri).toString(),
                                operation = OPERATION_IMAGE_TO_IMAGE,
                                prompt = prompt.trim().take(2_000),
                                modelId = "hf-space:${HuggingFaceSpaceTargets.QWEN_FLUX.spaceId}",
                                createdAtEpochMillis = System.currentTimeMillis(),
                            ),
                        )
                    }
                } catch (error: Exception) {
                    withContext(NonCancellable + Dispatchers.IO) {
                        context.contentResolver.delete(requireNotNull(savedUri), null, null)
                    }
                    savedUri = null
                    throw error
                }
                operationJobStore.succeed(operationJobId, "Hugging Face photo edit saved")
                _state.value = _state.value.copy(
                    isGenerating = false,
                    isTokenConfigured = true,
                    error = null,
                    savedUri = savedUri.toString(),
                    savedIsVideo = false,
                    status = "Edited ${payload.width}×${payload.height} image saved as a new gallery version. The source photo is unchanged.",
                )
            } catch (cancelled: CancellationException) {
                operationJobStore.cancel(operationJobId, "Hugging Face photo edit cancelled")
                savedUri?.let { uri ->
                    withContext(NonCancellable + Dispatchers.IO) {
                        context.contentResolver.delete(uri, null, null)
                    }
                }
                throw cancelled
            } catch (error: Exception) {
                operationJobStore.fail(operationJobId, error.message ?: "Hugging Face photo edit failed")
                Timber.w(error, "Hugging Face Space image edit failed")
                _state.value = _state.value.copy(
                    isGenerating = false,
                    error = error.message ?: "Hugging Face Space could not edit this photo.",
                    savedUri = null,
                    savedIsVideo = false,
                    isTokenConfigured = credentialStore.isConfigured(),
                    secureStorageError = credentialStore.initializationError ?: credentialStore.readError,
                )
            } finally {
                if (_state.value.isGenerating) {
                    _state.value = _state.value.copy(isGenerating = false, status = "Photo edit cancelled or stopped.")
                }
                generationJob = null
            }
        }
    }


    /** Noct-Q supports prompt-only generation or reference-guided editing on its own Space. */
    fun generateWithNoctQ(
        sourceImageUri: String?,
        prompt: String,
        steps: Int,
        width: Int,
        height: Int,
    ) {
        if (_state.value.isGenerating) return
        if (prompt.isBlank() || prompt.length > 4_000 ||
            steps !in 10..50 || width !in 512..1536 || height !in 512..1536
        ) {
            _state.value = _state.value.copy(
                error = "Enter a prompt up to 4,000 characters, use 10–50 steps, and choose width/height from 512 to 1,536 pixels.",
                savedUri = null,
            )
            return
        }
        val token = credentialStore.token()
        if (token == null) {
            val storageError = credentialStore.initializationError ?: credentialStore.readError
            _state.value = _state.value.copy(
                isTokenConfigured = false,
                secureStorageError = storageError,
                error = storageError ?: "Save a Hugging Face read token first. Noct-Q uses your account's Space/ZeroGPU quota.",
                savedUri = null,
            )
            return
        }

        val operationJobId = operationJobStore.start(
            OPERATION_NOCT_Q,
            sourceImageUri,
            if (sourceImageUri == null) "Preparing Noct-Q text-to-image generation" else "Preparing the reference photo for Noct-Q",
        )
        _state.value = _state.value.copy(
            isGenerating = true,
            error = null,
            status = if (sourceImageUri == null) "Preparing Noct-Q image generation…" else "Preparing the selected reference photo…",
            savedUri = null,
            savedIsVideo = false,
        )
        generationJob = viewModelScope.launch {
            var savedUri: Uri? = null
            operationJobStore.markRunning(operationJobId, "Running Noct-Q image generation")
            try {
                val sourceBytes = sourceImageUri?.let { uri ->
                    withContext(Dispatchers.IO) { prepareSourceImage(Uri.parse(uri)) }
                }
                val payload = spaceEditClient.generateNoctQ(
                    token = token,
                    referenceBytes = sourceBytes,
                    prompt = prompt.trim(),
                    steps = steps,
                    width = width,
                    height = height,
                    onStatus = { status -> _state.update { it.copy(status = status) } },
                )
                _state.value = _state.value.copy(status = "Saving a new Noct-Q image…")
                val jobId = UUID.randomUUID().toString()
                savedUri = withContext(Dispatchers.IO) {
                    saveGeneratedImage(payload, jobId, operationJobId)
                }
                try {
                    withContext(Dispatchers.IO) {
                        mediaVersionDao.insertVersion(
                            MediaVersionEntity(
                                sourceContentUri = sourceImageUri ?: ("aura://noct-q/" + jobId),
                                versionContentUri = requireNotNull(savedUri).toString(),
                                operation = OPERATION_NOCT_Q,
                                prompt = prompt.trim().take(4_000),
                                modelId = "hf-space:" + HuggingFaceSpaceTargets.NOCT_Q.spaceId,
                                createdAtEpochMillis = System.currentTimeMillis(),
                            ),
                        )
                    }
                } catch (error: Exception) {
                    withContext(NonCancellable + Dispatchers.IO) {
                        context.contentResolver.delete(requireNotNull(savedUri), null, null)
                    }
                    savedUri = null
                    throw error
                }
                operationJobStore.succeed(operationJobId, "Noct-Q image saved")
                _state.value = _state.value.copy(
                    isGenerating = false,
                    isTokenConfigured = true,
                    error = null,
                    savedUri = savedUri.toString(),
                    savedIsVideo = false,
                    status = if (sourceImageUri == null) {
                        "Noct-Q generated " + payload.width + "×" + payload.height + " image saved to the gallery."
                    } else {
                        "Noct-Q generated " + payload.width + "×" + payload.height + " reference edit saved as a new gallery version. The source photo is unchanged."
                    },
                )
            } catch (cancelled: CancellationException) {
                operationJobStore.cancel(operationJobId, "Noct-Q generation cancelled")
                savedUri?.let { uri ->
                    withContext(NonCancellable + Dispatchers.IO) {
                        context.contentResolver.delete(uri, null, null)
                    }
                }
                throw cancelled
            } catch (error: Exception) {
                operationJobStore.fail(operationJobId, error.message ?: "Noct-Q generation failed")
                Timber.w(error, "Hugging Face Noct-Q Space request failed")
                _state.value = _state.value.copy(
                    isGenerating = false,
                    error = error.message ?: "Noct-Q could not complete this image request.",
                    savedUri = null,
                    savedIsVideo = false,
                    isTokenConfigured = credentialStore.isConfigured(),
                    secureStorageError = credentialStore.initializationError ?: credentialStore.readError,
                )
            } finally {
                if (_state.value.isGenerating) {
                    _state.value = _state.value.copy(isGenerating = false, status = "Noct-Q request cancelled or stopped.")
                }
                generationJob = null
            }
        }
    }

    /** Uploads only the photo the user explicitly selected and saves a separate generated MP4. */
    fun generateVideo(sourceImageUri: String, request: ImageToVideoRequest) {
        if (_state.value.isGenerating) return
        val model = request.modelId.trim()
        if (sourceImageUri.isBlank() || model.isBlank() || request.prompt.isBlank() || request.prompt.length > 2_000 ||
            request.negativePrompt.length > 1_000 || request.frames !in 17..81 || request.steps !in 10..40 ||
            !request.guidanceScale.isFinite() || request.guidanceScale !in 1f..12f
        ) {
            _state.value = _state.value.copy(error = "Choose a source image and enter valid image-to-video settings.", savedUri = null)
            return
        }
        val token = credentialStore.token()
        if (token == null) {
            val storageError = credentialStore.initializationError ?: credentialStore.readError
            _state.value = _state.value.copy(
                isTokenConfigured = false,
                secureStorageError = storageError,
                error = storageError ?: "Save a Hugging Face token with Inference Providers permission first.",
                savedUri = null,
            )
            return
        }
        val operationJobId = operationJobStore.start("IMAGE_TO_VIDEO", sourceImageUri, "Preparing the selected source image")
        _state.value = _state.value.copy(
            isGenerating = true,
            error = null,
            status = "Preparing the selected image for Fal image-to-video…",
            savedUri = null,
            savedIsVideo = false,
        )
        generationJob = viewModelScope.launch {
            var savedUri: Uri? = null
            var generatedVideoFile: File? = null
            val createdVideoUri = AtomicReference<Uri?>(null)
            val publishedVideoUri = AtomicReference<Uri?>(null)
            operationJobStore.markRunning(operationJobId, "Preparing image-to-video request")
            try {
                val sourceBytes = withContext(Dispatchers.IO) { prepareSourceImage(Uri.parse(sourceImageUri)) }
                _state.value = _state.value.copy(status = "Generating video with Hugging Face Inference Providers…")
                val jobId = UUID.randomUUID().toString()
                val temporaryVideo = File(context.cacheDir, "aura-i2v-$jobId.mp4")
                generatedVideoFile = temporaryVideo
                videoClient.generate(
                    token = token,
                    modelId = model,
                    imageBytes = sourceBytes,
                    prompt = request.prompt.trim(),
                    negativePrompt = request.negativePrompt.trim(),
                    numFrames = request.frames,
                    steps = request.steps,
                    guidanceScale = request.guidanceScale,
                    seed = request.seed,
                    outputFile = temporaryVideo,
                )
                _state.value = _state.value.copy(status = "Validating and saving a new MP4…")
                val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
                savedUri = videoPublisher.save(
                    sourceFile = temporaryVideo,
                    displayName = "Aura_I2V_${stamp}_${jobId.take(8)}.mp4",
                    relativePath = "${Environment.DIRECTORY_MOVIES}/Aura AI Generated",
                    onCreated = { uri ->
                        createdVideoUri.set(uri)
                        operationJobStore.recordPendingOutput(operationJobId, uri.toString())
                    },
                    onPublished = { uri ->
                        publishedVideoUri.set(uri)
                        operationJobStore.recordPublishedOutput(operationJobId, uri.toString())
                    },
                )
                // The publisher callback records the URI before dispatching back from IO. This
                // remains available if cancellation lands at the withContext return boundary.
                publishedVideoUri.set(savedUri)
                val historyRecorded = recordGeneratedVideoHistory(
                    persist = {
                        withContext(Dispatchers.IO) {
                            mediaVersionDao.insertVersion(
                                MediaVersionEntity(
                                    sourceContentUri = sourceImageUri,
                                    versionContentUri = requireNotNull(savedUri).toString(),
                                    operation = OPERATION_IMAGE_TO_VIDEO,
                                    prompt = request.prompt.trim().take(2_000),
                                    modelId = "hf-inference:fal-ai:$model",
                                    createdAtEpochMillis = System.currentTimeMillis(),
                                ),
                            )
                        }
                    },
                    onFailure = { error -> Timber.w(error, "Generated MP4 was saved, but its edit-history row could not be recorded") },
                )
                temporaryVideo.delete()
                operationJobStore.succeed(operationJobId, "Generated MP4 saved")
                _state.value = _state.value.copy(
                    isGenerating = false,
                    error = null,
                    savedUri = savedUri.toString(),
                    savedIsVideo = true,
                    isTokenConfigured = true,
                    status = if (historyRecorded) {
                        "Generated video saved to Movies/Aura AI Generated. The source image is unchanged."
                    } else {
                        "Generated video saved to Movies/Aura AI Generated. The source image is unchanged. Edit-history details could not be saved."
                    },
                )
            } catch (cancelled: CancellationException) {
                val committedUri = publishedVideoUri.get()
                generatedVideoFile?.delete()
                if (committedUri != null) {
                    // The MP4 is already published. A cancelled return/history step must not
                    // remove a complete gallery item or hide it from the refresh callback.
                    operationJobStore.succeed(operationJobId, "Generated MP4 saved")
                    _state.value = _state.value.copy(
                        isGenerating = false,
                        error = null,
                        savedUri = committedUri.toString(),
                        savedIsVideo = true,
                        isTokenConfigured = true,
                        status = "Generated video saved to Movies/Aura AI Generated. The source image is unchanged.",
                    )
                } else {
                    operationJobStore.cancel(operationJobId, "Image-to-video generation cancelled")
                    createdVideoUri.get()?.let { uri ->
                        withContext(NonCancellable + Dispatchers.IO) {
                            context.contentResolver.delete(uri, null, null)
                        }
                    }
                }
                throw cancelled
            } catch (error: Exception) {
                val committedUri = publishedVideoUri.get()
                generatedVideoFile?.delete()
                if (committedUri != null) {
                    // Publication is the durable result. A later bookkeeping error must not
                    // silently erase the user's finished video.
                    Timber.w(error, "Generated MP4 is present in MediaStore despite a later finalization error")
                    operationJobStore.succeed(operationJobId, "Generated MP4 saved")
                    _state.value = _state.value.copy(
                        isGenerating = false,
                        error = null,
                        savedUri = committedUri.toString(),
                        savedIsVideo = true,
                        isTokenConfigured = true,
                        status = "Generated video saved to Movies/Aura AI Generated. The source image is unchanged. Edit-history details could not be saved.",
                    )
                } else {
                    operationJobStore.fail(operationJobId, error.message ?: "Image-to-video generation failed")
                    Timber.w(error, "Hugging Face image-to-video request failed")
                    _state.value = _state.value.copy(
                        isGenerating = false,
                        error = error.message ?: "Image-to-video generation failed.",
                        savedUri = null,
                        savedIsVideo = false,
                        isTokenConfigured = credentialStore.isConfigured(),
                        secureStorageError = credentialStore.initializationError ?: credentialStore.readError,
                    )
                }
            } finally {
                if (_state.value.isGenerating) _state.value = _state.value.copy(isGenerating = false, status = "Image-to-video generation stopped.")
                generationJob = null
            }
        }
    }

    fun cancelGeneration() {
        generationJob?.cancel()
    }

    private fun prepareSourceImage(uri: Uri): ByteArray {
        val resolver = context.contentResolver
        val bounds = resolver.openInputStream(uri)?.use { input ->
            BitmapFactory.Options().apply { inJustDecodeBounds = true }.also { BitmapFactory.decodeStream(input, null, it) }
        } ?: error("Aura couldn't open the selected source image.")
        require(bounds.outWidth > 0 && bounds.outHeight > 0) { "The selected source image dimensions could not be read." }
        require(bounds.outWidth.toLong() * bounds.outHeight.toLong() <= MAX_SOURCE_PIXELS) {
            "Choose a source image up to 24 megapixels for cloud image processing."
        }
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > MAX_SOURCE_EDGE) sample *= 2
        val decoded = resolver.openInputStream(uri)?.use { input ->
            BitmapFactory.decodeStream(input, null, BitmapFactory.Options().apply { inSampleSize = sample; inPreferredConfig = Bitmap.Config.ARGB_8888 })
        } ?: error("The selected source image couldn't be decoded.")
        val orientation = resolver.openInputStream(uri)?.use { input ->
            ExifInterface(input).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
        } ?: ExifInterface.ORIENTATION_NORMAL
        val upright = ExifOrientationTransform.applyAndRecycleSource(decoded, orientation)
        val bitmap = if (maxOf(upright.width, upright.height) > MAX_SOURCE_EDGE) {
            val scale = MAX_SOURCE_EDGE.toFloat() / maxOf(upright.width, upright.height)
            Bitmap.createScaledBitmap(upright, (upright.width * scale).toInt().coerceAtLeast(1), (upright.height * scale).toInt().coerceAtLeast(1), true)
                .also { if (it !== upright) upright.recycle() }
        } else upright
        return try {
            ByteArrayOutputStream().use { output ->
                check(bitmap.compress(Bitmap.CompressFormat.JPEG, 90, output)) { "Aura couldn't prepare the selected source image." }
                output.toByteArray().also { bytes -> require(bytes.isNotEmpty() && bytes.size <= MAX_SOURCE_UPLOAD_BYTES) { "The prepared source image exceeds the 12 MB upload limit." } }
            }
        } finally {
            if (!bitmap.isRecycled) bitmap.recycle()
        }
    }

    private fun saveGeneratedImage(payload: GeneratedImagePayload, jobId: String, operationJobId: String): Uri {
        val resolver = context.contentResolver
        val mime = payload.mimeType.substringBefore(';').lowercase(Locale.ROOT)
        val extension = when (mime) {
            "image/png" -> "png"
            "image/webp" -> "webp"
            else -> "jpg"
        }
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "Aura_Generated_${stamp}_$jobId.$extension")
            put(MediaStore.Images.Media.MIME_TYPE, mime)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/Aura AI Generated")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
        }
        val uri = requireNotNull(resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)) {
            "Android could not create a gallery entry for the generated image."
        }
        try {
            operationJobStore.recordPendingOutput(operationJobId, uri.toString())
            requireNotNull(resolver.openOutputStream(uri, "w")) { "Android could not open the generated image for writing." }
                .use { output -> output.write(payload.bytes) }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val published = resolver.update(
                    uri,
                    ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) },
                    null,
                    null,
                )
                check(published > 0) { "Android could not publish the generated image to the gallery." }
            }
            operationJobStore.recordPublishedOutput(operationJobId, uri.toString())
            return uri
        } catch (error: Exception) {
            runCatching { resolver.delete(uri, null, null) }
            throw error
        }
    }

    fun clearMessage() {
        _state.value = _state.value.copy(error = null, status = null)
    }

    fun clearResult() {
        _state.value = _state.value.copy(savedUri = null)
    }

    companion object {
        const val OPERATION_TEXT_TO_IMAGE = "TEXT_TO_IMAGE"
        const val OPERATION_IMAGE_TO_VIDEO = "IMAGE_TO_VIDEO"
        const val OPERATION_IMAGE_TO_IMAGE = "IMAGE_TO_IMAGE"
        const val OPERATION_NOCT_Q = "NOCT_Q_IMAGE"
        const val MAX_SOURCE_EDGE = 2_048
        const val MAX_SOURCE_PIXELS = 24_000_000L
        const val MAX_SOURCE_UPLOAD_BYTES = 12 * 1024 * 1024
    }
}
