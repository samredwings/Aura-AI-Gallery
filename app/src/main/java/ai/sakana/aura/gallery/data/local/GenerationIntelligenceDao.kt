package ai.sakana.aura.gallery.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface GenerationIntelligenceDao {
    @Query("SELECT * FROM generation_provenance WHERE mediaItemId = :mediaItemId LIMIT 1")
    fun observeProvenance(mediaItemId: Long): Flow<GenerationProvenanceEntity?>

    @Query("SELECT * FROM generation_provenance ORDER BY extractedAtEpochMillis DESC")
    fun observeAllProvenance(): Flow<List<GenerationProvenanceEntity>>

    @Query("SELECT * FROM generation_provenance WHERE mediaItemId = :mediaItemId LIMIT 1")
    suspend fun getProvenance(mediaItemId: Long): GenerationProvenanceEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertProvenance(provenance: GenerationProvenanceEntity)

    @Query("UPDATE generation_provenance SET metadataTrust = 'USER_CONFIRMED' WHERE mediaItemId = :mediaItemId AND providerId IN ('comfyui', 'automatic1111') AND metadataTrust = 'UNVERIFIED'")
    suspend fun confirmProvenanceMetadata(mediaItemId: Long): Int

    @Query("DELETE FROM generation_provenance WHERE mediaItemId = :mediaItemId")
    suspend fun deleteProvenance(mediaItemId: Long)

    @Query("SELECT * FROM media_relationships WHERE fromMediaItemId = :mediaItemId OR toMediaItemId = :mediaItemId ORDER BY createdAtEpochMillis DESC")
    fun observeRelationships(mediaItemId: Long): Flow<List<MediaRelationshipEntity>>

    @Query("SELECT * FROM media_relationships ORDER BY createdAtEpochMillis DESC")
    fun observeAllRelationships(): Flow<List<MediaRelationshipEntity>>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertRelationship(relationship: MediaRelationshipEntity): Long

    @Query("UPDATE media_relationships SET reviewState = :reviewState, reviewedAtEpochMillis = :reviewedAtEpochMillis, evidenceSource = CASE WHEN :reviewState = 'CONFIRMED' THEN 'USER' ELSE evidenceSource END WHERE id = :relationshipId")
    suspend fun reviewRelationship(relationshipId: Long, reviewState: String, reviewedAtEpochMillis: Long): Int

    @Query("SELECT * FROM generation_characters ORDER BY updatedAtEpochMillis DESC")
    fun observeCharacters(): Flow<List<GenerationCharacterEntity>>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertCharacter(character: GenerationCharacterEntity)

    @Query("UPDATE generation_characters SET name = :name, updatedAtEpochMillis = :updatedAtEpochMillis WHERE id = :characterId")
    suspend fun renameCharacter(characterId: String, name: String, updatedAtEpochMillis: Long): Int

    @Query("DELETE FROM generation_characters WHERE id = :characterId")
    suspend fun deleteCharacter(characterId: String): Int

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun addCharacterMember(member: GenerationCharacterMemberEntity): Long

    @Query("SELECT EXISTS(SELECT 1 FROM generation_character_members WHERE characterId = :characterId AND mediaItemId = :mediaItemId AND membershipSource = 'USER_CONFIRMED')")
    suspend fun hasCharacterMember(characterId: String, mediaItemId: Long): Boolean

    @Query("DELETE FROM generation_character_members WHERE characterId = :characterId AND mediaItemId = :mediaItemId")
    suspend fun removeCharacterMember(characterId: String, mediaItemId: Long): Int

    @Query("SELECT * FROM generation_character_members WHERE characterId = :characterId ORDER BY addedAtEpochMillis DESC")
    fun observeCharacterMembers(characterId: String): Flow<List<GenerationCharacterMemberEntity>>

    @Query("SELECT * FROM generation_character_members ORDER BY addedAtEpochMillis DESC")
    fun observeAllCharacterMembers(): Flow<List<GenerationCharacterMemberEntity>>

    @Query("SELECT * FROM generation_character_references WHERE characterId = :characterId ORDER BY CASE referenceRole WHEN 'PRIMARY' THEN 0 ELSE 1 END, createdAtEpochMillis")
    fun observeCharacterReferences(characterId: String): Flow<List<GenerationCharacterReferenceEntity>>

    @Query("SELECT * FROM generation_character_references ORDER BY characterId, CASE referenceRole WHEN 'PRIMARY' THEN 0 ELSE 1 END, createdAtEpochMillis")
    fun observeAllCharacterReferences(): Flow<List<GenerationCharacterReferenceEntity>>

    @Query("SELECT EXISTS(SELECT 1 FROM generation_character_references WHERE characterId = :characterId AND mediaItemId = :mediaItemId)")
    suspend fun hasCharacterReference(characterId: String, mediaItemId: Long): Boolean

    @Query("SELECT EXISTS(SELECT 1 FROM media_items WHERE id = :mediaItemId AND mediaType = 'IMAGE' AND mimeType LIKE 'image/%')")
    suspend fun isReferenceImage(mediaItemId: Long): Boolean

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCharacterReference(reference: GenerationCharacterReferenceEntity)

    @Query("UPDATE generation_character_references SET referenceRole = 'SUPPORTING' WHERE characterId = :characterId AND referenceRole = 'PRIMARY'")
    suspend fun demotePrimaryCharacterReferences(characterId: String)

    @Query("DELETE FROM generation_character_references WHERE characterId = :characterId AND mediaItemId = :mediaItemId")
    suspend fun deleteCharacterReference(characterId: String, mediaItemId: Long): Int

    @Transaction
    suspend fun addCharacterReferenceIfEligible(reference: GenerationCharacterReferenceEntity): Boolean {
        if (!hasCharacterMember(reference.characterId, reference.mediaItemId) || !isReferenceImage(reference.mediaItemId)) {
            return false
        }
        if (reference.referenceRole == "PRIMARY") {
            demotePrimaryCharacterReferences(reference.characterId)
        }
        upsertCharacterReference(reference)
        return true
    }

    @Query("UPDATE generation_character_references SET referenceRole = :referenceRole, createdAtEpochMillis = :updatedAtEpochMillis WHERE characterId = :characterId AND mediaItemId = :mediaItemId")
    suspend fun updateCharacterReferenceRole(
        characterId: String,
        mediaItemId: Long,
        referenceRole: String,
        updatedAtEpochMillis: Long,
    ): Int

    @Transaction
    suspend fun changeCharacterReferenceRole(
        characterId: String,
        mediaItemId: Long,
        referenceRole: String,
        updatedAtEpochMillis: Long,
    ): Boolean {
        if (!hasCharacterMember(characterId, mediaItemId) ||
            !hasCharacterReference(characterId, mediaItemId) ||
            !isReferenceImage(mediaItemId)
        ) return false
        if (referenceRole == "PRIMARY") demotePrimaryCharacterReferences(characterId)
        return updateCharacterReferenceRole(characterId, mediaItemId, referenceRole, updatedAtEpochMillis) == 1
    }

    @Transaction
    suspend fun removeCharacterMemberAndReference(characterId: String, mediaItemId: Long): Int {
        deleteCharacterReference(characterId, mediaItemId)
        return removeCharacterMember(characterId, mediaItemId)
    }

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertVisualFeature(feature: GenerationVisualFeatureEntity)

    @Query("SELECT * FROM generation_visual_features WHERE mediaItemId = :mediaItemId ORDER BY featureModelId, frameTimeMillis")
    suspend fun getVisualFeatures(mediaItemId: Long): List<GenerationVisualFeatureEntity>

    @Query("SELECT * FROM generation_visual_features WHERE mediaItemId = :mediaItemId AND featureModelId = :featureModelId ORDER BY frameTimeMillis")
    suspend fun getVisualFeatures(mediaItemId: Long, featureModelId: String): List<GenerationVisualFeatureEntity>

    @Query("SELECT COUNT(*) FROM generation_visual_features WHERE featureModelId = :featureModelId")
    fun observeVisualFeatureCount(featureModelId: String): Flow<Int>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertVisualFeatures(features: List<GenerationVisualFeatureEntity>)

    @Query("DELETE FROM generation_visual_features WHERE mediaItemId = :mediaItemId AND featureModelId = :featureModelId")
    suspend fun deleteVisualFeatures(mediaItemId: Long, featureModelId: String)

    @Transaction
    suspend fun replaceVisualFeatures(
        mediaItemId: Long,
        featureModelId: String,
        features: List<GenerationVisualFeatureEntity>,
    ) {
        deleteVisualFeatures(mediaItemId, featureModelId)
        if (features.isNotEmpty()) upsertVisualFeatures(features)
    }

    @Query("DELETE FROM generation_visual_features WHERE mediaItemId = :mediaItemId")
    suspend fun deleteVisualFeatures(mediaItemId: Long)
}
