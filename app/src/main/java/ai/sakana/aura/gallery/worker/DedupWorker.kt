package ai.sakana.aura.gallery.worker

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import ai.sakana.aura.gallery.data.deduplication.ExactDuplicateDetector
import ai.sakana.aura.gallery.data.deduplication.HashStore
import ai.sakana.aura.gallery.data.deduplication.SimilarPhotoDetector
import ai.sakana.aura.gallery.data.mediastore.MediaStoreDataSource
import ai.sakana.aura.gallery.data.mediastore.MediaStoreAccessSnapshotPolicy
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import timber.log.Timber

@HiltWorker
class DedupWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted workerParams: WorkerParameters,
    private val store: HashStore,
    private val exactDetector: ExactDuplicateDetector,
    private val similarDetector: SimilarPhotoDetector,
    private val mediaStoreDataSource: MediaStoreDataSource,
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result = try {
        val cachedItems = store.availableItems()
        val accessSnapshot = mediaStoreDataSource.readMedia()
        val allowedUris = MediaStoreAccessSnapshotPolicy.allowedUris(
            scan = accessSnapshot,
            persistedPickerUris = cachedItems.asSequence()
                .filter { it.sourceType == "PICKER" }
                .map { it.contentUri }
                .toList(),
        )
        val items = cachedItems.filter { it.contentUri in allowedUris }
        val exact = exactDetector.detect(
            items = items,
            knownHashes = store.knownSha256().filterKeys(allowedUris::contains),
            onHashComputed = store::saveSha256,
        )
        val similar = similarDetector.detect(
            items = items,
            knownHashes = store.knownPerceptualHashes().filterKeys(allowedUris::contains),
            onHashComputed = store::savePerceptualHash,
        )
        Result.success(DedupWorkerContract.outputData(exact, similar))
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: Exception) {
        Timber.e(error, "Background duplicate analysis failed")
        if (DedupWorkerContract.shouldRetry(runAttemptCount)) Result.retry() else Result.failure()
    }

    companion object {
        const val WORK_NAME = "aura_background_deduplication"
        const val KEY_EXACT_GROUPS = "exactGroups"
        const val KEY_EXACT_WASTED_BYTES = "exactWastedBytes"
        const val KEY_SIMILAR_GROUPS = "similarGroups"
        const val KEY_HASHED_EXACT = "hashedExact"
        const val KEY_HASHED_PERCEPTUAL = "hashedPerceptual"
        const val KEY_FAILED = "failed"

        /** Hashing is local work. It waits for charging, not for a network connection. */
        fun schedule(context: Context) {
            val request = OneTimeWorkRequestBuilder<DedupWorker>()
                .setConstraints(Constraints.Builder().setRequiresCharging(true).build())
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(
                WORK_NAME,
                ExistingWorkPolicy.KEEP,
                request,
            )
        }

        fun runNow(context: Context) {
            val request = OneTimeWorkRequestBuilder<DedupWorker>()
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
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


/** Shared, directly testable result/retry contract used by the background worker. */
internal object DedupWorkerContract {
    const val MAX_RETRIES = 2

    fun outputData(
        exact: ai.sakana.aura.gallery.data.deduplication.ExactDuplicateScanResult,
        similar: ai.sakana.aura.gallery.data.deduplication.SimilarScanResult,
    ): Data = Data.Builder()
        .putInt(DedupWorker.KEY_EXACT_GROUPS, exact.groups.size)
        .putLong(DedupWorker.KEY_EXACT_WASTED_BYTES, exact.totalWastedBytes)
        .putInt(DedupWorker.KEY_SIMILAR_GROUPS, similar.groups.size)
        .putInt(DedupWorker.KEY_HASHED_EXACT, exact.hashedCount)
        .putInt(DedupWorker.KEY_HASHED_PERCEPTUAL, similar.hashedCount)
        .putInt(DedupWorker.KEY_FAILED, exact.unreadableUris.size + similar.failedUris.size)
        .build()

    fun shouldRetry(runAttemptCount: Int): Boolean = runAttemptCount < MAX_RETRIES
}
