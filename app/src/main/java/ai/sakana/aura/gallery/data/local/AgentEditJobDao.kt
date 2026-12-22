package ai.sakana.aura.gallery.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface AgentEditJobDao {
    @Query("SELECT * FROM agent_edit_jobs WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): AgentEditJobEntity?

    @Query("SELECT * FROM agent_edit_jobs WHERE requestMessageId = :messageId ORDER BY createdAtEpochMillis ASC")
    suspend fun getForRequest(messageId: Long): List<AgentEditJobEntity>

    @Query("SELECT * FROM agent_edit_jobs ORDER BY updatedAtEpochMillis DESC LIMIT 100")
    fun observeRecent(): Flow<List<AgentEditJobEntity>>

    @Query("SELECT * FROM agent_edit_jobs WHERE stage IN ('PROCESSING', 'PREVIEW_READY')")
    suspend fun getRecoverable(): List<AgentEditJobEntity>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(job: AgentEditJobEntity)

    @Update
    suspend fun update(job: AgentEditJobEntity): Int

    @Transaction
    suspend fun updateIfStage(id: String, expectedStage: String, replacement: AgentEditJobEntity): Boolean {
        val current = getById(id) ?: return false
        if (current.stage != expectedStage || replacement.id != id) return false
        return update(replacement) == 1
    }
}
