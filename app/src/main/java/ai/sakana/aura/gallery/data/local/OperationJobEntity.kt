package ai.sakana.aura.gallery.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/** Device-local operation history. Deliberately excluded from encrypted backups. */
@Entity(tableName = "operation_jobs", indices = [Index("createdAtEpochMillis")])
data class OperationJobEntity(
    @PrimaryKey val id: String,
    val operation: String,
    val status: String,
    val createdAtEpochMillis: Long,
    val updatedAtEpochMillis: Long,
    val startedAtEpochMillis: Long?,
    val finishedAtEpochMillis: Long?,
    val progress: Int,
    val sourceContentUri: String?,
    val pendingOutputUri: String?,
    val publishedOutputUri: String?,
    val message: String?,
    val error: String?,
)
