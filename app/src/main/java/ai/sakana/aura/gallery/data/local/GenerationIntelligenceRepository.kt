package ai.sakana.aura.gallery.data.local

import ai.sakana.aura.gallery.domain.generation.GenerationIntelligenceRules
import ai.sakana.aura.gallery.domain.generation.MediaRelationshipType
import ai.sakana.aura.gallery.domain.generation.ParsedGenerationMetadata
import ai.sakana.aura.gallery.domain.generation.CharacterReferenceRole
import ai.sakana.aura.gallery.data.recognition.SceneVectorCodec
import kotlinx.coroutines.flow.Flow
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/** Enforces domain rules before generation metadata and relationships reach Room. */
@Singleton
class GenerationIntelligenceRepository @Inject constructor(
    private val dao: GenerationIntelligenceDao,
) {
    fun observeCharacters(): Flow<List<GenerationCharacterEntity>> = dao.observeCharacters()
    fun observeCharacterMembers(): Flow<List<GenerationCharacterMemberEntity>> = dao.observeAllCharacterMembers()
    fun observeCharacterReferences(): Flow<List<GenerationCharacterReferenceEntity>> = dao.observeAllCharacterReferences()
    fun observeRelationships(): Flow<List<MediaRelationshipEntity>> = dao.observeAllRelationships()
    fun observeProvenance(): Flow<List<GenerationProvenanceEntity>> = dao.observeAllProvenance()
    fun observeVideoKeyframeCount(): Flow<Int> = dao.observeVisualFeatureCount(VIDEO_KEYFRAME_FEATURE_MODEL_ID)

    suspend fun getVideoKeyframes(mediaItemId: Long): List<GenerationVisualFeatureEntity> =
        if (mediaItemId > 0L) dao.getVisualFeatures(mediaItemId, VIDEO_KEYFRAME_FEATURE_MODEL_ID) else emptyList()

    /** Replaces only this video's keyframe features; unrelated visual models remain intact. */
    suspend fun saveVideoKeyframes(
        mediaItemId: Long,
        sourceFingerprint: String,
        features: List<GenerationVisualFeatureEntity>,
    ): Boolean {
        if (mediaItemId <= 0L || !sourceFingerprint.matches(SHA256_PATTERN)) return false
        if (features.size > MAX_VIDEO_KEYFRAMES) return false
        if (features.any { feature ->
                feature.mediaItemId != mediaItemId ||
                    feature.featureModelId != VIDEO_KEYFRAME_FEATURE_MODEL_ID ||
                    feature.subjectIndex != 0 ||
                    feature.frameTimeMillis < 0L ||
                    feature.sourceFingerprint != sourceFingerprint ||
                    feature.dimensions !in 1..4096 ||
                    feature.vectorBytes.size != feature.dimensions * Float.SIZE_BYTES ||
                    feature.analyzedAtEpochMillis <= 0L ||
                    runCatching { SceneVectorCodec.decode(feature.vectorBytes, feature.dimensions) }.isFailure
            }
        ) return false
        if (features.map(GenerationVisualFeatureEntity::frameTimeMillis).distinct().size != features.size) return false
        dao.replaceVisualFeatures(mediaItemId, VIDEO_KEYFRAME_FEATURE_MODEL_ID, features)
        return true
    }

    suspend fun createCharacter(name: String, coverMediaItemId: Long?, now: Long = System.currentTimeMillis()): String? {
        val normalizedName = name.trim()
        if (!GenerationIntelligenceRules.isValidCharacterName(normalizedName)) return null
        if (coverMediaItemId != null && coverMediaItemId <= 0L) return null
        val id = UUID.randomUUID().toString()
        dao.insertCharacter(
            GenerationCharacterEntity(
                id = id,
                name = normalizedName,
                coverMediaItemId = coverMediaItemId,
                createdAtEpochMillis = now,
                updatedAtEpochMillis = now,
            ),
        )
        return id
    }

    suspend fun renameCharacter(characterId: String, name: String, now: Long = System.currentTimeMillis()): Boolean {
        val normalizedName = name.trim()
        if (characterId.isBlank() || !GenerationIntelligenceRules.isValidCharacterName(normalizedName)) return false
        return dao.renameCharacter(characterId, normalizedName, now) == 1
    }

    suspend fun deleteCharacter(characterId: String): Boolean =
        characterId.isNotBlank() && dao.deleteCharacter(characterId) == 1

    suspend fun addCharacterMember(characterId: String, mediaItemId: Long, now: Long = System.currentTimeMillis()): Boolean {
        if (characterId.isBlank() || mediaItemId <= 0L) return false
        val result = dao.addCharacterMember(
            GenerationCharacterMemberEntity(
                characterId = characterId,
                mediaItemId = mediaItemId,
                membershipSource = "USER_CONFIRMED",
                addedAtEpochMillis = now,
            ),
        )
        // Treat an already-present membership as success so retries are safe and idempotent.
        return result != -1L || dao.hasCharacterMember(characterId, mediaItemId)
    }

    suspend fun removeCharacterMember(characterId: String, mediaItemId: Long): Boolean =
        characterId.isNotBlank() && mediaItemId > 0L &&
            dao.removeCharacterMemberAndReference(characterId, mediaItemId) == 1

    /** Adds an image already explicitly confirmed as a member of this character group. */
    suspend fun addCharacterReference(
        characterId: String,
        mediaItemId: Long,
        referenceRole: String = CharacterReferenceRole.SUPPORTING,
        now: Long = System.currentTimeMillis(),
    ): Boolean {
        if (characterId.isBlank() || mediaItemId <= 0L || !CharacterReferenceRole.isValid(referenceRole)) return false
        return dao.addCharacterReferenceIfEligible(
            GenerationCharacterReferenceEntity(
                characterId = characterId,
                mediaItemId = mediaItemId,
                referenceRole = referenceRole,
                createdAtEpochMillis = now,
            ),
        )
    }

    suspend fun setCharacterReferenceRole(
        characterId: String,
        mediaItemId: Long,
        referenceRole: String,
        now: Long = System.currentTimeMillis(),
    ): Boolean {
        if (characterId.isBlank() || mediaItemId <= 0L || !CharacterReferenceRole.isValid(referenceRole)) return false
        return dao.changeCharacterReferenceRole(characterId, mediaItemId, referenceRole, now)
    }

    suspend fun removeCharacterReference(characterId: String, mediaItemId: Long): Boolean =
        characterId.isNotBlank() && mediaItemId > 0L && dao.deleteCharacterReference(characterId, mediaItemId) == 1

    suspend fun hasCharacterReference(characterId: String, mediaItemId: Long): Boolean =
        characterId.isNotBlank() && mediaItemId > 0L && dao.hasCharacterReference(characterId, mediaItemId)

    suspend fun saveEmbeddedMetadata(
        mediaItemId: Long,
        metadata: ParsedGenerationMetadata,
        now: Long = System.currentTimeMillis(),
    ): Boolean {
        if (metadata.metadataTrust != "UNVERIFIED" || metadata.providerId !in SUPPORTED_PROVIDERS) return false
        if (!GenerationIntelligenceRules.isValidProvenance(mediaItemId, null, null)) return false
        val modelId = metadata.modelId?.takeIf { it.isNotBlank() }?.take(MAX_IDENTIFIER_LENGTH)
        val seed = metadata.seed?.takeIf { it.isNotBlank() }?.take(MAX_SEED_LENGTH)
        val promptHash = metadata.promptHash?.takeIf { it.matches(SHA256_PATTERN) }
        val existing = dao.getProvenance(mediaItemId)
        // Embedded metadata is never allowed to replace first-party Aura job records.
        if (existing?.metadataTrust == "AURA_RECORDED") return false
        val unchangedUserConfirmedMetadata = existing?.metadataTrust == "USER_CONFIRMED" &&
            existing.providerId == metadata.providerId && existing.modelId == modelId &&
            existing.seed == seed && existing.promptHash == promptHash
        val trust = if (unchangedUserConfirmedMetadata) "USER_CONFIRMED" else "UNVERIFIED"
        dao.upsertProvenance(
            (existing ?: GenerationProvenanceEntity(mediaItemId = mediaItemId, extractedAtEpochMillis = now)).copy(
                originKind = existing?.originKind?.takeIf { it == "AURA_JOB" || it == "USER_MARKED" } ?: "EMBEDDED_METADATA",
                providerId = metadata.providerId,
                modelId = modelId,
                seed = seed,
                promptHash = promptHash,
                prompt = null,
                metadataTrust = trust,
                extractedAtEpochMillis = now,
            ),
        )
        return true
    }

    /** Creates an explicit user-confirmed edge. The from/to order is meaningful for lineage. */
    suspend fun createRelationship(
        fromMediaItemId: Long,
        toMediaItemId: Long,
        relationshipType: String,
        now: Long = System.currentTimeMillis(),
    ): Boolean {
        if (relationshipType !in USER_CREATABLE_RELATIONSHIPS) return false
        if (!GenerationIntelligenceRules.isValidRelationship(
                fromMediaItemId = fromMediaItemId,
                toMediaItemId = toMediaItemId,
                relationshipType = relationshipType,
                evidenceSource = "USER",
                confidenceScore = null,
                algorithmVersion = null,
            )
        ) return false
        val endpoints = GenerationIntelligenceRules.normalizeRelationshipEndpoints(
            fromMediaItemId,
            toMediaItemId,
            relationshipType,
        ) ?: return false
        val id = dao.insertRelationship(
            MediaRelationshipEntity(
                fromMediaItemId = endpoints.first,
                toMediaItemId = endpoints.second,
                relationshipType = relationshipType,
                evidenceSource = "USER",
                reviewState = "CONFIRMED",
                createdAtEpochMillis = now,
                reviewedAtEpochMillis = now,
            ),
        )
        if (id <= 0L) return false

        if (relationshipType == MediaRelationshipType.DERIVED_FROM.name) {
            val existing = dao.getProvenance(toMediaItemId)
            // An explicit relationship is stored separately. Never downgrade or overwrite
            // authoritative first-party Aura job provenance as a side effect of adding a link.
            if (existing?.metadataTrust != "AURA_RECORDED") {
                dao.upsertProvenance(
                    (existing ?: GenerationProvenanceEntity(mediaItemId = toMediaItemId, extractedAtEpochMillis = now)).copy(
                        originKind = "USER_MARKED",
                        parentMediaItemId = fromMediaItemId,
                        metadataTrust = existing?.metadataTrust ?: "USER_CONFIRMED",
                        extractedAtEpochMillis = now,
                    ),
                )
            }
        }
        return true
    }

    suspend fun confirmEmbeddedMetadata(mediaItemId: Long): Boolean =
        mediaItemId > 0L && dao.confirmProvenanceMetadata(mediaItemId) == 1

    suspend fun reviewRelationship(relationshipId: Long, reviewState: String, now: Long = System.currentTimeMillis()): Boolean {
        if (relationshipId <= 0L || reviewState !in REVIEW_STATES) return false
        return dao.reviewRelationship(relationshipId, reviewState, now) == 1
    }

    private companion object {
        val SUPPORTED_PROVIDERS = setOf("comfyui", "automatic1111")
        val USER_CREATABLE_RELATIONSHIPS = setOf(
            MediaRelationshipType.SAME_CHARACTER.name,
            MediaRelationshipType.DERIVED_FROM.name,
            MediaRelationshipType.SAME_GENERATION_JOB.name,
            MediaRelationshipType.VISUALLY_SIMILAR.name,
            MediaRelationshipType.SAME_SCENE.name,
            MediaRelationshipType.CONTINUATION_OF.name,
        )
        val REVIEW_STATES = setOf("CONFIRMED", "REJECTED")
        val SHA256_PATTERN = Regex("^[a-f0-9]{64}$")
        const val MAX_IDENTIFIER_LENGTH = 200
        const val MAX_SEED_LENGTH = 128
    }
}

internal const val VIDEO_KEYFRAME_FEATURE_MODEL_ID = "mobilenet_v3_small_scene_video_6_v1"
internal const val MAX_VIDEO_KEYFRAMES = 6
