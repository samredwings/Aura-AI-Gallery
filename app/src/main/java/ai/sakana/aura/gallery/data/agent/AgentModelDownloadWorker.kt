package ai.sakana.aura.gallery.data.agent

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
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
import java.net.URL
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.Locale
import timber.log.Timber

@HiltWorker
class AgentModelDownloadWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val spec = AgentModelCatalog.find(inputData.getString(KEY_MODEL_ID).orEmpty())
            ?: return@withContext Result.failure(workDataOf(KEY_ERROR to "Unknown model"))
        val compatibility = AgentModelDevicePolicy.evaluate(spec, AgentDeviceProfileReader.read(applicationContext))
        if (!compatibility.isSupported) {
            return@withContext Result.failure(workDataOf(KEY_ERROR to (compatibility.reason ?: "This device cannot run the selected Aura model.")))
        }

        val modelDirectory = File(applicationContext.filesDir, MODEL_DIRECTORY)
        val destination = File(modelDirectory, spec.fileName)
        val temporary = File(modelDirectory, "${spec.fileName}.${id}.download")

        try {
            if (AgentModelDownloadIntegrity.isUsableModelFile(destination, spec.sha256, MIN_MODEL_BYTES)) {
                publishCompleteProgress(destination.length())
                return@withContext Result.success(
                    workDataOf(KEY_MODEL_PATH to destination.absolutePath)
                )
            }

            check(modelDirectory.exists() || modelDirectory.mkdirs()) {
                "Unable to create the local model directory."
            }
            if (temporary.exists() && !temporary.delete()) {
                throw IOException("Unable to clear an incomplete model download.")
            }

            var foregroundAllowed = tryPromoteToForeground(createForegroundInfo(spec, progress = null))
            val url = URL(spec.downloadUrl)
            require(url.protocol == "https" && url.host.isNotBlank()) {
                "The model catalog contains an invalid download URL."
            }

            val connection = (url.openConnection() as HttpURLConnection).apply {
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                instanceFollowRedirects = true
                requestMethod = "GET"
                useCaches = false
                setRequestProperty("User-Agent", USER_AGENT)
                setRequestProperty("Accept-Encoding", "identity")
            }

            try {
                val status = connection.responseCode
                if (status !in 200..299) {
                    val message = "Model server returned HTTP $status."
                    if (AgentModelDownloadPolicy.isRetryableHttpStatus(status)) {
                        throw IOException(message)
                    }
                    return@withContext Result.failure(workDataOf(KEY_ERROR to message))
                }

                val expectedBytes = connection.contentLengthLong
                if (expectedBytes >= 0L) {
                    check(expectedBytes >= MIN_MODEL_BYTES) {
                        "The model download is unexpectedly small ($expectedBytes bytes)."
                    }
                    check(expectedBytes <= MAX_MODEL_BYTES) {
                        "The model server advertised a file larger than the 2 GB download limit."
                    }
                }

                val digest = MessageDigest.getInstance("SHA-256")
                var downloaded = 0L
                var lastPublishedProgress = -1
                var lastPublishedBytes = 0L

                connection.inputStream.use { input ->
                    temporary.outputStream().buffered(BUFFER_SIZE).use { output ->
                        val buffer = ByteArray(BUFFER_SIZE)
                        while (true) {
                            if (isStopped) throw CancellationException("Model download cancelled")
                            val count = input.read(buffer)
                            if (count < 0) break

                            downloaded += count
                            if (downloaded > MAX_MODEL_BYTES) {
                                throw IOException("The model download exceeded the 2 GB safety limit.")
                            }
                            output.write(buffer, 0, count)
                            digest.update(buffer, 0, count)

                            val progress = AgentModelDownloadPolicy.progress(downloaded, expectedBytes)
                            val shouldPublish = if (progress >= 0) {
                                progress != lastPublishedProgress
                            } else {
                                downloaded - lastPublishedBytes >= UNKNOWN_LENGTH_PROGRESS_INTERVAL_BYTES
                            }

                            if (shouldPublish) {
                                lastPublishedProgress = progress
                                lastPublishedBytes = downloaded
                                setProgress(
                                    workDataOf(
                                        KEY_PROGRESS to progress.coerceAtLeast(0),
                                        KEY_DOWNLOADED to downloaded,
                                        KEY_TOTAL to expectedBytes.coerceAtLeast(0L),
                                    )
                                )
                                if (foregroundAllowed) {
                                    foregroundAllowed = tryPromoteToForeground(
                                        createForegroundInfo(spec, progress.takeIf { it >= 0 }),
                                    )
                                }
                            }
                        }
                    }
                }

                check(downloaded >= MIN_MODEL_BYTES) {
                    "The downloaded model is unexpectedly small ($downloaded bytes)."
                }
                if (expectedBytes >= 0L) {
                    check(downloaded == expectedBytes) {
                        "Model download was incomplete: received $downloaded of $expectedBytes bytes."
                    }
                }

                val actualHash = digest.digest().joinToString("") {
                    "%02x".format(Locale.ROOT, it)
                }
                check(actualHash.equals(spec.sha256, ignoreCase = true)) {
                    "Model checksum mismatch. The incomplete file was discarded; try again."
                }

                installAtomically(temporary, destination)
                publishCompleteProgress(downloaded)
                Result.success(workDataOf(KEY_MODEL_PATH to destination.absolutePath))
            } finally {
                connection.disconnect()
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            if (AgentModelDownloadPolicy.shouldRetry(runAttemptCount, error)) {
                Result.retry()
            } else {
                Result.failure(
                    workDataOf(KEY_ERROR to (error.message ?: "Model download failed."))
                )
            }
        } finally {
            if (temporary.exists()) temporary.delete()
        }
    }

    private suspend fun tryPromoteToForeground(info: ForegroundInfo): Boolean = try {
        setForeground(info)
        true
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (notAllowed: IllegalStateException) {
        Timber.w(notAllowed, "Foreground promotion not allowed; continuing AI model download in the background")
        false
    }

    private suspend fun publishCompleteProgress(downloaded: Long) {
        setProgress(
            workDataOf(
                KEY_PROGRESS to 100,
                KEY_DOWNLOADED to downloaded,
                KEY_TOTAL to downloaded,
            )
        )
    }

    private fun installAtomically(temporary: File, destination: File) {
        try {
            Files.move(
                temporary.toPath(),
                destination.toPath(),
                StandardCopyOption.ATOMIC_MOVE,
                StandardCopyOption.REPLACE_EXISTING,
            )
        } catch (_: AtomicMoveNotSupportedException) {
            Files.move(
                temporary.toPath(),
                destination.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
            )
        }
    }

    private fun createForegroundInfo(
        spec: AgentModelSpec,
        progress: Int?,
    ): ForegroundInfo {
        val manager = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    "Aura AI model downloads",
                    NotificationManager.IMPORTANCE_LOW,
                ),
            )
        }

        val notification = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle("Downloading ${spec.displayName}")
            .setContentText(
                progress?.let { "$it% · Saved on this device" }
                    ?: "Downloading model · Saved on this device"
            )
            .setProgress(100, progress ?: 0, progress == null)
            .setOngoing(true)
            .build()

        val notificationId = NOTIFICATION_ID +
            if (spec.id == AgentModelCatalog.INPAINTING.id) 1 else 0
        val serviceType = AgentModelForegroundServicePolicy.serviceTypeForSdk(Build.VERSION.SDK_INT)
        return if (serviceType != 0) {
            ForegroundInfo(notificationId, notification, serviceType)
        } else {
            ForegroundInfo(notificationId, notification)
        }
    }

    companion object {
        const val KEY_MODEL_ID = "model_id"
        const val KEY_PROGRESS = "progress"
        const val KEY_DOWNLOADED = "downloaded"
        const val KEY_TOTAL = "total"
        const val KEY_ERROR = "error"
        const val KEY_MODEL_PATH = "model_path"

        private const val MODEL_DIRECTORY = "ai-models"
        private const val MIN_MODEL_BYTES = 80_000_000L
        private const val MAX_MODEL_BYTES = 2L * 1024L * 1024L * 1024L
        private const val UNKNOWN_LENGTH_PROGRESS_INTERVAL_BYTES = 10L * 1024L * 1024L
        private const val BUFFER_SIZE = 256 * 1024
        private const val CONNECT_TIMEOUT_MS = 20_000
        private const val READ_TIMEOUT_MS = 90_000
        private const val USER_AGENT = "Aura-AI-Gallery/1.0"
        private const val CHANNEL_ID = "aura_ai_model_downloads"
        private const val NOTIFICATION_ID = 74120
    }
}

/** Pure download rules are separated from Android APIs for deterministic unit coverage. */
internal object AgentModelDownloadPolicy {
    const val MAX_RETRIES = 3

    fun progress(downloadedBytes: Long, totalBytes: Long): Int =
        if (totalBytes <= 0L) -1
        else ((downloadedBytes.coerceAtLeast(0L) * 100L) / totalBytes)
            .toInt()
            .coerceIn(0, 99)

    fun isRetryableHttpStatus(statusCode: Int): Boolean =
        statusCode == 408 || statusCode == 429 || statusCode in 500..599

    fun shouldRetry(runAttemptCount: Int, error: Exception): Boolean =
        runAttemptCount < MAX_RETRIES &&
            error !is IllegalArgumentException &&
            error !is SecurityException
}

/** Streams model files through SHA-256 so an existing cache is trusted only when verified. */
internal object AgentModelDownloadIntegrity {
    fun isUsableModelFile(file: File, expectedSha256: String, minimumBytes: Long): Boolean =
        file.isFile && file.length() >= minimumBytes && matchesSha256(file, expectedSha256)

    fun matchesSha256(file: File, expectedSha256: String): Boolean {
        if (!file.isFile || expectedSha256.length != 64) return false
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().buffered().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        val actual = digest.digest().joinToString("") { "%02x".format(Locale.ROOT, it) }
        return actual.equals(expectedSha256, ignoreCase = true)
    }
}
