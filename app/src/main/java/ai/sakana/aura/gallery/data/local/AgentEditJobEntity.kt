package ai.sakana.aura.gallery.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/** Durable lifecycle record for a user-approved Agent editing request. */
@Entity(tableName = "agent_edit_jobs", indices = [
    Index(value = ["stage", "updatedAtEpochMillis"]),
    Index(value = ["requestMessageId"]),
])
data class AgentEditJobEntity(
    @PrimaryKey val id: String,
    val requestMessageId: Long?,
    val requestText: String,
    val attachmentUrisJson: String,
    val stage: String,
    val planJson: String?,
    val previewContentUri: String?,
    val committedVersionContentUri: String?,
    val providerId: String?,
    val requiresCloudApproval: Boolean,
    val cloudApprovedAtEpochMillis: Long?,
    val createdAtEpochMillis: Long,
    val updatedAtEpochMillis: Long,
    val errorMessage: String?,
)
