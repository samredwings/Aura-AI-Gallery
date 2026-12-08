package ai.sakana.aura.gallery.presentation

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import ai.sakana.aura.gallery.data.local.MediaVersionDao
import ai.sakana.aura.gallery.data.local.MediaVersionEntity
import ai.sakana.aura.gallery.data.provider.GeneratedImagePayload
import ai.sakana.aura.gallery.data.provider.HuggingFaceCredentialStore
import ai.sakana.aura.gallery.data.provider.HuggingFaceImageClient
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
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import javax.inject.Inject

data class ImageStudioUiState(
    val isGenerating: Boolean = false,
    val isTokenConfigured: Boolean = false,
    val secureStorageError: String? = null,
    val error: String? = null,
    val savedUri: String? = null,
    val status: String? = null,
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
    private val credentialStore: HuggingFaceCredentialStore,
    private val mediaVersionDao: MediaVersionDao,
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

        _state.value = _state.value.copy(isGenerating = true, error = null, status = "Sending prompt to Hugging Face Inference…", savedUri = null)
        generationJob = viewModelScope.launch {
            var savedUri: Uri? = null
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
                savedUri = withContext(Dispatchers.IO) { saveGeneratedImage(payload, jobId) }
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
                _state.value = _state.value.copy(
                    isGenerating = false,
                    isTokenConfigured = true,
                    error = null,
                    savedUri = savedUri.toString(),
                    status = "Generated ${payload.width}×${payload.height} image saved to Pictures/Aura AI Generated.",
                )
            } catch (cancelled: CancellationException) {
                savedUri?.let { uri ->
                    withContext(NonCancellable + Dispatchers.IO) { context.contentResolver.delete(uri, null, null) }
                }
                throw cancelled
            } catch (error: Exception) {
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

    fun cancelGeneration() {
        generationJob?.cancel()
    }

    private fun saveGeneratedImage(payload: GeneratedImagePayload, jobId: String): Uri {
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
    }
}
