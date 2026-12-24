package ai.sakana.aura.gallery.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface OperationJobDao {
    @Insert
    fun insert(job: OperationJobEntity)

    @Update
    fun update(job: OperationJobEntity)

    @Query("SELECT * FROM operation_jobs WHERE id = :id")
    fun get(id: String): OperationJobEntity?

    @Query("SELECT * FROM operation_jobs ORDER BY createdAtEpochMillis DESC LIMIT :limit")
    fun latest(limit: Int): List<OperationJobEntity>

    @Query("SELECT * FROM operation_jobs ORDER BY createdAtEpochMillis DESC LIMIT :limit")
    fun observeLatest(limit: Int): Flow<List<OperationJobEntity>>

    @Query("SELECT * FROM operation_jobs WHERE status NOT IN ('SUCCEEDED','PARTIAL','FAILED','CANCELLED','INTERRUPTED')")
    fun unfinished(): List<OperationJobEntity>

    @Query("SELECT * FROM operation_jobs WHERE pendingOutputUri IS NOT NULL AND status IN ('SUCCEEDED','PARTIAL','FAILED','CANCELLED','INTERRUPTED')")
    fun finishedWithPendingOutput(): List<OperationJobEntity>

    /** Never prunes unfinished jobs or jobs that still need output cleanup. */
    @Query(
        "DELETE FROM operation_jobs WHERE pendingOutputUri IS NULL " +
            "AND status IN ('SUCCEEDED','PARTIAL','FAILED','CANCELLED','INTERRUPTED') " +
            "AND id NOT IN (SELECT id FROM operation_jobs ORDER BY createdAtEpochMillis DESC LIMIT :keep)",
    )
    fun prune(keep: Int)

    @Transaction
    fun insertAndPrune(job: OperationJobEntity, keep: Int) {
        insert(job)
        prune(keep)
    }
}
