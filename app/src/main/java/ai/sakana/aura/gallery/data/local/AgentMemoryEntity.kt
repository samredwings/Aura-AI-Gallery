package ai.sakana.aura.gallery.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/** User-authored memory notes. They remain local and are only sent to the local model when enabled. */
@Entity(tableName = "agent_memories", indices = [Index(value = ["updatedAtEpochMillis"])])
data class AgentMemoryEntity(
    @PrimaryKey val id: String,
    val content: String,
    val createdAtEpochMillis: Long,
    val updatedAtEpochMillis: Long,
)
