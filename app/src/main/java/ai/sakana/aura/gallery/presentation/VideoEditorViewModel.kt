package ai.sakana.aura.gallery.presentation

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Environment
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import ai.sakana.aura.gallery.data.agent.ColabBridgeClient
import ai.sakana.aura.gallery.domain.agent.AgentRemoteUploadApprovalPolicy
import ai.sakana.aura.gallery.data.operation.OperationJobStore
import ai.sakana.aura.gallery.data.local.AgentEditJobRepository
import ai.sakana.aura.gallery.data.recognition.VideoDurationResolver
import ai.sakana.aura.gallery.data.agent.ColabBridgeCredentialStore
import ai.sakana.aura.gallery.data.provider.MediaStoreVideoPublisher
import ai.sakana.aura.gallery.domain.editing.VideoEditOperation
import ai.sakana.aura.gallery.domain.editing.VideoEditRequestRules
import ai.sakana.aura.gallery.domain.model.MediaItem
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.io.File
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.concurrent.atomic.AtomicReference
import javax.inject.Inject

internal data class VideoEditorUiState(
    val isProcessing: Boolean = false,
    val message: String? = null,
    val error: String? = null,
    val savedVideoUri: String? = null,
    val reviewVideoPath: String? = null,
)

@HiltViewModel
class VideoEditorViewModel @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val colabBridgeClient: ColabBridgeClient,
    private val credentialStore: ColabBridgeCredentialStore,
    private val operationJobStore: OperationJobStore,
    private val videoPublisher: MediaStoreVideoPublisher,
    private val agentEditJobRepository: AgentEditJobRepository,
) : ViewModel() {
    private val _state = MutableStateFlow(VideoEditorUiState())
    internal val state: StateFlow<VideoEditorUiState> = _state.asStateFlow()
    private var processingJob: Job? = null
    private var activeOperationJobId: String? = null
    private var agentEditJobId: String? = null
    private var pendingReviewFile: File? = null
    private var pendingReviewDisplayName: String? = null
    private var pendingReviewTitle: String? = null
    private var pendingReviewOperationJobId: String? = null

    fun bindAgentEditJob(id: String?) { agentEditJobId = id }

    fun refreshConfiguration() {
        val credentials = credentialStore.load()
        _state.update {
            it.copy(
                message = when {
                    credentials != null -> "Colab GPU connected. Video processing uploads only after you apply an edit."
                    credentialStore.initializationError != null -> credentialStore.initializationError
                    credentialStore.readError != null -> credentialStore.readError
                    else -> "Connect Google Colab GPU in Aura Agent to use video tools."
                },
            )
        }
    }

    /** The caller transfers mask ownership to this operation; it is always recycled. */
    fun applyEdit(
        item: MediaItem,
        durationMillis: Long,
        operation: VideoEditOperation,
        startMillis: Long,
        endMillis: Long,
        anchorMillis: Long,
        replacementText: String,
        mask: Bitmap?,
        speedStart: Float = 0.75f,
        speedEnd: Float = 1.75f,
        audioTrackUri: String? = null,
        overlayVideoUri: String? = null,
        overlayPosition: String = "bottom_right",
        overlaySizeFraction: Float = 0.3f,
    ) {
        if (processingJob?.isActive == true || pendingReviewFile?.exists() == true) {
            mask?.takeUnless { it.isRecycled }?.recycle()
            return
        }
        val validationError = VideoEditRequestRules.validate(
            durationMillis = maxOf(durationMillis, endMillis).coerceAtMost(VideoEditRequestRules.MAX_DURATION_MS),
            startMillis = startMillis,
            endMillis = endMillis,
            operation = operation,
            hasMask = mask != null,
            replacementText = replacementText,
            anchorMillis = anchorMillis,
            speedStart = speedStart,
            speedEnd = speedEnd,
            hasAudioTrack = !audioTrackUri.isNullOrBlank(),
            hasOverlayVideo = !overlayVideoUri.isNullOrBlank(),
            overlayPosition = overlayPosition,
            overlaySizeFraction = overlaySizeFraction,
        )
        val credentials = credentialStore.load()
        if (validationError != null || credentials == null) {
            mask?.takeUnless { it.isRecycled }?.recycle()
            _state.update {
                it.copy(
                    isProcessing = false,
                    error = validationError ?: credentialStore.initializationError
                        ?: credentialStore.readError
                        ?: "Connect Colab GPU in Aura Agent before applying video edits.",
                    savedVideoUri = null,
                )
            }
            return
        }

        val operationJobId = operationJobStore.start("VIDEO_EDIT:${operation.wireValue}", item.contentUri, "Preparing the selected video")
        activeOperationJobId = operationJobId
        _state.update {
            it.copy(isProcessing = true, error = null, savedVideoUri = null, reviewVideoPath = null, message = "Preparing the selected video…")
        }
        processingJob = viewModelScope.launch {
            var sourceFile: File? = null
            var maskFile: File? = null
            var audioFile: File? = null
            var overlayFile: File? = null
            var outputFile: File? = null
            val createdVideoUri = AtomicReference<Uri?>(null)
            val publishedVideoUri = AtomicReference<Uri?>(null)
            operationJobStore.markRunning(operationJobId, "Uploading and processing video")
            try {
                val sourceUri = Uri.parse(item.contentUri)
                val sourceDurationMillis = withContext(Dispatchers.IO) {
                    VideoDurationResolver.readSourceDurationMillis(context, sourceUri, durationMillis)
                } ?: throw IOException("Aura couldn't verify this video's duration. Reopen the clip and try again.")
                if (sourceDurationMillis > VideoEditRequestRules.MAX_DURATION_MS) {
                    throw IOException("This video is longer than Colab's 10-minute edit limit. Trim it below 10 minutes and try again.")
                }
                if (endMillis > sourceDurationMillis) {
                    throw IOException("The selected edit range exceeds the source video's duration. Reopen the clip and try again.")
                }
                sourceFile = File.createTempFile("aura-video-source-", ".mp4", context.cacheDir)
                copyUriToFile(sourceUri, sourceFile, ColabBridgeClient.MAX_VIDEO_UPLOAD_BYTES)
                currentCoroutineContext().ensureActive()

                if (mask != null) {
                    val encodedMaskFile = File.createTempFile("aura-video-mask-", ".png", context.cacheDir)
                    maskFile = encodedMaskFile
                    withContext(Dispatchers.IO) {
                        encodedMaskFile.outputStream().buffered().use { stream ->
                            check(mask.compress(Bitmap.CompressFormat.PNG, 100, stream)) {
                                "Aura couldn't encode the selected text mask."
                            }
                        }
                    }
                }
                if (operation == VideoEditOperation.AUDIO_REPLACE) {
                    val selectedAudio = audioTrackUri?.let(Uri::parse)
                        ?: throw IOException("Choose an audio track before replacing the soundtrack.")
                    val replacementAudio = File.createTempFile("aura-replacement-audio-", ".bin", context.cacheDir)
                    audioFile = replacementAudio
                    copyUriToFile(
                        selectedAudio,
                        replacementAudio,
                        ColabBridgeClient.MAX_VIDEO_AUDIO_UPLOAD_BYTES,
                        "Choose an audio track smaller than 30 MiB.",
                    )
                }
                if (operation == VideoEditOperation.PIP_OVERLAY) {
                    val selectedOverlay = overlayVideoUri?.let(Uri::parse)
                        ?: throw IOException("Choose a second video for the picture-in-picture overlay.")
                    val overlay = File.createTempFile("aura-pip-overlay-", ".mp4", context.cacheDir)
                    overlayFile = overlay
                    copyUriToFile(
                        selectedOverlay,
                        overlay,
                        ColabBridgeClient.MAX_PIP_OVERLAY_UPLOAD_BYTES,
                        "Choose an overlay video smaller than 60 MiB.",
                    )
                }
                currentCoroutineContext().ensureActive()
                val (sourceDigest, maskDigest, audioDigest, overlayDigest) = withContext(Dispatchers.IO) {
                    val source = AgentRemoteUploadApprovalPolicy.sha256(requireNotNull(sourceFile))
                    val reviewedMask = maskFile?.let { AgentRemoteUploadApprovalPolicy.sha256(it) }
                        ?: AgentRemoteUploadApprovalPolicy.sha256("no-mask".toByteArray())
                    val replacementAudio = audioFile?.let { AgentRemoteUploadApprovalPolicy.sha256(it) }
                        ?: AgentRemoteUploadApprovalPolicy.sha256("no-audio".toByteArray())
                    val overlayVideo = overlayFile?.let { AgentRemoteUploadApprovalPolicy.sha256(it) }
                        ?: AgentRemoteUploadApprovalPolicy.sha256("no-overlay".toByteArray())
                    listOf(source, reviewedMask, replacementAudio, overlayVideo)
                }
                val effectDigest = AgentRemoteUploadApprovalPolicy.effectDigest(
                    "video." + operation.wireValue,
                    startMillis.toString(),
                    endMillis.toString(),
                    anchorMillis.toString(),
                    replacementText,
                    speedStart.toString(),
                    speedEnd.toString(),
                    overlayPosition,
                    overlaySizeFraction.toString(),
                    maskDigest,
                    audioDigest,
                    overlayDigest,
                )
                val uploadBytes = listOfNotNull(sourceFile, maskFile, audioFile, overlayFile)
                    .sumOf { it.length() }
                val approval = AgentRemoteUploadApprovalPolicy.issue(
                    operationId = agentEditJobId ?: operationJobId,
                    providerId = "colab-video",
                    sourceSha256 = sourceDigest,
                    effectSha256 = effectDigest,
                    maxUploadBytes = uploadBytes,
                )
                if (agentEditJobId != null) {
                    check(agentEditJobRepository.recordCloudApproval(agentEditJobId!!, approval)) {
                        "Exact Cloud upload approval could not be recorded. The video was not uploaded."
                    }
                    check(agentEditJobRepository.markProcessing(
                        agentEditJobId!!,
                        providerId = "colab-video",
                        remoteApproval = approval,
                        actualUploadBytes = uploadBytes,
                    )) { "The upload approval expired or no longer matches this video and edit settings. Review and apply again." }
                } else {
                    check(AgentRemoteUploadApprovalPolicy.matches(
                        approval, operationJobId, "colab-video", uploadBytes,
                    )) { "The Cloud upload approval is no longer valid. Review and apply again." }
                }
                outputFile = File.createTempFile("aura-video-output-", ".mp4", context.cacheDir)
                _state.update { it.copy(message = "Uploading securely to your Colab GPU…") }
                colabBridgeClient.executeVideoEdit(
                    baseUrl = credentials.baseUrl,
                    token = credentials.token,
                    videoFile = sourceFile,
                    operation = operation.wireValue,
                    maskFile = maskFile,
                    startMillis = startMillis,
                    endMillis = endMillis,
                    anchorMillis = anchorMillis,
                    replacementText = replacementText,
                    outputFile = outputFile,
                    speedStart = speedStart,
                    speedEnd = speedEnd,
                    audioFile = audioFile,
                    overlayFile = overlayFile,
                    overlayPosition = overlayPosition,
                    overlaySize = overlaySizeFraction,
                )
                currentCoroutineContext().ensureActive()
                val readyFile = requireNotNull(outputFile)
                check(readyFile.isFile && readyFile.length() >= 12L) {
                    "Colab returned an empty or incomplete MP4. Nothing was added to the gallery."
                }
                agentEditJobId?.let { editId ->
                    check(agentEditJobRepository.markPreviewReady(editId, null)) {
                        "The edited video is ready, but Aura couldn't persist the review state."
                    }
                }
                val now = System.currentTimeMillis()
                val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date(now))
                pendingReviewFile = readyFile
                pendingReviewDisplayName = "Aura_${operation.wireValue}_${stamp}_${UUID.randomUUID().toString().take(8)}.mp4"
                pendingReviewTitle = "Aura ${operation.title}"
                pendingReviewOperationJobId = operationJobId
                operationJobStore.awaitingReview(operationJobId, "Edited video ready — review before saving")
                _state.update {
                    it.copy(
                        isProcessing = false,
                        error = null,
                        message = "Review the edited video. The original is unchanged; nothing has been added to the gallery yet.",
                        reviewVideoPath = readyFile.absolutePath,
                        savedVideoUri = null,
                    )
                }
                // The review state now owns this file; the finally block must not delete it.
                outputFile = null
            } catch (cancelled: CancellationException) {
                val completedUri = publishedVideoUri.get()
                if (completedUri != null) {
                    // The MP4 is already published. Cancellation at the IO return boundary
                    // must not delete the completed gallery item.
                    operationJobStore.succeed(operationJobId, "Edited video saved")
                    withContext(NonCancellable + Dispatchers.Main) {
                        _state.update {
                            it.copy(
                                isProcessing = false,
                                message = "Edited video saved. The original is unchanged.",
                                error = null,
                                savedVideoUri = completedUri.toString(),
                            )
                        }
                    }
                } else {
                    agentEditJobId?.let { editId -> runCatching { agentEditJobRepository.cancel(editId) } }
                    operationJobStore.cancel(operationJobId, "Video edit cancelled")
                    createdVideoUri.get()?.let { uri ->
                        withContext(NonCancellable + Dispatchers.IO) {
                            context.contentResolver.delete(uri, null, null)
                        }
                    }
                    withContext(NonCancellable + Dispatchers.Main) {
                        _state.update {
                            it.copy(
                                isProcessing = false,
                                message = null,
                                error = "Video processing was cancelled. The original video is unchanged.",
                                savedVideoUri = null,
                            )
                        }
                    }
                }
                throw cancelled
            } catch (error: Exception) {
                val completedUri = publishedVideoUri.get()
                if (completedUri != null) {
                    Timber.e(error, "Aura video edit saved, but a later completion step failed: %s", operation.wireValue)
                    operationJobStore.succeed(operationJobId, "Edited video saved")
                    _state.update {
                        it.copy(
                            isProcessing = false,
                            message = "Edited video saved. The original is unchanged.",
                            error = null,
                            savedVideoUri = completedUri.toString(),
                        )
                    }
                } else {
                    agentEditJobId?.let { editId -> runCatching { agentEditJobRepository.fail(editId, error.message ?: "Video edit failed") } }
                    operationJobStore.fail(operationJobId, error.message ?: "Video edit failed")
                    Timber.e(error, "Aura video edit failed: %s", operation.wireValue)
                    createdVideoUri.get()?.let { uri -> runCatching { context.contentResolver.delete(uri, null, null) } }
                    _state.update {
                        it.copy(
                            isProcessing = false,
                            message = null,
                            error = error.message ?: "Aura couldn't process this video.",
                            savedVideoUri = null,
                        )
                    }
                }
            } finally {
                mask?.takeUnless { it.isRecycled }?.recycle()
                sourceFile?.delete()
                maskFile?.delete()
                audioFile?.delete()
                overlayFile?.delete()
                outputFile?.delete()
            }
        }
    }

    /** Publishes only the result the user has reviewed in the temporary preview. */
    fun saveReviewedResult() {
        val previewFile = pendingReviewFile?.takeIf { it.isFile && it.length() >= 12L }
        if (previewFile == null || _state.value.isProcessing) {
            if (previewFile == null) _state.update { it.copy(error = "The review preview is no longer available. Run the edit again.") }
            return
        }
        val operationId = pendingReviewOperationJobId
            ?.takeIf { operationJobStore.get(it)?.status?.isTerminal != true }
            ?: operationJobStore.start("VIDEO_EDIT_REVIEW", message = "Saving reviewed video")
                .also { pendingReviewOperationJobId = it; activeOperationJobId = it }
        val displayName = pendingReviewDisplayName ?: "Aura_Reviewed_${UUID.randomUUID().toString().take(8)}.mp4"
        val title = pendingReviewTitle ?: "Aura Edited Video"
        _state.update { it.copy(isProcessing = true, error = null, message = "Saving the reviewed video as a new copy…") }
        processingJob = viewModelScope.launch {
            val createdUri = AtomicReference<Uri?>(null)
            val publishedUri = AtomicReference<Uri?>(null)
            operationJobStore.markRunning(operationId, "Publishing reviewed video")
            try {
                val savedUri = videoPublisher.save(
                    sourceFile = previewFile,
                    displayName = displayName,
                    relativePath = "${Environment.DIRECTORY_MOVIES}/Aura AI Edits",
                    title = title,
                    onCreated = { uri ->
                        createdUri.set(uri)
                        operationJobStore.recordPendingOutput(operationId, uri.toString())
                    },
                    onPublished = { uri ->
                        publishedUri.set(uri)
                        operationJobStore.recordPublishedOutput(operationId, uri.toString())
                    },
                )
                publishedUri.set(savedUri)
                currentCoroutineContext().ensureActive()
                operationJobStore.succeed(operationId, "Reviewed video saved as a new copy")
                previewFile.delete()
                pendingReviewFile = null
                pendingReviewDisplayName = null
                pendingReviewTitle = null
                pendingReviewOperationJobId = null
                activeOperationJobId = null
                _state.update {
                    it.copy(
                        isProcessing = false,
                        error = null,
                        message = "Reviewed video saved. The original is unchanged.",
                        reviewVideoPath = null,
                        savedVideoUri = savedUri.toString(),
                    )
                }
            } catch (cancelled: CancellationException) {
                val completed = publishedUri.get()
                if (completed != null) {
                    operationJobStore.succeed(operationId, "Reviewed video saved")
                    withContext(NonCancellable + Dispatchers.Main) {
                        previewFile.delete()
                        pendingReviewFile = null
                        pendingReviewDisplayName = null
                        pendingReviewTitle = null
                        pendingReviewOperationJobId = null
                        activeOperationJobId = null
                        _state.update {
                            it.copy(
                                isProcessing = false,
                                error = null,
                                message = "Reviewed video saved. The original is unchanged.",
                                reviewVideoPath = null,
                                savedVideoUri = completed.toString(),
                            )
                        }
                    }
                } else {
                    operationJobStore.cancel(operationId, "Saving reviewed video cancelled")
                    createdUri.get()?.let { uri -> withContext(NonCancellable + Dispatchers.IO) { context.contentResolver.delete(uri, null, null) } }
                    if (pendingReviewFile === previewFile && previewFile.isFile) {
                        _state.update { it.copy(isProcessing = false, error = "Saving was cancelled. The review preview is still available.", reviewVideoPath = previewFile.absolutePath) }
                    } else {
                        _state.update { it.copy(isProcessing = false, reviewVideoPath = null) }
                    }
                }
                throw cancelled
            } catch (error: Exception) {
                val completed = publishedUri.get()
                if (completed != null) {
                    operationJobStore.succeed(operationId, "Reviewed video saved")
                    previewFile.delete()
                    pendingReviewFile = null
                    pendingReviewDisplayName = null
                    pendingReviewTitle = null
                    pendingReviewOperationJobId = null
                    activeOperationJobId = null
                    _state.update {
                        it.copy(isProcessing = false, error = null, message = "Reviewed video saved. The original is unchanged.", reviewVideoPath = null, savedVideoUri = completed.toString())
                    }
                } else {
                    operationJobStore.fail(operationId, error.message ?: "Unable to save reviewed video")
                    createdUri.get()?.let { uri -> runCatching { context.contentResolver.delete(uri, null, null) } }
                    _state.update { it.copy(isProcessing = false, error = error.message ?: "Aura couldn't save the reviewed video.", reviewVideoPath = previewFile.absolutePath) }
                }
            }
        }
    }

    /** Discards only the temporary result. The source video and gallery stay untouched. */
    fun discardReviewedResult() {
        val previewFile = pendingReviewFile
        previewFile?.delete()
        pendingReviewFile = null
        pendingReviewDisplayName = null
        pendingReviewTitle = null
        val editJobId = agentEditJobId
        val operationId = pendingReviewOperationJobId ?: activeOperationJobId
        pendingReviewOperationJobId = null
        activeOperationJobId = null
        operationId?.let { operationJobStore.cancel(it, "Reviewed video discarded by user") }
        if (!editJobId.isNullOrBlank()) viewModelScope.launch { agentEditJobRepository.discard(editJobId) }
        _state.update { it.copy(isProcessing = false, reviewVideoPath = null, savedVideoUri = null, message = "Edited result discarded. The original video is unchanged.", error = null) }
    }

    fun cancelProcessing() {
        if (pendingReviewFile != null) {
            processingJob?.takeIf { it.isActive }?.cancel()
            discardReviewedResult()
            return
        }
        activeOperationJobId?.let { operationJobStore.cancel(it, "Video edit cancelled by user") }
        processingJob?.cancel()
    }

    fun clearResult() {
        _state.update { it.copy(error = null, savedVideoUri = null) }
    }

    override fun onCleared() {
        processingJob?.cancel()
        processingJob = null
        pendingReviewFile?.delete()
        pendingReviewFile = null
        activeOperationJobId?.let { operationJobStore.cancel(it, "Video editor closed") }
        activeOperationJobId = null
        super.onCleared()
    }

    private suspend fun copyUriToFile(
        uri: Uri,
        destination: File,
        maxBytes: Long,
        tooLargeMessage: String = "Choose a video smaller than 120 MB for Colab editing.",
    ) = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        resolver.openInputStream(uri)?.use { input ->
            destination.outputStream().buffered().use { output ->
                val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                var total = 0L
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val count = input.read(buffer)
                    if (count < 0) break
                    total += count
                    if (total > maxBytes) throw IOException(tooLargeMessage)
                    output.write(buffer, 0, count)
                }
                if (total == 0L) throw IOException("The selected video is empty or unavailable.")
            }
        } ?: throw IOException("Aura no longer has permission to read this video.")
    }


}
