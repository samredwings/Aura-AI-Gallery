package ai.sakana.aura.gallery.worker

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.ForegroundServiceStartNotAllowedException
import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.hilt.work.HiltWorker
import ai.sakana.aura.gallery.domain.repository.MediaRecognitionRepository
import ai.sakana.aura.gallery.domain.repository.MediaRepository
import ai.sakana.aura.gallery.domain.repository.PersonClusterRepository
import ai.sakana.aura.gallery.domain.repository.RecognitionProgressState
import ai.sakana.aura.gallery.data.mediastore.MediaStoreDataSource
import ai.sakana.aura.gallery.data.mediastore.MediaStoreAccessSnapshotPolicy
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import timber.log.Timber

internal object RecognitionForegroundPolicy {
    fun shouldRequestForeground(userInitiated: Boolean): Boolean = userInitiated
}

internal object RecognitionProgressPolicy {
    const val UPDATE_INTERVAL = 5

    fun shouldPublish(completed: Int, total: Int): Boolean =
        completed > 0 && (completed >= total || completed % UPDATE_INTERVAL == 0)
}

@HiltWorker
class RecognitionWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted workerParams: WorkerParameters,
    private val mediaRepository: MediaRepository,
    private val recognitionRepository: MediaRecognitionRepository,
    private val personClusterRepository: PersonClusterRepository,
    private val mediaStoreDataSource: MediaStoreDataSource,
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        return try {
            val savedProgress = personClusterRepository.getRecognitionProgress()
            if (savedProgress?.isPaused == true) return Result.success()

            // Revisit the full current library on every run. The repository's source-fingerprint
            // cache skips unchanged media, while newly imported older-dated items are still found.
            val cachedItems = mediaRepository.observeMedia().first()
            val accessSnapshot = mediaStoreDataSource.readMedia()
            val allowedUris = MediaStoreAccessSnapshotPolicy.allowedUris(
                scan = accessSnapshot,
                persistedPickerUris = cachedItems.asSequence()
                    .filter { it.sourceType == "PICKER" }
                    .map { it.contentUri }
                    .toList(),
            )
            val items = cachedItems.filter { it.contentUri in allowedUris }
            if (items.isEmpty()) {
                personClusterRepository.saveRecognitionProgress(
                    RecognitionProgressState(0, 0, 0, System.currentTimeMillis(), false),
                )
                return Result.success(resultData(0, 0, 0, 0, 0))
            }

            // Publish the denominator before the first image/model initialization. Otherwise
            // People remains stuck on a generic PREPARING state for the entire first inference.
            setProgress(
                Data.Builder()
                    .putInt(KEY_COMPLETED, 0)
                    .putInt(KEY_TOTAL, items.size)
                    .putInt(KEY_PROCESSED, 0)
                    .putString(KEY_STAGE, "Preparing on-device models")
                    .build(),
            )
            // Scheduled scans stay as background work; explicit scans may show a progress notification.
            var foregroundPromotionAllowed = RecognitionForegroundPolicy.shouldRequestForeground(
                userInitiated = inputData.getBoolean(KEY_REQUEST_FOREGROUND, false),
            )
            if (foregroundPromotionAllowed) {
                foregroundPromotionAllowed = trySetForeground(0, items.size)
            }
            val summary = recognitionRepository.analyze(items) { completed, total ->
                // WorkManager persists progress updates. Publish at a bounded interval rather than
                // writing a database row for every item in a multi-thousand-photo library.
                if (RecognitionProgressPolicy.shouldPublish(completed, total)) {
                    setProgress(
                        Data.Builder()
                            .putInt(KEY_COMPLETED, completed)
                            .putInt(KEY_TOTAL, total)
                            .putInt(KEY_PROCESSED, completed)
                            .putString(KEY_STAGE, "Analyzing media")
                            .build(),
                    )
                    personClusterRepository.saveRecognitionProgress(
                        RecognitionProgressState(
                            currentItemIndex = completed,
                            totalItems = total,
                            processedCount = completed,
                            lastRunEpochMillis = System.currentTimeMillis(),
                            isPaused = false,
                        ),
                    )
                    if (foregroundPromotionAllowed) {
                        foregroundPromotionAllowed = trySetForeground(completed, total)
                    }
                }
            }

            personClusterRepository.saveRecognitionProgress(
                RecognitionProgressState(
                    currentItemIndex = items.size,
                    totalItems = items.size,
                    processedCount = summary.processed + summary.alreadyAnalyzed + summary.skipped,
                    lastRunEpochMillis = System.currentTimeMillis(),
                    isPaused = false,
                ),
            )

            val output = resultData(
                summary.processed,
                summary.alreadyAnalyzed,
                summary.failed,
                summary.skipped,
                items.size,
            )
            when {
                summary.failed == 0 -> Result.success(output)
                runAttemptCount < MAX_RETRIES -> Result.retry()
                else -> Result.failure(output)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Timber.e(error, "Background recognition failed")
            if (runAttemptCount < MAX_RETRIES) Result.retry() else Result.failure()
        }
    }

    /** WorkManager requires this for expedited work on API 26–30. */
    override suspend fun getForegroundInfo(): ForegroundInfo = createForegroundInfo(0, 0)

    /** Scheduled workers never request foreground mode; user-triggered work can fall back safely. */
    private suspend fun trySetForeground(current: Int, total: Int): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            setForeground(createForegroundInfo(current, total))
            return true
        }
        return try {
            setForeground(createForegroundInfo(current, total))
            true
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (notAllowed: ForegroundServiceStartNotAllowedException) {
            Timber.w(notAllowed, "Recognition foreground promotion was denied; continuing as background work")
            false
        } catch (notAllowed: IllegalStateException) {
            Timber.w(notAllowed, "Recognition foreground promotion was not allowed; continuing as background work")
            false
        }
    }

    private fun createForegroundInfo(current: Int, total: Int): ForegroundInfo {
        val manager = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    "On-device AI Recognition",
                    NotificationManager.IMPORTANCE_LOW,
                ),
            )
        }
        val notification = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setContentTitle("Analyzing faces and visual similarities")
            .setContentText("$current of $total items checked")
            .setSmallIcon(android.R.drawable.ic_menu_gallery)
            .setOngoing(true)
            .setProgress(total.coerceAtLeast(1), current.coerceIn(0, total.coerceAtLeast(1)), false)
            .build()

        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(NOTIFICATION_ID, notification)
        }
    }

    companion object {
        const val WORK_NAME = "aura_on_device_recognition"
        const val KEY_COMPLETED = "completed"
        const val KEY_TOTAL = "total"
        const val KEY_PROCESSED = "processed"
        const val KEY_CACHED = "cached"
        const val KEY_FAILED = "failed"
        const val KEY_SKIPPED = "skipped"
        const val KEY_STAGE = "stage"
        const val KEY_REQUEST_FOREGROUND = "requestForeground"
        private const val CHANNEL_ID = "aura_recognition_progress"
        private const val NOTIFICATION_ID = 2002
        private const val MAX_RETRIES = 2
        const val INCREMENTAL_TRIGGER_MIN_NEW_ITEMS = 10

        private fun resultData(
            processed: Int,
            cached: Int,
            failed: Int,
            skipped: Int,
            total: Int,
        ): Data = Data.Builder()
            .putInt(KEY_COMPLETED, total)
            .putInt(KEY_TOTAL, total)
            .putInt(KEY_PROCESSED, processed)
            .putInt(KEY_CACHED, cached)
            .putInt(KEY_FAILED, failed)
            .putInt(KEY_SKIPPED, skipped)
            .build()

        /** Automatic import scans wait for charging, but do not require network access or expedited work. */
        fun enqueueIfNeeded(context: Context, newItemsCount: Int) {
            if (newItemsCount <= INCREMENTAL_TRIGGER_MIN_NEW_ITEMS) return
            val constraints = Constraints.Builder()
                .setRequiresCharging(true)
                .build()
            val request = OneTimeWorkRequestBuilder<RecognitionWorker>()
                .setConstraints(constraints)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(
                WORK_NAME,
                ExistingWorkPolicy.KEEP,
                request,
            )
        }

        /** Explicit user scans are immediate and do not inherit the automatic charging constraint. */
        fun enqueueManual(context: Context) {
            val request = OneTimeWorkRequestBuilder<RecognitionWorker>()
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                .setInputData(Data.Builder().putBoolean(KEY_REQUEST_FOREGROUND, true).build())
                .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(
                WORK_NAME,
                ExistingWorkPolicy.REPLACE,
                request,
            )
        }

        fun cancel(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(WORK_NAME)
        }
    }
}
