package ai.sakana.aura.gallery.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction

@Dao
interface AgentPendingActionDao {
    @Query("SELECT * FROM agent_pending_actions ORDER BY sequence ASC")
    suspend fun getPendingActions(): List<AgentPendingActionEntity>

    @Query("DELETE FROM agent_pending_actions")
    suspend fun clearPendingActions()

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertPendingActions(actions: List<AgentPendingActionEntity>)

    /** Replaces the one outstanding proposal, so stale actions cannot be approved accidentally. */
    @Transaction
    suspend fun replacePendingActions(actions: List<AgentPendingActionEntity>) {
        clearPendingActions()
        if (actions.isNotEmpty()) insertPendingActions(actions)
    }

    /** Atomically consumes an approved proposal. A repeated tap or process callback gets no rows. */
    @Transaction
    suspend fun takePendingActions(): List<AgentPendingActionEntity> {
        val actions = getPendingActions()
        clearPendingActions()
        return actions
    }
}
