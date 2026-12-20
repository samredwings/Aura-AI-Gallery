package ai.sakana.aura.gallery.data.agent

import android.content.Context
import android.net.Uri
import android.os.StatFs
import android.provider.OpenableColumns
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

data class AgentModelSelectionInfo(
    val displayName: String,
    val isCustom: Boolean,
    val sizeBytes: Long,
    val manifest: AgentCustomModelManifest? = null,
)

@Singleton
class AgentModelManager @Inject constructor(@ApplicationContext context: Context) {
    private val appContext = context.applicationContext
    private val workManager = WorkManager.getInstance(appContext)
    private val modelPreferences = appContext.getSharedPreferences(MODEL_PREFERENCES, Context.MODE_PRIVATE)
    private val verifiedFiles = ConcurrentHashMap<String, VerifiedModelFile>()

    fun compatibility(modelId: String): AgentModelCompatibility? {
        val spec = AgentModelCatalog.find(modelId) ?: return null
        return AgentModelDevicePolicy.evaluate(spec, AgentDeviceProfileReader.read(appContext))
    }

    fun selectedModelCompatibility(): AgentModelCompatibility {
        if (isCustomModelSelected()) {
            val custom = customModelFile()
            if (!custom.isFile || custom.length() < MIN_MODEL_BYTES) {
                return AgentModelCompatibility(false, "The imported custom LiteRT-LM model is missing or incomplete. Import it again or switch to Qwen3.5 0.8B.")
            }
            val sizeMb = ((custom.length() + BYTES_PER_MB - 1L) / BYTES_PER_MB).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
            val spec = AgentModelSpec(
                id = CUSTOM_MODEL_ID,
                displayName = selectedCustomModelName(),
                fileName = custom.name,
                downloadUrl = "",
                sha256 = "",
                approximateSizeLabel = formatSize(custom.length()),
                purpose = "User-imported offline chat model",
                minimumRamMb = AgentModelCatalog.LOCAL_LLM.minimumRamMb,
                minimumAppHeapMb = AgentModelCatalog.LOCAL_LLM.minimumAppHeapMb,
                supportedAbis = AgentModelCatalog.LOCAL_LLM.supportedAbis,
                minimumAvailableRamMb = maxOf(1_024, (sizeMb * CUSTOM_MODEL_RAM_MULTIPLIER).toInt()),
            )
            return AgentModelDevicePolicy.evaluate(spec, AgentDeviceProfileReader.read(appContext))
        }
        return compatibility(AgentModelCatalog.LOCAL_LLM.id)
            ?: AgentModelCompatibility(false, "The built-in model configuration is unavailable.")
    }

    suspend fun selectedModelFile(): File? = withContext(Dispatchers.IO) {
        if (isCustomModelSelected()) {
            val file = customModelFile()
            if (!file.isFile || file.length() < MIN_MODEL_BYTES || !file.name.endsWith(".litertlm", ignoreCase = true)) {
                return@withContext null
            }
            val stamp = VerifiedModelFile(file.absolutePath, file.length(), file.lastModified())
            if (verifiedFiles[CUSTOM_MODEL_ID] == stamp) return@withContext file
            val expectedSha256 = modelPreferences.getString(KEY_CUSTOM_SHA256, null)
                ?: return@withContext null
            if (!AgentModelDownloadIntegrity.matchesSha256(file, expectedSha256)) {
                verifiedFiles.remove(CUSTOM_MODEL_ID)
                return@withContext null
            }
            verifiedFiles[CUSTOM_MODEL_ID] = stamp
            return@withContext file
        }
        verifiedBuiltInModelFile(AgentModelCatalog.LOCAL_LLM)
    }

    fun selectedModelInfo(): AgentModelSelectionInfo {
        if (isCustomModelSelected()) {
            val custom = customModelFile()
            return AgentModelSelectionInfo(
                displayName = selectedCustomModelName(),
                isCustom = true,
                sizeBytes = custom.takeIf(File::isFile)?.length() ?: 0L,
                manifest = selectedCustomModelManifest(),
            )
        }
        val spec = AgentModelCatalog.LOCAL_LLM
        val file = File(appContext.filesDir, "ai-models/${spec.fileName}")
        return AgentModelSelectionInfo(
            displayName = spec.displayName,
            isCustom = false,
            sizeBytes = file.takeIf(File::isFile)?.length() ?: 0L,
        )
    }

    suspend fun modelFile(modelId: String): File? = withContext(Dispatchers.IO) {
        val spec = AgentModelCatalog.find(modelId) ?: return@withContext null
        if (compatibility(modelId)?.isSupported != true) return@withContext null
        verifiedBuiltInModelFile(spec)
    }

    suspend fun importCustomModel(uri: Uri): AgentModelSelectionInfo = withContext(Dispatchers.IO) {
        val metadata = readDocumentMetadata(uri)
        val name = metadata.displayName.trim().ifBlank { "custom-model.litertlm" }
        require(name.endsWith(".litertlm", ignoreCase = true)) {
            "Aura's current LiteRT-LM backend imports .litertlm model files only. GGUF, GGML, ONNX and raw .tflite files are not compatible with this runtime."
        }
        if (metadata.sizeBytes >= 0L) {
            require(metadata.sizeBytes in MIN_MODEL_BYTES..MAX_CUSTOM_MODEL_BYTES) {
                "The selected model must be between 80 MB and 4 GB."
            }
        }

        val modelDirectory = File(appContext.filesDir, CUSTOM_MODEL_DIRECTORY)
        check(modelDirectory.exists() || modelDirectory.mkdirs()) { "Aura couldn't create its private model directory." }
        val destination = File(modelDirectory, CUSTOM_MODEL_FILE)
        val temporary = File(modelDirectory, CUSTOM_MODEL_TEMP_FILE)
        val availableBytes = StatFs(modelDirectory.absolutePath).availableBytes
        if (availableBytes <= RESERVED_STORAGE_BYTES) {
            throw IOException("Less than 128 MB of free app storage remains. Free storage before importing a model.")
        }
        if (metadata.sizeBytes > 0L && availableBytes < metadata.sizeBytes + RESERVED_STORAGE_BYTES) {
            throw IOException("Not enough free app storage to import this model. Aura needs the model size plus about 128 MB of working space.")
        }
        if (temporary.exists() && !temporary.delete()) throw IOException("Aura couldn't clear an incomplete previous import.")

        val digest = MessageDigest.getInstance("SHA-256")
        var copiedBytes = 0L
        try {
            val input = appContext.contentResolver.openInputStream(uri)
                ?: throw IOException("Android couldn't open the selected model file.")
            input.use { source ->
                FileOutputStream(temporary).use { fileOutput ->
                    fileOutput.buffered(COPY_BUFFER_BYTES).use { output ->
                        val buffer = ByteArray(COPY_BUFFER_BYTES)
                        while (true) {
                            val count = source.read(buffer)
                            if (count < 0) break
                            copiedBytes += count
                            if (copiedBytes > MAX_CUSTOM_MODEL_BYTES) {
                                throw IOException("Custom models larger than 4 GB are not supported by this importer.")
                            }
                            if (availableBytes > RESERVED_STORAGE_BYTES && copiedBytes > availableBytes - RESERVED_STORAGE_BYTES) {
                                throw IOException("The device ran out of safe free space while importing the model.")
                            }
                            output.write(buffer, 0, count)
                            digest.update(buffer, 0, count)
                        }
                        output.flush()
                        fileOutput.fd.sync()
                    }
                }
            }
            require(copiedBytes >= MIN_MODEL_BYTES) { "The selected file is too small to be a supported LLM model (minimum 80 MB)." }
            if (metadata.sizeBytes >= 0L && copiedBytes != metadata.sizeBytes) {
                throw IOException("The selected model changed or ended early while Aura was importing it.")
            }
            val sha256 = digest.digest().joinToString("") { "%02x".format(it) }
            val existingSha256 = modelPreferences.getString(KEY_CUSTOM_SHA256, null)
            val duplicateImport = AgentModelImportPolicy.isDuplicateImport(destination, existingSha256, sha256)
            if (duplicateImport) {
                if (!temporary.delete()) throw IOException("Aura couldn't discard the duplicate temporary model import.")
                Timber.i("Skipped rewriting an already-installed custom model with matching SHA-256")
            } else {
                moveAtomically(temporary, destination)
            }
            val displayName = name.substringAfterLast('/').removeSuffixIgnoreCase(".litertlm").take(90).ifBlank { "Custom LiteRT-LM" }
            val importedAt = if (duplicateImport) selectedCustomModelManifest()?.importedAtEpochMillis ?: System.currentTimeMillis() else System.currentTimeMillis()
            val manifest = AgentCustomModelManifest(
                sourceDisplayName = name.substringAfterLast('/').take(180),
                installedFileName = CUSTOM_MODEL_FILE,
                byteCount = copiedBytes,
                sha256 = sha256,
                importedAtEpochMillis = importedAt,
                runtimeVersion = AgentModelCatalog.LITERT_LM_RUNTIME_VERSION,
                toolCallingCapability = AgentCustomModelManifest.ToolCallingCapability.UNVERIFIED,
            )
            modelPreferences.edit()
                .putBoolean(KEY_CUSTOM_SELECTED, true)
                .putString(KEY_CUSTOM_NAME, displayName)
                .putLong(KEY_CUSTOM_SIZE, copiedBytes)
                .putString(KEY_CUSTOM_SHA256, sha256)
                .putString(KEY_CUSTOM_MANIFEST, AgentCustomModelManifestCodec.encode(manifest))
                .apply()
            verifiedFiles.clear()
            verifiedFiles[CUSTOM_MODEL_ID] = VerifiedModelFile(destination.absolutePath, copiedBytes, destination.lastModified())
            Timber.i("Imported custom local LLM: name=%s bytes=%d sha256=%s", displayName, copiedBytes, sha256)
            AgentModelSelectionInfo(displayName, true, copiedBytes, manifest)
        } catch (error: Throwable) {
            temporary.delete()
            throw error
        } finally {
            if (temporary.exists()) temporary.delete()
        }
    }

    fun selectBuiltInModel() {
        modelPreferences.edit().putBoolean(KEY_CUSTOM_SELECTED, false).apply()
    }

    fun isCustomModelSelected(): Boolean = modelPreferences.getBoolean(KEY_CUSTOM_SELECTED, false)

    fun selectedCustomModelManifest(): AgentCustomModelManifest? =
        AgentCustomModelManifestCodec.decode(modelPreferences.getString(KEY_CUSTOM_MANIFEST, null))

    suspend fun removeCustomModel() = withContext(Dispatchers.IO) {
        val file = customModelFile()
        if (file.exists() && !file.delete()) throw IOException("Aura couldn't remove the imported model file.")
        verifiedFiles.remove(CUSTOM_MODEL_ID)
        modelPreferences.edit()
            .putBoolean(KEY_CUSTOM_SELECTED, false)
            .remove(KEY_CUSTOM_NAME)
            .remove(KEY_CUSTOM_SIZE)
            .remove(KEY_CUSTOM_SHA256)
            .remove(KEY_CUSTOM_MANIFEST)
            .apply()
        Unit
    }

    fun startDownload(modelId: String) {
        requireNotNull(AgentModelCatalog.find(modelId)) { "Unknown Aura model: $modelId" }
        val support = requireNotNull(compatibility(modelId))
        require(support.isSupported) { support.reason ?: "This device cannot run the selected Aura model." }
        val request = OneTimeWorkRequestBuilder<AgentModelDownloadWorker>()
            .setInputData(workDataOf(AgentModelDownloadWorker.KEY_MODEL_ID to modelId))
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()
        workManager.enqueueUniqueWork(workName(modelId), ExistingWorkPolicy.KEEP, request)
    }

    fun observeDownload(modelId: String) = workManager.getWorkInfosForUniqueWorkLiveData(workName(modelId))
    fun cancelDownload(modelId: String) = workManager.cancelUniqueWork(workName(modelId))

    // Keep the stable unique-work name used by WorkManager across start/observe/cancel.
    private fun workName(modelId: String): String = "aura-local-model-$modelId"

    private suspend fun verifiedBuiltInModelFile(spec: AgentModelSpec): File? {
        val file = File(appContext.filesDir, "ai-models/${spec.fileName}")
        val stamp = VerifiedModelFile(file.absolutePath, file.length(), file.lastModified())
        if (verifiedFiles[spec.id] == stamp) return file
        return if (AgentModelDownloadIntegrity.isUsableModelFile(file, spec.sha256, MIN_MODEL_BYTES)) {
            verifiedFiles[spec.id] = stamp
            file
        } else {
            verifiedFiles.remove(spec.id)
            null
        }
    }

    private fun readDocumentMetadata(uri: Uri): DocumentMetadata {
        appContext.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
                val name = if (nameIndex >= 0) cursor.getString(nameIndex) else null
                val size = if (sizeIndex >= 0 && !cursor.isNull(sizeIndex)) cursor.getLong(sizeIndex) else -1L
                return DocumentMetadata(name ?: uri.lastPathSegment.orEmpty(), size)
            }
        }
        return DocumentMetadata(uri.lastPathSegment.orEmpty(), -1L)
    }

    private fun customModelFile(): File = File(appContext.filesDir, "$CUSTOM_MODEL_DIRECTORY/$CUSTOM_MODEL_FILE")
    private fun selectedCustomModelName(): String =
        modelPreferences.getString(KEY_CUSTOM_NAME, null)?.takeIf(String::isNotBlank) ?: "Custom LiteRT-LM"

    private fun moveAtomically(source: File, destination: File) {
        try {
            Files.move(source.toPath(), destination.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        } catch (_: AtomicMoveNotSupportedException) {
            Files.move(source.toPath(), destination.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
    }

    private fun formatSize(bytes: Long): String = String.format(Locale.ROOT, "%.0f MB", bytes / BYTES_PER_MB.toDouble())
    private data class DocumentMetadata(val displayName: String, val sizeBytes: Long)
    private data class VerifiedModelFile(val absolutePath: String, val length: Long, val lastModified: Long)

    private companion object {
        const val MODEL_PREFERENCES = "aura_agent_models"
        const val KEY_CUSTOM_SELECTED = "custom_selected"
        const val KEY_CUSTOM_NAME = "custom_name"
        const val KEY_CUSTOM_SIZE = "custom_size"
        const val KEY_CUSTOM_SHA256 = "custom_sha256"
        const val KEY_CUSTOM_MANIFEST = "custom_manifest_v1"
        const val CUSTOM_MODEL_ID = "custom-litertlm"
        const val CUSTOM_MODEL_DIRECTORY = "ai-models/custom"
        const val CUSTOM_MODEL_FILE = "custom-model.litertlm"
        const val CUSTOM_MODEL_TEMP_FILE = "custom-model.litertlm.importing"
        const val MIN_MODEL_BYTES = 80_000_000L
        const val MAX_CUSTOM_MODEL_BYTES = 4_000_000_000L
        const val RESERVED_STORAGE_BYTES = 128L * 1024L * 1024L
        const val COPY_BUFFER_BYTES = 1024 * 1024
        const val BYTES_PER_MB = 1024L * 1024L
        const val CUSTOM_MODEL_RAM_MULTIPLIER = 1.5
    }
}

private fun String.removeSuffixIgnoreCase(suffix: String): String =
    if (endsWith(suffix, ignoreCase = true)) dropLast(suffix.length) else this
