package ai.sakana.aura.gallery.presentation

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.lifecycle.ViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import java.io.ByteArrayOutputStream
import ai.sakana.aura.gallery.data.agent.AgentModelCatalog
import ai.sakana.aura.gallery.data.provider.HuggingFaceClipSegClient
import ai.sakana.aura.gallery.domain.agent.ClipSegMaskPixelPolicy
import ai.sakana.aura.gallery.domain.agent.ClipSegRequestPolicy
import ai.sakana.aura.gallery.domain.agent.AgentRemoteUploadApprovalPolicy
import ai.sakana.aura.gallery.data.agent.AgentModelManager
import ai.sakana.aura.gallery.data.agent.ColabBridgeClient
import ai.sakana.aura.gallery.data.agent.ColabBridgeCredentialStore
import ai.sakana.aura.gallery.data.agent.AiEraseProcessor
import ai.sakana.aura.gallery.data.operation.OperationJobStore
import ai.sakana.aura.gallery.data.local.AgentEditJobRepository
import ai.sakana.aura.gallery.data.export.ExportImageFormatPolicy
import ai.sakana.aura.gallery.data.local.MediaVersionDao
import ai.sakana.aura.gallery.data.local.MediaVersionEntity
import ai.sakana.aura.gallery.domain.editing.AiEraseRequestRules
import ai.sakana.aura.gallery.domain.editing.AiEraseEngine
import ai.sakana.aura.gallery.domain.editing.AiEraseEngineRules
import ai.sakana.aura.gallery.domain.editing.ColabInpaintOutputRules
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import timber.log.Timber
import kotlin.math.roundToInt
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

data class NormalizedTextRect(val left: Float, val top: Float, val right: Float, val bottom: Float)
data class AiEraseUiState(
    val isProcessing: Boolean = false,
    val error: String? = null,
    val savedVersionUri: String? = null,
    val reviewBitmap: Bitmap? = null,
    val isSegmenting: Boolean = false,
    val segmentationError: String? = null,
    val segmentationMask: Bitmap? = null,
    val colabConfigured: Boolean = false,
    val colabStorageError: String? = null,
)

@HiltViewModel
class AiEraseViewModel @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val savedStateHandle: SavedStateHandle,
    private val modelManager: AgentModelManager,
    private val colabBridgeClient: ColabBridgeClient,
    private val clipSegClient: HuggingFaceClipSegClient,
    private val mediaVersionDao: MediaVersionDao,
    private val colabCredentialStore: ColabBridgeCredentialStore,
    private val operationJobStore: OperationJobStore,
    private val agentEditJobRepository: AgentEditJobRepository,
) : ViewModel() {
    private val previewBitmapLeases = BitmapLeaseRegistry<Bitmap> { bitmap ->
        if (!bitmap.isRecycled) bitmap.recycle()
    }
    private val initialColabCredentials = colabCredentialStore.load()
    private val interruptedOperationAt = savedStateHandle.get<Long>(KEY_OPERATION_STARTED_AT)
    private val _state = MutableStateFlow(
        AiEraseUiState(
            error = interruptedOperationAt?.let {
                "The previous erase was interrupted before Aura confirmed a saved version. The original photo was never changed. Check version history before retrying."
            },
            colabConfigured = initialColabCredentials != null,
            colabStorageError = colabCredentialStore.initializationError ?: colabCredentialStore.readError,
        ),
    )
    internal val state: StateFlow<AiEraseUiState> = _state.asStateFlow()
    private var eraseJob: Job? = null
    private var segmentationJob: Job? = null
    private var pendingReviewSourceUri: String? = null
    private var pendingReviewPrompt: String = ""
    private var pendingReviewModelId: String? = null
    private var pendingReviewEngine: AiEraseEngine? = null
    private var pendingReviewJobId: String? = null
    private var agentEditJobId: String? = null

    fun bindAgentEditJob(id: String?) { agentEditJobId = id }

    init {
        // A running ViewModel job is not durable across process death. SavedStateHandle lets
        // the next instance report an interrupted operation instead of silently losing it.
        if (interruptedOperationAt != null) savedStateHandle[KEY_OPERATION_STARTED_AT] = null
    }

    fun refreshColabConfiguration() {
        val credentials = colabCredentialStore.load()
        _state.update {
            it.copy(
                colabConfigured = credentials != null,
                colabStorageError = colabCredentialStore.initializationError ?: colabCredentialStore.readError,
            )
        }
    }

    internal fun disposeReviewBitmap(bitmap: Bitmap) {
        // A Compose Image may retain the native bitmap after the review card leaves composition.
        previewBitmapLeases.markRendererOwned(bitmap)
        previewBitmapLeases.disposeWhenUnused(bitmap)
    }

    internal fun disposePreviewBitmap(bitmap: Bitmap) {
        // Compose's painter/display list may outlive the composition's onDispose callback.
        // Do not recycle a bitmap that has been rendered; let Android reclaim it once unreachable.
        previewBitmapLeases.markRendererOwned(bitmap)
        previewBitmapLeases.disposeWhenUnused(bitmap)
    }

    /**
     * Requests a text-prompted region proposal from the pinned CLIPSeg Space. This is deliberately
     * separate from opening the editor: callers invoke it only after the user confirms the upload.
     * The returned bitmap is an alpha-only selection overlay, not an edited photo.
     */
    fun findRegion(original: Bitmap, regionPrompt: String) {
        val target = ClipSegRequestPolicy.normalizeRegionPrompt(regionPrompt)
        if (target == null) {
            _state.update { it.copy(segmentationError = "Enter a short target description, such as 'the dress'.") }
            return
        }
        if (_state.value.isProcessing || _state.value.isSegmenting || eraseJob?.isActive == true) return

        segmentationJob?.cancel()
        previewBitmapLeases.retain(original)
        _state.update { it.copy(isSegmenting = true, segmentationError = null, segmentationMask = null) }
        val job = viewModelScope.launch(Dispatchers.IO) {
            var preview: Bitmap? = null
            var decodedMask: Bitmap? = null
            var outputMask: Bitmap? = null
            try {
                val scale = minOf(1f, MAX_SEGMENTATION_PREVIEW_EDGE.toFloat() / maxOf(original.width, original.height))
                val width = (original.width * scale).roundToInt().coerceAtLeast(1)
                val height = (original.height * scale).roundToInt().coerceAtLeast(1)
                preview = if (width == original.width && height == original.height) original
                    else Bitmap.createScaledBitmap(original, width, height, true)
                val segmentationPreview = requireNotNull(preview)
                val imageBytes = ByteArrayOutputStream().use { output ->
                    check(segmentationPreview.compress(Bitmap.CompressFormat.JPEG, SEGMENTATION_JPEG_QUALITY, output)) {
                        "Aura couldn't prepare a private, metadata-free preview for region detection."
                    }
                    output.toByteArray().also { bytes ->
                        require(bytes.isNotEmpty() && bytes.size <= MAX_SEGMENTATION_UPLOAD_BYTES) {
                            "The resized preview exceeds CLIPSeg's upload limit."
                        }
                    }
                }
                val maskBytes = clipSegClient.createMask(imageBytes, target, width, height)
                currentCoroutineContext().ensureActive()
                decodedMask = BitmapFactory.decodeByteArray(maskBytes, 0, maskBytes.size)
                    ?: error("CLIPSeg returned a mask that Android couldn't decode.")
                outputMask = createAlphaRegionMask(requireNotNull(decodedMask))
                withContext(Dispatchers.Main) {
                    _state.update {
                        it.copy(isSegmenting = false, segmentationError = null, segmentationMask = outputMask)
                    }
                    outputMask = null
                }
                // Ownership transfers to StateFlow/Compose. Its DisposableEffect marks the bitmap
                // renderer-owned, so it is never recycled while a painter may still draw it.
                outputMask = null
            } catch (cancelled: CancellationException) {
                withContext(NonCancellable + Dispatchers.Main) {
                    _state.update { it.copy(isSegmenting = false, segmentationError = null) }
                }
                throw cancelled
            } catch (error: Exception) {
                Timber.w(error, "CLIPSeg region proposal failed")
                withContext(Dispatchers.Main) {
                    _state.update {
                        it.copy(
                            isSegmenting = false,
                            segmentationError = error.message ?: "Aura couldn't identify that region.",
                            segmentationMask = null,
                        )
                    }
                }
            } finally {
                if (preview != null && preview !== original && !preview.isRecycled) preview.recycle()
                decodedMask?.takeUnless { it.isRecycled }?.recycle()
                outputMask?.takeUnless { it.isRecycled }?.recycle()
                previewBitmapLeases.release(original)
            }
        }
        segmentationJob = job
        job.invokeOnCompletion { if (segmentationJob === job) segmentationJob = null }
    }

    private fun createAlphaRegionMask(grayscaleMask: Bitmap): Bitmap {
        val pixelsPerRow = IntArray(grayscaleMask.width)
        val outputRow = IntArray(grayscaleMask.width)
        val output = Bitmap.createBitmap(grayscaleMask.width, grayscaleMask.height, Bitmap.Config.ARGB_8888)
        var hasSelectedRegion = false
        try {
            for (y in 0 until grayscaleMask.height) {
                grayscaleMask.getPixels(pixelsPerRow, 0, grayscaleMask.width, 0, y, grayscaleMask.width, 1)
                val alphaPixels = ClipSegMaskPixelPolicy.toAlphaMaskPixels(pixelsPerRow)
                if (!hasSelectedRegion && alphaPixels.any { it != 0 }) hasSelectedRegion = true
                alphaPixels.copyInto(outputRow)
                output.setPixels(outputRow, 0, grayscaleMask.width, 0, y, grayscaleMask.width, 1)
            }
            check(hasSelectedRegion) {
                "CLIPSeg didn't find that region. Try a different target phrase or paint it manually."
            }
            return output
        } catch (error: Exception) {
            if (!output.isRecycled) output.recycle()
            throw error
        }
    }

    fun cancelSegmentation() {
        segmentationJob?.cancel()
    }

    fun clearSegmentationMask() {
        segmentationJob?.cancel()
        _state.update { it.copy(isSegmenting = false, segmentationError = null, segmentationMask = null) }
    }

    internal fun detectText(bitmap: Bitmap, onDetected: (List<NormalizedTextRect>) -> Unit) {
        previewBitmapLeases.retain(bitmap)
        val detectionJob = viewModelScope.launch(Dispatchers.IO) {
            val result = runCatching {
                val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
                try {
                    suspendCancellableCoroutine { continuation ->
                        recognizer.process(InputImage.fromBitmap(bitmap, 0))
                            .addOnSuccessListener { visionText ->
                                val rects = visionText.textBlocks.mapNotNull { block ->
                                    block.boundingBox?.let { bounds ->
                                        NormalizedTextRect(
                                            left = (bounds.left.toFloat() / bitmap.width).coerceIn(0f, 1f),
                                            top = (bounds.top.toFloat() / bitmap.height).coerceIn(0f, 1f),
                                            right = (bounds.right.toFloat() / bitmap.width).coerceIn(0f, 1f),
                                            bottom = (bounds.bottom.toFloat() / bitmap.height).coerceIn(0f, 1f),
                                        )
                                    }
                                }
                                if (continuation.isActive) continuation.resume(rects)
                            }
                            .addOnFailureListener { error ->
                                if (continuation.isActive) continuation.resumeWithException(error)
                            }
                        continuation.invokeOnCancellation { recognizer.close() }
                    }
                } finally {
                    recognizer.close()
                }
            }
            withContext(Dispatchers.Main) {
                result.onSuccess(onDetected).onFailure { error ->
                    Timber.w(error, "On-device text detection failed")
                    _state.update { it.copy(error = error.message ?: "Aura couldn't detect text in this photo.") }
                }
            }
        }
        detectionJob.invokeOnCompletion { previewBitmapLeases.release(bitmap) }
    }

    /**
     * The caller transfers ownership of [mask] to this function. Both execution paths save a
     * separate MediaStore derivative and a Room version record; neither path writes to the source.
     * Cloud execution is explicit and never falls back to the local model after a remote failure.
     */
    fun applyErase(
        sourceUri: String,
        original: Bitmap,
        mask: Bitmap,
        prompt: String,
        engine: AiEraseEngine,
    ) {
        if (_state.value.isProcessing || _state.value.reviewBitmap != null) {
            if (!mask.isRecycled) mask.recycle()
            return
        }
        val credentials = if (engine == AiEraseEngine.COLAB_GPU) colabCredentialStore.load() else null
        val colabConfigured = credentials != null
        if (engine == AiEraseEngine.COLAB_GPU &&
            !AiEraseEngineRules.canRun(engine, localModelReady = false, colabConfigured = colabConfigured)
        ) {
            if (!mask.isRecycled) mask.recycle()
            val message = when (engine) {
                AiEraseEngine.ON_DEVICE -> "Download the LaMa inpainting model from Aura Agent first."
                AiEraseEngine.COLAB_GPU -> "Connect the Colab bridge in Aura Agent before using Cloud GPU."
            }
            val storageError = if (engine == AiEraseEngine.COLAB_GPU) {
                colabCredentialStore.initializationError ?: colabCredentialStore.readError
            } else null
            _state.update {
                it.copy(
                    error = storageError ?: message,
                    savedVersionUri = null,
                    colabStorageError = storageError,
                )
            }
            return
        }
        val operationJobId = operationJobStore.start(
            operation = "AI_ERASE",
            sourceContentUri = sourceUri,
            message = "Preparing the reviewed mask",
        )
        pendingReviewJobId = operationJobId
        savedStateHandle[KEY_OPERATION_STARTED_AT] = System.currentTimeMillis()
        _state.update { it.copy(isProcessing = true, error = null, savedVersionUri = null, reviewBitmap = null) }
        previewBitmapLeases.retain(original)
        val processingJob = viewModelScope.launch(Dispatchers.IO) {
            var output: Bitmap? = null
            operationJobStore.markRunning(operationJobId, "Running AI inpainting")
            try {
                if (engine == AiEraseEngine.ON_DEVICE) {
                    agentEditJobId?.let { editId ->
                        check(agentEditJobRepository.markProcessing(editId, providerId = "local-lama")) {
                            "The edit request is no longer approved. Reopen it from Aura Agent."
                        }
                    }
                }
                val (editedBitmap, modelId) = when (engine) {
                    AiEraseEngine.ON_DEVICE -> {
                        val model = modelManager.modelFile(AgentModelCatalog.INPAINTING.id)
                            ?: error("Download the LaMa inpainting model from Aura Agent first.")
                        AiEraseProcessor.erase(original, mask, model) to AgentModelCatalog.INPAINTING.id
                    }
                    AiEraseEngine.COLAB_GPU -> {
                        val savedCredentials = credentials
                            ?: error("Colab credentials are missing. Reconnect in Aura Agent and try again.")
                        val imageBytes = encodeForColab(
                            bitmap = original,
                            format = Bitmap.CompressFormat.JPEG,
                            quality = 94,
                            maxBytes = ColabBridgeClient.MAX_UPLOAD_BYTES,
                            errorMessage = "The selected image could not be prepared for Colab.",
                        )
                        val maskBytes = encodeForColab(
                            bitmap = mask,
                            format = Bitmap.CompressFormat.PNG,
                            quality = 100,
                            maxBytes = ColabBridgeClient.MAX_UPLOAD_BYTES,
                            errorMessage = "The reviewed mask could not be prepared for Colab.",
                        )
                        val remotePrompt = prompt.takeIf(String::isNotBlank)?.take(2_000)
                            ?: "Remove the content inside the reviewed mask and naturally reconstruct the surrounding image."
                        val sourceDigest = AgentRemoteUploadApprovalPolicy.sha256(imageBytes)
                        val maskDigest = AgentRemoteUploadApprovalPolicy.sha256(maskBytes)
                        val effectDigest = AgentRemoteUploadApprovalPolicy.effectDigest(
                            "image.object_inpaint",
                            remotePrompt,
                            original.width.toString(),
                            original.height.toString(),
                            maskDigest,
                        )
                        val uploadBytes = imageBytes.size.toLong() + maskBytes.size.toLong()
                        val approval = AgentRemoteUploadApprovalPolicy.issue(
                            operationId = agentEditJobId ?: operationJobId,
                            providerId = "colab-ai-erase",
                            sourceSha256 = sourceDigest,
                            effectSha256 = effectDigest,
                            maxUploadBytes = uploadBytes,
                        )
                        if (agentEditJobId != null) {
                            check(agentEditJobRepository.recordCloudApproval(agentEditJobId!!, approval)) {
                                "Exact Cloud upload approval could not be recorded. Nothing was uploaded."
                            }
                            check(agentEditJobRepository.markProcessing(
                                agentEditJobId!!,
                                providerId = "colab-ai-erase",
                                remoteApproval = approval,
                                actualUploadBytes = uploadBytes,
                            )) { "The upload approval expired or no longer matches this image and reviewed mask. Review and apply again." }
                        } else {
                            check(AgentRemoteUploadApprovalPolicy.matches(
                                approval, operationJobId, "colab-ai-erase", uploadBytes,
                            )) { "The Cloud upload approval is no longer valid. Review and apply again." }
                        }
                        val response = colabBridgeClient.executeInpaint(
                            baseUrl = savedCredentials.baseUrl,
                            token = savedCredentials.token,
                            prompt = remotePrompt,
                            imageBytes = imageBytes,
                            maskBytes = maskBytes,
                        )
                        decodeColabResult(response, original.width, original.height) to COLAB_MODEL_ID
                    }
                }
                currentCoroutineContext().ensureActive()
                agentEditJobId?.let { editId ->
                    check(agentEditJobRepository.markPreviewReady(editId, null)) {
                        "The result was generated, but Aura couldn't save its review state."
                    }
                }
                pendingReviewSourceUri = sourceUri
                pendingReviewPrompt = prompt.take(2_000)
                pendingReviewModelId = modelId
                pendingReviewEngine = engine
                operationJobStore.awaitingReview(operationJobId)
                withContext(Dispatchers.Main) {
                    savedStateHandle[KEY_OPERATION_STARTED_AT] = null
                    _state.update {
                        it.copy(
                            isProcessing = false,
                            error = null,
                            savedVersionUri = null,
                            reviewBitmap = editedBitmap,
                            colabConfigured = colabCredentialStore.load() != null,
                            colabStorageError = colabCredentialStore.initializationError ?: colabCredentialStore.readError,
                        )
                    }
                }
                // Ownership transfers to the review state. The Compose preview is responsible for
                // marking it renderer-owned before it disappears; never recycle it in this job.
                output = null
            } catch (cancelled: CancellationException) {
                agentEditJobId?.let { editId -> runCatching { agentEditJobRepository.cancel(editId) } }
                operationJobStore.cancel(operationJobId, "AI Erase cancelled before saving")
                withContext(NonCancellable + Dispatchers.Main) {
                    savedStateHandle[KEY_OPERATION_STARTED_AT] = null
                    if (_state.value.isProcessing) {
                        _state.update {
                            it.copy(
                                isProcessing = false,
                                error = "The erase operation was cancelled before a version was saved. The original photo is unchanged.",
                                savedVersionUri = null,
                            )
                        }
                    }
                }
                throw cancelled
            } catch (error: Exception) {
                agentEditJobId?.let { editId -> runCatching { agentEditJobRepository.fail(editId, error.message ?: "AI erase failed") } }
                operationJobStore.fail(operationJobId, error.message ?: "AI erase failed")
                Timber.e(error, "AI erase failed using %s", engine.name)
                withContext(Dispatchers.Main) {
                    savedStateHandle[KEY_OPERATION_STARTED_AT] = null
                    _state.update {
                        it.copy(
                            isProcessing = false,
                            error = error.message ?: "Aura couldn't remove the selected area.",
                            savedVersionUri = null,
                            colabConfigured = colabCredentialStore.load() != null,
                            colabStorageError = colabCredentialStore.initializationError ?: colabCredentialStore.readError,
                        )
                    }
                }
            } finally {
                if (!mask.isRecycled) mask.recycle()
                output?.recycle()
            }
        }
        eraseJob = processingJob
        processingJob.invokeOnCompletion {
            if (eraseJob === processingJob) eraseJob = null
            if (!mask.isRecycled) mask.recycle()
            previewBitmapLeases.release(original)
        }
    }


    /** Saves a generated result only after the user has reviewed and accepted it. */
    fun acceptResult() {
        val bitmap = _state.value.reviewBitmap ?: return
        val sourceUri = pendingReviewSourceUri ?: return
        val modelId = pendingReviewModelId ?: return
        val engine = pendingReviewEngine ?: return
        if (_state.value.isProcessing || eraseJob?.isActive == true) return
        val jobId = pendingReviewJobId?.takeUnless { operationJobStore.get(it)?.status?.isTerminal == true }
            ?: operationJobStore.start("AI_ERASE_SAVE", sourceUri, "Saving reviewed erase result").also { pendingReviewJobId = it }
        _state.update { it.copy(isProcessing = true, error = null) }
        val saveJob = viewModelScope.launch(Dispatchers.IO) {
            var savedUri: Uri? = null
            operationJobStore.markRunning(jobId, "Saving reviewed AI Erase result")
            try {
                savedUri = saveNewCopy(bitmap, engine, jobId)
                try {
                    mediaVersionDao.insertVersion(
                        MediaVersionEntity(
                            sourceContentUri = sourceUri,
                            versionContentUri = savedUri.toString(),
                            operation = if (AiEraseRequestRules.shouldAutoDetectText(pendingReviewPrompt)) "TEXT_ERASE" else "AI_ERASE",
                            prompt = pendingReviewPrompt,
                            modelId = modelId,
                            createdAtEpochMillis = System.currentTimeMillis(),
                        ),
                    )
                } catch (error: Exception) {
                    runCatching { context.contentResolver.delete(requireNotNull(savedUri), null, null) }
                    savedUri = null
                    throw error
                }
                val completedUri = requireNotNull(savedUri).toString()
                withContext(Dispatchers.Main) {
                    _state.update {
                        it.copy(
                            isProcessing = false,
                            error = null,
                            savedVersionUri = completedUri,
                            reviewBitmap = null,
                            colabConfigured = colabCredentialStore.load() != null,
                            colabStorageError = colabCredentialStore.initializationError ?: colabCredentialStore.readError,
                        )
                    }
                    pendingReviewSourceUri = null
                    pendingReviewPrompt = ""
                    pendingReviewModelId = null
                    pendingReviewEngine = null
                    pendingReviewJobId = null
                }
                operationJobStore.succeed(jobId, "Reviewed AI Erase result saved")
            } catch (cancelled: CancellationException) {
                operationJobStore.cancel(jobId, "Saving reviewed result cancelled")
                savedUri?.let { uri -> runCatching { context.contentResolver.delete(uri, null, null) } }
                withContext(NonCancellable + Dispatchers.Main) {
                    if (_state.value.isProcessing) {
                        _state.update { it.copy(isProcessing = false, error = "Saving was cancelled. Review the result and try again.") }
                    }
                }
                throw cancelled
            } catch (error: Exception) {
                operationJobStore.fail(jobId, error.message ?: "Unable to save reviewed AI erase output")
                Timber.e(error, "Unable to save reviewed AI erase output")
                withContext(Dispatchers.Main) {
                    _state.update { it.copy(isProcessing = false, error = error.message ?: "Aura couldn't save the reviewed result. The result is still available to review.") }
                }
            }
        }
        eraseJob = saveJob
        saveJob.invokeOnCompletion { if (eraseJob === saveJob) eraseJob = null }
    }

    /** Discards an unaccepted result and returns to mask editing without changing the source. */
    fun discardResult() {
        if (_state.value.isProcessing) return
        _state.update { it.copy(reviewBitmap = null, error = null, savedVersionUri = null) }
        pendingReviewSourceUri = null
        pendingReviewPrompt = ""
        pendingReviewModelId = null
        pendingReviewEngine = null
        pendingReviewJobId?.let { operationJobStore.cancel(it, "AI Erase result discarded by user") }
        pendingReviewJobId = null
    }

    /** Cancels both local work and the underlying Colab HTTP call. */
    fun cancelProcessing() {
        eraseJob?.cancel()
        pendingReviewJobId?.let { operationJobStore.cancel(it, "AI Erase cancelled") }
    }

    /**
     * Leaves the editor without retaining a pending result in the screen workflow state.
     * The Compose review effect releases the renderer-owned bitmap when reviewBitmap becomes null.
     */
    fun leaveScreen() {
        eraseJob?.cancel()
        segmentationJob?.cancel()
        segmentationJob = null
        eraseJob = null
        pendingReviewJobId?.let { operationJobStore.cancel(it, "AI Erase screen closed") }
        pendingReviewJobId = null
        pendingReviewSourceUri = null
        pendingReviewPrompt = ""
        pendingReviewModelId = null
        pendingReviewEngine = null
        _state.update {
            it.copy(
                isProcessing = false,
                isSegmenting = false,
                segmentationError = null,
                segmentationMask = null,
                reviewBitmap = null,
                error = null,
                savedVersionUri = null,
            )
        }
    }

    override fun onCleared() {
        eraseJob?.cancel()
        segmentationJob?.cancel()
        eraseJob = null
        segmentationJob = null
        _state.value.reviewBitmap?.let(::disposeReviewBitmap)
        _state.value.segmentationMask?.let(::disposePreviewBitmap)
        super.onCleared()
    }

    private fun encodeForColab(
        bitmap: Bitmap,
        format: Bitmap.CompressFormat,
        quality: Int,
        maxBytes: Int,
        errorMessage: String,
    ): ByteArray = ByteArrayOutputStream().use { output ->
        check(bitmap.compress(format, quality, output)) { errorMessage }
        output.toByteArray().also { bytes ->
            require(bytes.isNotEmpty() && bytes.size <= maxBytes) {
                "The selected image or mask exceeds Colab's 15 MB per-file upload limit."
            }
        }
    }

    private fun decodeColabResult(bytes: ByteArray, sourceWidth: Int, sourceHeight: Int): Bitmap {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        ColabInpaintOutputRules.requireMatchingDimensions(
            sourceWidth = sourceWidth,
            sourceHeight = sourceHeight,
            outputWidth = bounds.outWidth,
            outputHeight = bounds.outHeight,
        )
        return BitmapFactory.decodeByteArray(
            bytes,
            0,
            bytes.size,
            BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.ARGB_8888 },
        ) ?: error("Colab returned an image that Android couldn't decode.")
    }

    fun clearResult() { _state.update { it.copy(error = null, savedVersionUri = null) } }

    private fun saveNewCopy(bitmap: Bitmap, engine: AiEraseEngine, jobId: String): Uri {
        val resolver = context.contentResolver
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val imageFormat = ExportImageFormatPolicy.forAlpha(bitmap.hasAlpha())
        val compressFormat = if (imageFormat.lossless) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG
        val values = ContentValues().apply {
            val prefix = if (engine == AiEraseEngine.COLAB_GPU) "Aura_Colab_AI_Erase" else "Aura_AI_Erase"
            put(MediaStore.Images.Media.DISPLAY_NAME, "${prefix}_${stamp}_${java.util.UUID.randomUUID().toString().take(8)}.${imageFormat.fileExtension}")
            put(MediaStore.Images.Media.MIME_TYPE, imageFormat.mimeType)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/Aura AI Edits")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
        }
        val destination = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            ?: error("Android couldn't create an edited copy in the gallery.")
        try {
            operationJobStore.recordPendingOutput(jobId, destination.toString())
            resolver.openOutputStream(destination, "w")?.use { output ->
                check(bitmap.compress(compressFormat, 95, output)) { "Aura couldn't encode the edited image." }
            } ?: error("Android couldn't open the edited image destination.")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val ready = ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }
                check(resolver.update(destination, ready, null, null) > 0) {
                    "Android couldn't publish the edited image in the gallery."
                }
            }
            operationJobStore.recordPublishedOutput(jobId, destination.toString())
            return destination
        } catch (error: Exception) {
            runCatching { resolver.delete(destination, null, null) }
            throw error
        }
    }

    private companion object {
        const val MAX_SEGMENTATION_PREVIEW_EDGE = 1_024
        const val MAX_SEGMENTATION_UPLOAD_BYTES = 8 * 1024 * 1024
        const val SEGMENTATION_JPEG_QUALITY = 86
        const val COLAB_MODEL_ID = "colab-remote-inpainting"
        const val KEY_OPERATION_STARTED_AT = "ai_erase_operation_started_at"
    }
}
