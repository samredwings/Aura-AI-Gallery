package ai.sakana.aura.gallery.data.agent

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject
import java.util.concurrent.TimeUnit
import javax.inject.Singleton
import java.util.concurrent.ConcurrentHashMap

@Singleton
class AgentModelManager @Inject constructor(@ApplicationContext context: Context) {
    private val appContext = context.applicationContext
    private val workManager = WorkManager.getInstance(appContext)
    private val deviceProfile = AgentDeviceProfileReader.read(appContext)
    private val verifiedFiles = ConcurrentHashMap<String, VerifiedModelFile>()

    fun compatibility(modelId: String): AgentModelCompatibility? {
        val spec = AgentModelCatalog.find(modelId) ?: return null
        return AgentModelDevicePolicy.evaluate(spec, deviceProfile)
    }

    suspend fun modelFile(modelId: String): File? = withContext(Dispatchers.IO) {
        val spec = AgentModelCatalog.find(modelId) ?: return@withContext null
        if (compatibility(modelId)?.isSupported != true) return@withContext null
        val file = File(appContext.filesDir, "ai-models/${spec.fileName}")
        val stamp = VerifiedModelFile(file.absolutePath, file.length(), file.lastModified())
        if (verifiedFiles[modelId] == stamp) return@withContext file
        if (AgentModelDownloadIntegrity.isUsableModelFile(file, spec.sha256, MIN_MODEL_BYTES)) {
            verifiedFiles[modelId] = stamp
            file
        } else {
            verifiedFiles.remove(modelId)
            null
        }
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

    private fun workName(modelId: String) = "aura-local-model-$modelId"

    private data class VerifiedModelFile(
        val absolutePath: String,
        val length: Long,
        val lastModified: Long,
    )

    private companion object {
        const val MIN_MODEL_BYTES = 80_000_000L
    }
}
