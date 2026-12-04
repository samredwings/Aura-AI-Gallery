package ai.sakana.aura.gallery.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

/** An unapproved local-agent action. Rows are removed atomically only after the user approves them. */
@Entity(tableName = "agent_pending_actions")
data class AgentPendingActionEntity(
    @PrimaryKey val id: String,
    val sequence: Int,
    val tool: String,
    val argumentsJson: String,
    val originalUserPrompt: String,
    val createdAtEpochMillis: Long,
)
