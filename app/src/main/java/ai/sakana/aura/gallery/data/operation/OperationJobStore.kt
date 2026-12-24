package ai.sakana.aura.gallery.data.operation

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import androidx.annotation.RequiresApi
import ai.sakana.aura.gallery.data.local.AuraGalleryDatabase
import ai.sakana.aura.gallery.data.local.OperationJobEntity
import dagger.hilt.android.qualifiers.ApplicationContext
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.Callable
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import timber.log.Timber
import javax.inject.Inject
import javax.inject.Singleton

enum class OperationJobStatus {
    SUBMITTING, QUEUED, RUNNING, AWAITING_REVIEW,
    SUCCEEDED, PARTIAL, FAILED, CANCELLED, INTERRUPTED;

    val isTerminal: Boolean
        get() = this in setOf(SUCCEEDED, PARTIAL, FAILED, CANCELLED, INTERRUPTED)
}

data class OperationJob(
    val id: String,
    val operation: String,
    val status: OperationJobStatus,
    val createdAtEpochMillis: Long,
    val updatedAtEpochMillis: Long,
    val startedAtEpochMillis: Long? = null,
    val finishedAtEpochMillis: Long? = null,
    val progress: Int = 0,
    val sourceContentUri: String? = null,
    val message: String? = null,
    val error: String? = null,
    val pendingOutputUri: String? = null,
    val publishedOutputUri: String? = null,
    val agentSteps: List<AgentActionStep> = emptyList(),
)


internal object OperationJobRecovery {
    fun markInterrupted(existing: List<OperationJob>, nowEpochMillis: Long): List<OperationJob> = existing.map { job ->
        if (job.status.isTerminal) job else {
            val outcomes = AgentActionOutcomeLedger.decode(job.error)?.markInterruptedByProcessDeath()
            job.copy(
                status = OperationJobStatus.INTERRUPTED,
                updatedAtEpochMillis = nowEpochMillis,
                finishedAtEpochMillis = nowEpochMillis,
                message = outcomes?.let { ledger ->
                    "${ledger.summary()} The app restarted before this operation finished. Remaining actions were not resumed."
                } ?: "The app restarted before this operation finished. No action was resumed.",
                error = outcomes?.encode() ?: "Interrupted by app restart; review the gallery before retrying.",
            )
        }
    }
}

/** Keeps cancellation distinct from a completed-but-partial multi-action result. */
internal object OperationJobOutcomePolicy {
    fun cancelled(job: OperationJob, message: String, nowEpochMillis: Long): OperationJob {
        val outcomes = AgentActionOutcomeLedger.decode(job.error)
        return job.copy(
            status = OperationJobStatus.CANCELLED,
            updatedAtEpochMillis = nowEpochMillis,
            finishedAtEpochMillis = nowEpochMillis,
            message = message,
            error = outcomes?.takeIf { it.totalCount > 0 || it.steps.isNotEmpty() }?.encode(),
        )
    }
}

/**
 * Room-backed operation history. Unfinished work is marked interrupted on startup, never replayed.
 *
 * Every access runs on one private thread, so startup recovery always precedes new writes and each
 * write is committed before the call returns (also from the main thread, for a few small rows).
 */
@Singleton
class OperationJobStore @Inject constructor(
    @param:ApplicationContext context: Context,
    private val database: AuraGalleryDatabase,
) {
    private val appContext = context.applicationContext
    private val dao = database.operationJobDao()
    private val executor = Executors.newSingleThreadExecutor { Thread(it, "aura-operation-jobs") }

    val recentJobs: StateFlow<List<OperationJob>> = dao.observeLatest(MAX_JOBS)
        .map { rows -> rows.map { it.toJob() } }
        .catch { error -> Timber.w(error, "Operation history could not be observed") }
        .stateIn(CoroutineScope(SupervisorJob() + Dispatchers.IO), SharingStarted.Eagerly, emptyList())

    init {
        // Queued first, without blocking construction on database opening or migration.
        executor.execute {
            runCatching { importLegacyHistory() }.onFailure { Timber.w(it, "Legacy job import failed") }
            runCatching { recover() }.onFailure { Timber.w(it, "Operation recovery failed") }
        }
    }

    fun start(operation: String, sourceContentUri: String? = null, message: String = "Queued"): String {
        val now = System.currentTimeMillis()
        val job = OperationJob(UUID.randomUUID().toString(), operation, OperationJobStatus.QUEUED, now, now, sourceContentUri = sourceContentUri, message = message)
        write { dao.insertAndPrune(job.toEntity(), MAX_JOBS) }
        return job.id
    }

    fun markRunning(id: String, message: String = "Running", preserveError: Boolean = false) = update(id) { job ->
        job.copy(
            status = OperationJobStatus.RUNNING,
            startedAtEpochMillis = job.startedAtEpochMillis ?: System.currentTimeMillis(),
            progress = job.progress.coerceIn(0, 99),
            message = message,
            error = if (preserveError) job.error else null,
        )
    }

    fun updateProgress(id: String, progress: Int, message: String? = null) = update(id) { job ->
        job.copy(progress = progress.coerceIn(0, 99), message = message ?: job.message)
    }

    fun awaitingReview(id: String, message: String = "Result ready for review") = update(id) { job ->
        job.copy(status = OperationJobStatus.AWAITING_REVIEW, progress = 99, message = message)
    }

    /** Call as soon as this app has inserted a pending MediaStore row. */
    fun recordPendingOutput(id: String, uri: String) = update(id) { it.copy(pendingOutputUri = uri) }

    /** Call once the row is visible to the user; recovery must never delete it after this. */
    fun recordPublishedOutput(id: String, uri: String) = update(id) {
        it.copy(pendingOutputUri = null, publishedOutputUri = uri)
    }

    fun succeed(id: String, message: String = "Completed") = terminal(id, OperationJobStatus.SUCCEEDED, message, null)

    fun fail(id: String, error: String) = update(id) { job ->
        val outcomes = AgentActionOutcomeLedger.decode(job.error)
        val status = if (outcomes?.failedCount?.let { it > 0 } == true &&
            outcomes.successfulCount > 0
        ) {
            OperationJobStatus.PARTIAL
        } else {
            OperationJobStatus.FAILED
        }
        job.copy(
            status = status,
            finishedAtEpochMillis = System.currentTimeMillis(),
            message = if (outcomes == null) "Failed" else "Aura could not complete the remaining work.",
            error = outcomes?.encode() ?: error.take(MAX_ERROR_LENGTH),
        )
    }

    /** Appends a review-approved, ordered action plan to the existing schema-backed outcome ledger. */
    fun appendAgentActionPlan(id: String, steps: List<AgentActionStep>) = update(id) { job ->
        val ledger = AgentActionOutcomeLedger.decode(job.error) ?: AgentActionOutcomeLedger()
        val offset = ledger.steps.size
        val next = ledger.appendPlan(steps.map { step -> step.copy(sequence = step.sequence + offset) })
        job.copy(error = next.encode(), message = next.summary())
    }

    /** Persists per-step progress before the dispatcher begins the next effect. */
    fun updateAgentActionStep(id: String, actionId: String, status: AgentActionStepStatus, summary: String = "") = update(id) { job ->
        val ledger = AgentActionOutcomeLedger.decode(job.error) ?: AgentActionOutcomeLedger()
        val next = ledger.updateStep(actionId, status, summary)
        job.copy(error = next.encode(), message = next.summary())
    }

    /** Accumulates validated tool envelopes before the model continues to its next turn. */
    fun recordAgentActionResults(id: String, results: List<Pair<String, String>>) = update(id) { job ->
        val outcomes = (AgentActionOutcomeLedger.decode(job.error) ?: AgentActionOutcomeLedger()).plus(results)
        job.copy(error = outcomes.encode(), message = outcomes.summary())
    }

    /** Completes the parent Agent operation using every tool result across approval rounds. */
    fun completeAgentActions(id: String, message: String? = null) = update(id) { job ->
        val outcomes = AgentActionOutcomeLedger.decode(job.error) ?: AgentActionOutcomeLedger()
        job.copy(
            status = outcomes.terminalStatus,
            progress = 100,
            finishedAtEpochMillis = System.currentTimeMillis(),
            message = message ?: outcomes.summary(),
            error = outcomes.takeIf { it.failedCount > 0 || it.steps.isNotEmpty() }?.encode(),
        )
    }

    fun cancel(id: String, message: String = "Cancelled by user") = update(id) { job ->
        OperationJobOutcomePolicy.cancelled(job, message, System.currentTimeMillis())
    }

    fun get(id: String): OperationJob? = read { dao.get(id)?.toJob() }
    fun latest(limit: Int = 20): List<OperationJob> =
        read { dao.latest(limit.coerceIn(1, MAX_JOBS)).map { it.toJob() } }.orEmpty()

    private fun terminal(id: String, status: OperationJobStatus, message: String, error: String?) = update(id) { job ->
        job.copy(status = status, progress = if (status in setOf(OperationJobStatus.SUCCEEDED, OperationJobStatus.PARTIAL)) 100 else job.progress, finishedAtEpochMillis = System.currentTimeMillis(), message = message, error = error)
    }

    private fun update(id: String, transform: (OperationJob) -> OperationJob) = write {
        database.runInTransaction {
            val current = dao.get(id)?.toJob()
            if (current != null && !current.status.isTerminal) {
                dao.update(transform(current).copy(updatedAtEpochMillis = System.currentTimeMillis()).toEntity())
            }
        }
    }

    /** History is bookkeeping: a storage failure is logged and must not fail the user's operation. */
    private fun write(block: () -> Unit) {
        read(block)
    }

    private fun <T> read(block: () -> T): T? = try {
        executor.submit(Callable { block() }).get()
    } catch (error: ExecutionException) {
        Timber.w(error.cause, "Operation history access failed")
        null
    } catch (error: InterruptedException) {
        Thread.currentThread().interrupt()
        Timber.w(error, "Operation history access was interrupted")
        null
    }

    private fun recover() {
        val interrupted = OperationJobRecovery.markInterrupted(dao.unfinished().map { it.toJob() }, System.currentTimeMillis())
        interrupted.forEach { dao.update(it.toEntity()) }
        dao.finishedWithPendingOutput().forEach { row ->
            runCatching { reconcile(row) }.onFailure { Timber.w(it, "Could not reconcile output of job %s", row.id) }
        }
    }

    /** Deletes only a row that is still pending and owned by this app. Anything else is kept. */
    private fun reconcile(row: OperationJobEntity) {
        val pending = row.pendingOutputUri ?: return
        var published = row.publishedOutputUri
        if (published == null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val uri = Uri.parse(pending)
            queryIncludingPending(uri)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    if (cursor.getInt(0) != 1) {
                        published = pending
                    } else if (cursor.getString(1) == appContext.packageName) {
                        appContext.contentResolver.delete(uri, null, null)
                    }
                }
            } ?: return // Provider unavailable: retry on the next start.
        }
        dao.update(row.copy(pendingOutputUri = null, publishedOutputUri = published))
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    @Suppress("DEPRECATION")
    private fun queryIncludingPending(uri: Uri): android.database.Cursor? {
        val columns = arrayOf(MediaStore.MediaColumns.IS_PENDING, MediaStore.MediaColumns.OWNER_PACKAGE_NAME)
        val resolver: ContentResolver = appContext.contentResolver
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val args = Bundle().apply { putInt(MediaStore.QUERY_ARG_MATCH_PENDING, MediaStore.MATCH_INCLUDE) }
            resolver.query(uri, columns, args, null)
        } else {
            resolver.query(MediaStore.setIncludePending(uri), columns, null, null, null)
        }
    }

    /** One-time move of the pre-v21 SharedPreferences history into Room. */
    private fun importLegacyHistory() {
        val preferences = appContext.getSharedPreferences(LEGACY_PREFERENCES, Context.MODE_PRIVATE)
        val json = preferences.getString(LEGACY_KEY_JOBS, null) ?: return
        val array = runCatching { JSONArray(json) }.getOrNull() ?: JSONArray()
        for (index in 0 until array.length()) {
            val item = array.optJSONObject(index) ?: continue
            val job = runCatching {
                OperationJob(
                    id = item.getString("id"), operation = item.getString("operation"),
                    status = OperationJobStatus.valueOf(item.getString("status")),
                    createdAtEpochMillis = item.getLong("createdAt"), updatedAtEpochMillis = item.getLong("updatedAt"),
                    startedAtEpochMillis = item.nullableLong("startedAt"), finishedAtEpochMillis = item.nullableLong("finishedAt"),
                    progress = item.optInt("progress").coerceIn(0, 100), sourceContentUri = item.optNullableString("sourceUri"),
                    message = item.optNullableString("message"), error = item.optNullableString("error"),
                )
            }.getOrNull() ?: continue
            if (dao.get(job.id) == null) dao.insert(job.toEntity())
        }
        preferences.edit().remove(LEGACY_KEY_JOBS).commit()
    }

    private fun JSONObject.nullableLong(key: String): Long? = if (!has(key) || isNull(key)) null else optLong(key)
    private fun JSONObject.optNullableString(key: String): String? = if (!has(key) || isNull(key)) null else optString(key).takeIf(String::isNotBlank)

    private fun OperationJob.toEntity() = OperationJobEntity(
        id, operation, status.name, createdAtEpochMillis, updatedAtEpochMillis, startedAtEpochMillis,
        finishedAtEpochMillis, progress, sourceContentUri, pendingOutputUri, publishedOutputUri, message, error,
    )

    private fun OperationJobEntity.toJob() = OperationJob(
        id = id, operation = operation,
        status = OperationJobStatus.entries.firstOrNull { it.name == status } ?: OperationJobStatus.INTERRUPTED,
        createdAtEpochMillis = createdAtEpochMillis, updatedAtEpochMillis = updatedAtEpochMillis,
        startedAtEpochMillis = startedAtEpochMillis, finishedAtEpochMillis = finishedAtEpochMillis,
        progress = progress, sourceContentUri = sourceContentUri, message = message, error = error,
        pendingOutputUri = pendingOutputUri, publishedOutputUri = publishedOutputUri,
        agentSteps = AgentActionOutcomeLedger.decode(error)?.steps.orEmpty(),
    )

    private companion object {
        const val LEGACY_PREFERENCES = "aura_operation_jobs"
        const val LEGACY_KEY_JOBS = "recent_jobs_json"
        const val MAX_JOBS = 50
        const val MAX_ERROR_LENGTH = 600
    }
}
