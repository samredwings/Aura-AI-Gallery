package ai.sakana.aura.gallery.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface GenerationIntelligenceDao {
    @Query("SELECT * FROM generation_provenance WHERE mediaItemId = :mediaItemId LIMIT 1")
    fun observeProvenance(mediaItemId: Long): Flow<GenerationProvenanceEntity?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertProvenance(provenance: GenerationProvenanceEntity)

    @Query("DELETE FROM generation_provenance WHERE mediaItemId = :mediaItemId")
    suspend fun deleteProvenance(mediaItemId: Long)

    @Query("SELECT * FROM media_relationships WHERE fromMediaItemId = :mediaItemId OR toMediaItemId = :mediaItemId ORDER BY createdAtEpochMillis DESC")
    fun observeRelationships(mediaItemId: Long): Flow<List<MediaRelationshipEntity>>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertRelationship(relationship: MediaRelationshipEntity): Long

    @Query("UPDATE media_relationships SET reviewState = :reviewState, reviewedAtEpochMillis = :reviewedAtEpochMillis WHERE id = :relationshipId")
    suspend fun reviewRelationship(relationshipId: Long, reviewState: String, reviewedAtEpochMillis: Long): Int

    @Query("SELECT * FROM generation_characters ORDER BY updatedAtEpochMillis DESC")
    fun observeCharacters(): Flow<List<GenerationCharacterEntity>>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertCharacter(character: GenerationCharacterEntity)

    @Query("UPDATE generation_characters SET name = :name, updatedAtEpochMillis = :updatedAtEpochMillis WHERE id = :characterId")
    suspend fun renameCharacter(characterId: String, name: String, updatedAtEpochMillis: Long): Int

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun addCharacterMember(member: GenerationCharacterMemberEntity): Long

    @Query("DELETE FROM generation_character_members WHERE characterId = :characterId AND mediaItemId = :mediaItemId")
    suspend fun removeCharacterMember(characterId: String, mediaItemId: Long): Int

    @Query("SELECT * FROM generation_character_members WHERE characterId = :characterId ORDER BY addedAtEpochMillis DESC")
    fun observeCharacterMembers(characterId: String): Flow<List<GenerationCharacterMemberEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertVisualFeature(feature: GenerationVisualFeatureEntity)

    @Query("SELECT * FROM generation_visual_features WHERE mediaItemId = :mediaItemId ORDER BY featureModelId, frameTimeMillis")
    suspend fun getVisualFeatures(mediaItemId: Long): List<GenerationVisualFeatureEntity>

    @Query("DELETE FROM generation_visual_features WHERE mediaItemId = :mediaItemId")
    suspend fun deleteVisualFeatures(mediaItemId: Long)
}
