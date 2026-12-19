package ai.sakana.aura.gallery.data.operation

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

enum class OperationJobStatus {
    SUBMITTING, QUEUED, RUNNING, AWAITING_REVIEW,
    SUCCEEDED, FAILED, CANCELLED, INTERRUPTED;

    val isTerminal: Boolean
        get() = this in setOf(SUCCEEDED, FAILED, CANCELLED, INTERRUPTED)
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
)


internal object OperationJobRecovery {
    fun markInterrupted(existing: List<OperationJob>, nowEpochMillis: Long): List<OperationJob> = existing.map { job ->
        if (job.status.isTerminal) job else job.copy(
            status = OperationJobStatus.INTERRUPTED,
            updatedAtEpochMillis = nowEpochMillis,
            finishedAtEpochMillis = nowEpochMillis,
            message = "The app restarted before this operation finished. No action was resumed.",
            error = "Interrupted by app restart; review the gallery before retrying.",
        )
    }
}

/** Bounded durable history. Unfinished work is marked interrupted on startup, never replayed. */
@Singleton
class OperationJobStore @Inject constructor(@param:ApplicationContext context: Context) {
    private val preferences = context.applicationContext.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
    private val lock = Any()
    private var jobs: List<OperationJob> = OperationJobRecovery.markInterrupted(readJobs(), System.currentTimeMillis())
    private val _recentJobs = MutableStateFlow(jobs.sortedByDescending(OperationJob::createdAtEpochMillis))
    val recentJobs: StateFlow<List<OperationJob>> = _recentJobs.asStateFlow()

    init { persistLocked() }

    fun start(operation: String, sourceContentUri: String? = null, message: String = "Queued"): String = synchronized(lock) {
        val now = System.currentTimeMillis()
        val id = UUID.randomUUID().toString()
        jobs = (jobs + OperationJob(id, operation, OperationJobStatus.QUEUED, now, now, sourceContentUri = sourceContentUri, message = message)).takeLast(MAX_JOBS)
        persistLocked()
        id
    }

    fun markRunning(id: String, message: String = "Running") = update(id) { job ->
        job.copy(status = OperationJobStatus.RUNNING, startedAtEpochMillis = job.startedAtEpochMillis ?: System.currentTimeMillis(), progress = job.progress.coerceIn(0, 99), message = message, error = null)
    }

    fun updateProgress(id: String, progress: Int, message: String? = null) = update(id) { job ->
        job.copy(progress = progress.coerceIn(0, 99), message = message ?: job.message)
    }

    fun awaitingReview(id: String, message: String = "Result ready for review") = update(id) { job ->
        job.copy(status = OperationJobStatus.AWAITING_REVIEW, progress = 99, message = message)
    }

    fun succeed(id: String, message: String = "Completed") = terminal(id, OperationJobStatus.SUCCEEDED, message, null)
    fun fail(id: String, error: String) = terminal(id, OperationJobStatus.FAILED, "Failed", error.take(MAX_ERROR_LENGTH))
    fun cancel(id: String, message: String = "Cancelled by user") = terminal(id, OperationJobStatus.CANCELLED, message, null)

    fun get(id: String): OperationJob? = synchronized(lock) { jobs.firstOrNull { it.id == id } }
    fun latest(limit: Int = 20): List<OperationJob> = synchronized(lock) { jobs.sortedByDescending(OperationJob::createdAtEpochMillis).take(limit.coerceIn(1, MAX_JOBS)) }

    private fun terminal(id: String, status: OperationJobStatus, message: String, error: String?) = update(id) { job ->
        job.copy(status = status, progress = if (status == OperationJobStatus.SUCCEEDED) 100 else job.progress, finishedAtEpochMillis = System.currentTimeMillis(), message = message, error = error)
    }

    private fun update(id: String, transform: (OperationJob) -> OperationJob) {
        synchronized(lock) {
            val index = jobs.indexOfFirst { it.id == id }
            if (index < 0) return
            val current = jobs[index]
            if (current.status.isTerminal) return
            val updated = transform(current).copy(updatedAtEpochMillis = System.currentTimeMillis())
            jobs = jobs.toMutableList().also { it[index] = updated }
            persistLocked()
        }
    }

    private fun readJobs(): List<OperationJob> = runCatching {
        val array = JSONArray(preferences.getString(KEY_JOBS, "[]"))
        (0 until array.length()).mapNotNull { index ->
            val item = array.optJSONObject(index) ?: return@mapNotNull null
            runCatching {
                OperationJob(
                    id = item.getString("id"), operation = item.getString("operation"),
                    status = OperationJobStatus.valueOf(item.getString("status")),
                    createdAtEpochMillis = item.getLong("createdAt"), updatedAtEpochMillis = item.getLong("updatedAt"),
                    startedAtEpochMillis = item.nullableLong("startedAt"), finishedAtEpochMillis = item.nullableLong("finishedAt"),
                    progress = item.optInt("progress").coerceIn(0, 100), sourceContentUri = item.optNullableString("sourceUri"),
                    message = item.optNullableString("message"), error = item.optNullableString("error"),
                )
            }.getOrNull()
        }
    }.getOrDefault(emptyList()).takeLast(MAX_JOBS)

    private fun persistLocked() {
        val array = JSONArray()
        jobs.takeLast(MAX_JOBS).forEach { job ->
            array.put(JSONObject().apply {
                put("id", job.id); put("operation", job.operation); put("status", job.status.name)
                put("createdAt", job.createdAtEpochMillis); put("updatedAt", job.updatedAtEpochMillis)
                put("startedAt", job.startedAtEpochMillis ?: JSONObject.NULL); put("finishedAt", job.finishedAtEpochMillis ?: JSONObject.NULL)
                put("progress", job.progress.coerceIn(0, 100)); put("sourceUri", job.sourceContentUri ?: JSONObject.NULL)
                put("message", job.message ?: JSONObject.NULL); put("error", job.error ?: JSONObject.NULL)
            })
        }
        check(preferences.edit().putString(KEY_JOBS, array.toString()).commit()) { "Aura couldn't persist the operation status." }
        _recentJobs.value = jobs.sortedByDescending(OperationJob::createdAtEpochMillis)
    }

    private fun JSONObject.nullableLong(key: String): Long? = if (!has(key) || isNull(key)) null else optLong(key)
    private fun JSONObject.optNullableString(key: String): String? = if (!has(key) || isNull(key)) null else optString(key).takeIf(String::isNotBlank)

    private companion object {
        const val PREFERENCES = "aura_operation_jobs"
        const val KEY_JOBS = "recent_jobs_json"
        const val MAX_JOBS = 50
        const val MAX_ERROR_LENGTH = 600
    }
}
