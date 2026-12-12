package ai.sakana.aura.gallery.data.vision.ncnn

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.hilt.work.HiltWorker
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.security.MessageDigest
import java.util.Locale
import java.util.UUID
import java.util.concurrent.TimeUnit
import timber.log.Timber

/**
 * Downloads only explicitly registered NCNN models. The worker is dormant while the model
 * catalog is empty; it never accepts a URL, hash or target path from WorkManager input data.
 */
@HiltWorker
class NcnnModelDownloadWorker @AssistedInject internal constructor(
    @Assisted appContext: Context,
    @Assisted params: WorkerParameters,
    private val modelManager: NcnnModelManager,
) : CoroutineWorker(appContext, params) {

    private var foregroundAllowed = true

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val modelId = inputData.getString(KEY_MODEL_ID).orEmpty()
        val spec = NcnnModelCatalog.find(modelId)
            ?: return@withContext failure("Unknown or unapproved NCNN model.")

        when (modelManager.inspectInstalled(spec)) {
            NcnnModelInstalledState.INSTALLED -> {
                val directory = modelManager.installedDirectory(spec)
                return@withContext Result.success(workDataOf(KEY_MODEL_PATH to directory.absolutePath))
            }
            NcnnModelInstalledState.CORRUPT ->
                return@withContext failure("An existing model installation failed integrity verification.")
            NcnnModelInstalledState.NOT_INSTALLED -> Unit
        }

        val device = modelManager.readDeviceProfile()
        when (val decision = NcnnModelInstallPolicy.evaluate(spec, device)) {
            is NcnnModelInstallDecision.Rejected ->
                return@withContext failure("This model is not approved or compatible with this device: ${decision.reason}.")
            is NcnnModelInstallDecision.Allowed -> Unit
        }

        val stagingDirectory = File(
            applicationContext.filesDir,
            "$STAGING_DIRECTORY/${spec.id}/${spec.version}/$id",
        )
        try {
            if (stagingDirectory.exists() && !stagingDirectory.deleteRecursively()) {
                throw IOException("Unable to clear an incomplete NCNN model download.")
            }
            check(stagingDirectory.mkdirs()) { "Unable to create private NCNN model staging storage." }
            foregroundAllowed = tryPromoteToForeground(createForegroundInfo(spec, progress = null))

            val downloaded = linkedMapOf<NcnnModelArtifactRole, File>()
            for (artifact in spec.artifacts) {
                if (isStopped) throw CancellationException("NCNN model download cancelled.")
                val target = File(stagingDirectory, "${artifact.role.name.lowercase(Locale.ROOT)}.part")
                downloadArtifact(spec, artifact, target)
                downloaded[artifact.role] = target
            }

            when (val installed = modelManager.install(spec, device, downloaded)) {
                is NcnnModelInstallResult.Installed ->
                    Result.success(workDataOf(KEY_MODEL_PATH to installed.directory.absolutePath))
                is NcnnModelInstallResult.AlreadyInstalled ->
                    Result.success(workDataOf(KEY_MODEL_PATH to installed.directory.absolutePath))
                is NcnnModelInstallResult.Rejected ->
                    failure("The model failed installation policy: ${installed.reason}.")
                is NcnnModelInstallResult.IntegrityFailure ->
                    failure("The downloaded ${installed.role.name} artifact failed SHA-256 verification.")
                NcnnModelInstallResult.MissingArtifacts ->
                    failure("The model package is incomplete.")
                NcnnModelInstallResult.ExistingVersionCorrupt ->
                    failure("An existing model version is corrupt and was not overwritten.")
                NcnnModelInstallResult.AtomicMoveUnsupported ->
                    failure("This storage does not support atomic model installation.")
                NcnnModelInstallResult.StorageFailure ->
                    failure("Unable to store the verified NCNN model.")
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: NcnnModelDownloadException) {
            if (NcnnModelDownloadPolicy.shouldRetry(runAttemptCount, error.retryable)) {
                Result.retry()
            } else {
                failure(error.message ?: "NCNN model download failed.")
            }
        } catch (error: IOException) {
            if (NcnnModelDownloadPolicy.shouldRetry(runAttemptCount, retryable = true)) {
                Result.retry()
            } else {
                failure(error.message ?: "NCNN model download failed.")
            }
        } catch (_: SecurityException) {
            failure("NCNN model storage access was denied.")
        } catch (_: Exception) {
            failure("NCNN model installation failed.")
        } finally {
            if (stagingDirectory.exists()) stagingDirectory.deleteRecursively()
        }
    }

    private suspend fun downloadArtifact(
        spec: NcnnModelSpec,
        artifact: NcnnModelArtifact,
        destination: File,
    ) {
        val connection = openSuccessfulConnection(artifact.downloadUrl)
        try {
            val advertisedLength = connection.contentLengthLong
            if (advertisedLength >= 0L && advertisedLength != artifact.expectedBytes) {
                throw NcnnModelDownloadException(
                    "The model server returned an unexpected artifact size.",
                    retryable = false,
                )
            }

            val digest = MessageDigest.getInstance("SHA-256")
            var downloadedBytes = 0L
            var lastProgress = -1

            connection.inputStream.use { input ->
                destination.outputStream().buffered(BUFFER_SIZE).use { output ->
                    val buffer = ByteArray(BUFFER_SIZE)
                    while (true) {
                        if (isStopped) throw CancellationException("NCNN model download cancelled.")
                        val count = input.read(buffer)
                        if (count < 0) break
                        downloadedBytes += count
                        if (downloadedBytes > artifact.expectedBytes) {
                            throw NcnnModelDownloadException(
                                "The model server exceeded the pinned artifact size.",
                                retryable = false,
                            )
                        }
                        output.write(buffer, 0, count)
                        digest.update(buffer, 0, count)

                        val progress = NcnnModelDownloadPolicy.progress(
                            downloadedBytes,
                            artifact.expectedBytes,
                        )
                        if (progress != lastProgress) {
                            lastProgress = progress
                            setProgress(
                                workDataOf(
                                    KEY_PROGRESS to progress,
                                    KEY_DOWNLOADED to downloadedBytes,
                                    KEY_TOTAL to artifact.expectedBytes,
                                    KEY_MODEL_ID to spec.id,
                                ),
                            )
                            if (foregroundAllowed) {
                                foregroundAllowed = tryPromoteToForeground(createForegroundInfo(spec, progress))
                            }
                        }
                    }
                }
            }

            if (downloadedBytes != artifact.expectedBytes) {
                throw NcnnModelDownloadException(
                    "The downloaded artifact was incomplete.",
                    retryable = false,
                )
            }
            val actualHash = digest.digest().joinToString("") {
                "%02x".format(Locale.ROOT, it)
            }
            if (!actualHash.equals(artifact.sha256, ignoreCase = true)) {
                throw NcnnModelDownloadException(
                    "The downloaded artifact failed SHA-256 verification.",
                    retryable = false,
                )
            }
        } finally {
            connection.disconnect()
        }
    }

    private fun openSuccessfulConnection(downloadUrl: String): HttpURLConnection {
        var currentUrl = try {
            URL(downloadUrl)
        } catch (_: Exception) {
            throw NcnnModelDownloadException("The model catalog contains an invalid download URL.", false)
        }
        var redirects = 0

        while (true) {
            val connection = try {
                (currentUrl.openConnection() as HttpURLConnection).apply {
                    connectTimeout = CONNECT_TIMEOUT_MS
                    readTimeout = READ_TIMEOUT_MS
                    instanceFollowRedirects = false
                    requestMethod = "GET"
                    useCaches = false
                    setRequestProperty("User-Agent", USER_AGENT)
                    setRequestProperty("Accept-Encoding", "identity")
                }
            } catch (error: IOException) {
                throw error
            }

            val status = try {
                connection.responseCode
            } catch (error: IOException) {
                connection.disconnect()
                throw error
            }

            if (NcnnModelDownloadPolicy.isRedirect(status)) {
                val location = connection.getHeaderField("Location")
                connection.disconnect()
                if (redirects >= NcnnModelDownloadPolicy.MAX_REDIRECTS) {
                    throw NcnnModelDownloadException("The model server redirected too many times.", false)
                }
                currentUrl = try {
                    NcnnModelDownloadPolicy.redirectTarget(currentUrl, location)
                } catch (_: Exception) {
                    throw NcnnModelDownloadException("The model server returned an unsafe redirect.", false)
                }
                redirects += 1
                continue
            }

            if (status != HttpURLConnection.HTTP_OK) {
                connection.disconnect()
                throw NcnnModelDownloadException(
                    "The model server returned HTTP $status.",
                    NcnnModelDownloadPolicy.isRetryableHttpStatus(status),
                )
            }
            return connection
        }
    }

    private suspend fun tryPromoteToForeground(info: ForegroundInfo): Boolean = try {
        setForeground(info)
        true
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (notAllowed: IllegalStateException) {
        Timber.w(notAllowed, "Foreground promotion not allowed; continuing NCNN model download in the background")
        false
    }

    private fun createForegroundInfo(spec: NcnnModelSpec, progress: Int?): ForegroundInfo {
        val manager = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    "Aura Vision Engine downloads",
                    NotificationManager.IMPORTANCE_LOW,
                ),
            )
        }
        val notificationId = NOTIFICATION_ID + (spec.id.hashCode() and 0x7fff)
        val notification = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle("Downloading ${spec.displayName}")
            .setContentText(progress?.let { "$it% · Saved on this device" } ?: "Downloading model · Saved on this device")
            .setProgress(100, progress ?: 0, progress == null)
            .setOngoing(true)
            .build()

        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(notificationId, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(notificationId, notification)
        }
    }

    private fun failure(message: String): Result =
        Result.failure(workDataOf(KEY_ERROR to message))

    companion object {
        const val KEY_MODEL_ID = "model_id"
        const val KEY_PROGRESS = "progress"
        const val KEY_DOWNLOADED = "downloaded"
        const val KEY_TOTAL = "total"
        const val KEY_ERROR = "error"
        const val KEY_MODEL_PATH = "model_path"

        private const val STAGING_DIRECTORY = "ncnn-model-downloads"
        private const val BUFFER_SIZE = 256 * 1024
        private const val CONNECT_TIMEOUT_MS = 20_000
        private const val READ_TIMEOUT_MS = 90_000
        private const val USER_AGENT = "Aura-AI-Gallery/1.0"
        private const val CHANNEL_ID = "aura_ncnn_model_downloads"
        private const val NOTIFICATION_ID = 75200

        fun enqueue(context: Context, modelId: String): UUID? {
            val spec = NcnnModelCatalog.find(modelId) ?: return null
            val request = OneTimeWorkRequestBuilder<NcnnModelDownloadWorker>()
                .setInputData(workDataOf(KEY_MODEL_ID to spec.id))
                .setConstraints(
                    Constraints.Builder()
                        .setRequiredNetworkType(NetworkType.CONNECTED)
                        .build(),
                )
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30L, TimeUnit.SECONDS)
                .build()

            WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
                "aura-ncnn-${spec.id}-${spec.version}",
                ExistingWorkPolicy.KEEP,
                request,
            )
            return request.id
        }
    }
}

internal class NcnnModelDownloadException(
    message: String,
    val retryable: Boolean,
) : IOException(message)

internal object NcnnModelDownloadPolicy {
    const val MAX_RETRIES = 3
    const val MAX_REDIRECTS = 5

    fun isRedirect(statusCode: Int): Boolean =
        statusCode == 301 || statusCode == 302 || statusCode == 303 ||
            statusCode == 307 || statusCode == 308

    fun isRetryableHttpStatus(statusCode: Int): Boolean =
        statusCode == 408 || statusCode == 429 || statusCode in 500..599

    fun shouldRetry(runAttemptCount: Int, retryable: Boolean): Boolean =
        retryable && runAttemptCount < MAX_RETRIES

    fun progress(downloadedBytes: Long, expectedBytes: Long): Int {
        if (expectedBytes <= 0L) return 0
        return ((downloadedBytes.coerceAtLeast(0L) * 100L) / expectedBytes)
            .toInt()
            .coerceIn(0, 99)
    }

    fun redirectTarget(current: URL, location: String?): URL {
        require(!location.isNullOrBlank()) { "Redirect location is missing." }
        val target = URL(current, location)
        require(
            target.protocol.equals("https", ignoreCase = true) &&
                target.host.isNotBlank() &&
                URI(target.toExternalForm()).userInfo == null,
        ) {
            "Model downloads must remain on credential-free HTTPS URLs."
        }
        return target
    }
}
