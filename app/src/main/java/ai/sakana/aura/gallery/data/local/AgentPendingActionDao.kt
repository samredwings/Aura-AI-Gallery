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

    /** Atomically consumes only the exact proposal the user reviewed. */
    @Transaction
    suspend fun takePendingActions(expectedIds: List<String>): List<AgentPendingActionEntity>? {
        val actions = getPendingActions()
        if (!PendingActionClaimPolicy.matches(expectedIds, actions.map { it.id })) return null
        clearPendingActions()
        return actions
    }
}

/** Pure comparison kept testable independently from Room. Ordering is part of the reviewed proposal. */
internal object PendingActionClaimPolicy {
    fun matches(expectedIds: List<String>, currentIds: List<String>): Boolean =
        expectedIds.isNotEmpty() && expectedIds == currentIds
}
