package ai.sakana.aura.gallery.data.local

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

/** Local-only Aura Agent conversation history. Retention is bounded by AgentMessageDao. */
@Entity(tableName = "agent_messages")
data class AgentMessageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val fromUser: Boolean,
    val text: String,
    val createdAtEpochMillis: Long,
    @ColumnInfo(defaultValue = "'[]'") val attachmentUrisJson: String = "[]",
)
