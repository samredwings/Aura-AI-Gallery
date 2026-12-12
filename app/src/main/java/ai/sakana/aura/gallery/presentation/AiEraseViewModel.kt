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
import ai.sakana.aura.gallery.data.agent.AgentModelManager
import ai.sakana.aura.gallery.data.agent.ColabBridgeClient
import ai.sakana.aura.gallery.data.agent.ColabBridgeCredentialStore
import ai.sakana.aura.gallery.data.agent.AiEraseProcessor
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
    val colabConfigured: Boolean = false,
    val colabStorageError: String? = null,
)

@HiltViewModel
class AiEraseViewModel @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val savedStateHandle: SavedStateHandle,
    private val modelManager: AgentModelManager,
    private val colabBridgeClient: ColabBridgeClient,
    private val mediaVersionDao: MediaVersionDao,
    private val colabCredentialStore: ColabBridgeCredentialStore,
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

    internal fun disposePreviewBitmap(bitmap: Bitmap) {
        // Compose's painter/display list may outlive the composition's onDispose callback.
        // Do not recycle a bitmap that has been rendered; let Android reclaim it once unreachable.
        previewBitmapLeases.markRendererOwned(bitmap)
        previewBitmapLeases.disposeWhenUnused(bitmap)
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
        if (_state.value.isProcessing) {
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
        savedStateHandle[KEY_OPERATION_STARTED_AT] = System.currentTimeMillis()
        _state.update { it.copy(isProcessing = true, error = null, savedVersionUri = null) }
        previewBitmapLeases.retain(original)
        val processingJob = viewModelScope.launch(Dispatchers.IO) {
            var output: Bitmap? = null
            try {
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
                        val response = colabBridgeClient.executeInpaint(
                            baseUrl = savedCredentials.baseUrl,
                            token = savedCredentials.token,
                            prompt = prompt.takeIf(String::isNotBlank)?.take(2_000)
                                ?: "Remove the content inside the reviewed mask and naturally reconstruct the surrounding image.",
                            imageBytes = imageBytes,
                            maskBytes = maskBytes,
                        )
                        decodeColabResult(response, original.width, original.height) to COLAB_MODEL_ID
                    }
                }
                output = editedBitmap
                currentCoroutineContext().ensureActive()
                val savedUri = saveNewCopy(editedBitmap, engine)
                try {
                    mediaVersionDao.insertVersion(
                        MediaVersionEntity(
                            sourceContentUri = sourceUri,
                            versionContentUri = savedUri.toString(),
                            operation = if (AiEraseRequestRules.shouldAutoDetectText(prompt)) "TEXT_ERASE" else "AI_ERASE",
                            prompt = prompt.take(2_000),
                            modelId = modelId,
                            createdAtEpochMillis = System.currentTimeMillis(),
                        ),
                    )
                } catch (error: Exception) {
                    runCatching { context.contentResolver.delete(savedUri, null, null) }
                    throw error
                }
                withContext(Dispatchers.Main) {
                    savedStateHandle[KEY_OPERATION_STARTED_AT] = null
                    _state.update {
                        it.copy(
                            isProcessing = false,
                            error = null,
                            savedVersionUri = savedUri.toString(),
                            colabConfigured = colabCredentialStore.load() != null,
                            colabStorageError = colabCredentialStore.initializationError ?: colabCredentialStore.readError,
                        )
                    }
                }
            } catch (cancelled: CancellationException) {
                withContext(NonCancellable + Dispatchers.Main) {
                    savedStateHandle[KEY_OPERATION_STARTED_AT] = null
                    _state.update {
                        it.copy(
                            isProcessing = false,
                            error = "The erase operation was cancelled before a version was saved. The original photo is unchanged.",
                            savedVersionUri = null,
                        )
                    }
                }
                throw cancelled
            } catch (error: Exception) {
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

    /** Cancels both local work and the underlying Colab HTTP call. */
    fun cancelProcessing() {
        eraseJob?.cancel()
    }

    override fun onCleared() {
        eraseJob?.cancel()
        eraseJob = null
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

    private fun saveNewCopy(bitmap: Bitmap, engine: AiEraseEngine): Uri {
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
            resolver.openOutputStream(destination, "w")?.use { output ->
                check(bitmap.compress(compressFormat, 95, output)) { "Aura couldn't encode the edited image." }
            } ?: error("Android couldn't open the edited image destination.")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val ready = ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }
                check(resolver.update(destination, ready, null, null) > 0) {
                    "Android couldn't publish the edited image in the gallery."
                }
            }
            return destination
        } catch (error: Exception) {
            runCatching { resolver.delete(destination, null, null) }
            throw error
        }
    }

    private companion object {
        const val COLAB_MODEL_ID = "colab-remote-inpainting"
        const val KEY_OPERATION_STARTED_AT = "ai_erase_operation_started_at"
    }
}
