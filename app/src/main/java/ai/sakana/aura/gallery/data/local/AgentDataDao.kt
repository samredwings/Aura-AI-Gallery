package ai.sakana.aura.gallery.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface MediaVersionDao {
    @Query("SELECT * FROM media_versions ORDER BY createdAtEpochMillis DESC, id DESC")
    fun observeAllVersions(): Flow<List<MediaVersionEntity>>

    @Query("SELECT * FROM media_versions WHERE sourceContentUri = :sourceUri OR versionContentUri = :sourceUri ORDER BY createdAtEpochMillis DESC")
    fun observeVersions(sourceUri: String): Flow<List<MediaVersionEntity>>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertVersion(version: MediaVersionEntity): Long

    @Query("SELECT * FROM media_versions WHERE versionContentUri = :versionUri LIMIT 1")
    suspend fun findVersion(versionUri: String): MediaVersionEntity?
}

@Dao
interface AgentSkillDao {
    @Query("SELECT * FROM agent_skills ORDER BY name COLLATE NOCASE ASC")
    fun observeSkills(): Flow<List<AgentSkillEntity>>

    @Query("SELECT * FROM agent_skills WHERE enabled = 1 ORDER BY name COLLATE NOCASE ASC")
    suspend fun getEnabledSkills(): List<AgentSkillEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSkill(skill: AgentSkillEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertBundledSkillIfMissing(skill: AgentSkillEntity)

    @Query("UPDATE agent_skills SET enabled = :enabled WHERE id = :id")
    suspend fun setSkillEnabled(id: String, enabled: Boolean)

    @Query("DELETE FROM agent_skills WHERE id = :id")
    suspend fun deleteSkill(id: String)
}


@Dao
interface AgentMessageDao {
    @Query("SELECT * FROM agent_messages ORDER BY id DESC LIMIT :limit")
    suspend fun getLatestMessages(limit: Int): List<AgentMessageEntity>

    @Insert
    suspend fun insertMessage(message: AgentMessageEntity): Long

    @Query("DELETE FROM agent_messages WHERE id NOT IN (SELECT id FROM agent_messages ORDER BY id DESC LIMIT :maxMessages)")
    suspend fun trimToLatest(maxMessages: Int)

    @Transaction
    suspend fun appendMessage(message: AgentMessageEntity, maxMessages: Int): Long {
        require(maxMessages > 0) { "Message history limit must be positive." }
        val insertedId = insertMessage(message)
        trimToLatest(maxMessages)
        return insertedId
    }

    @Query("DELETE FROM agent_messages")
    suspend fun clearHistory()
}


@Dao
interface AgentMemoryDao {
    @Query("SELECT * FROM agent_memories ORDER BY updatedAtEpochMillis DESC, id ASC")
    fun observeMemories(): Flow<List<AgentMemoryEntity>>

    @Query("SELECT * FROM agent_memories ORDER BY updatedAtEpochMillis DESC, id ASC LIMIT :limit")
    suspend fun getLatestMemories(limit: Int): List<AgentMemoryEntity>

    @Query("SELECT COUNT(*) FROM agent_memories")
    suspend fun countMemories(): Int

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertMemory(memory: AgentMemoryEntity)

    @Query("DELETE FROM agent_memories WHERE id = :id")
    suspend fun deleteMemory(id: String)

    @Query("DELETE FROM agent_memories")
    suspend fun clearMemories()
}
