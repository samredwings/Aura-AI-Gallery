package ai.sakana.aura.gallery.domain.generation

/** Relationship labels are intentionally separate from personal face identity. */
enum class MediaRelationshipType {
    SAME_CHARACTER,
    DERIVED_FROM,
    SAME_GENERATION_JOB,
    VISUALLY_SIMILAR,
    SAME_SCENE,
    CONTINUATION_OF,
    VIDEO_FRAME_OF,
}

enum class RelationshipEvidenceSource { PROVENANCE, VISUAL_MODEL, HEURISTIC, USER }
enum class RelationshipReviewState { SUGGESTED, CONFIRMED, REJECTED }
enum class GenerationOriginKind { UNKNOWN, USER_MARKED, EMBEDDED_METADATA, AURA_JOB }
enum class GenerationMetadataTrust { UNVERIFIED, USER_CONFIRMED, AURA_RECORDED }
enum class CharacterMembershipSource { USER_CONFIRMED, MATCH_CONFIRMED }

/**
 * Conservative validation for generation metadata and cross-asset relationships.
 * Similarity scores are raw bounded model scores, not calibrated probabilities.
 */
object GenerationIntelligenceRules {
    const val MAX_PROMPT_LENGTH = 4_096

    fun isValidProvenance(
        mediaItemId: Long,
        parentMediaItemId: Long?,
        prompt: String?,
    ): Boolean {
        if (mediaItemId <= 0L) return false
        if (parentMediaItemId != null && (parentMediaItemId <= 0L || parentMediaItemId == mediaItemId)) return false
        if (prompt != null && (prompt.isBlank() || prompt.length > MAX_PROMPT_LENGTH)) return false
        return true
    }

    fun isValidRelationship(
        fromMediaItemId: Long,
        toMediaItemId: Long,
        relationshipType: String,
        evidenceSource: String,
        confidenceScore: Float?,
        algorithmVersion: String?,
    ): Boolean {
        if (fromMediaItemId <= 0L || toMediaItemId <= 0L || fromMediaItemId == toMediaItemId) return false
        if (runCatching { MediaRelationshipType.valueOf(relationshipType) }.isFailure) return false
        val evidence = runCatching { RelationshipEvidenceSource.valueOf(evidenceSource) }.getOrNull() ?: return false
        if (confidenceScore != null && (!confidenceScore.isFinite() || confidenceScore !in 0f..1f)) return false
        if (evidence == RelationshipEvidenceSource.VISUAL_MODEL && algorithmVersion.isNullOrBlank()) return false
        if (algorithmVersion != null && algorithmVersion.length > MAX_ALGORITHM_VERSION_LENGTH) return false
        return true
    }

    /**
     * Produces a stable endpoint order for symmetric edges. Lineage and sequence edges keep
     * their direction so a child/source or later/earlier relationship is never reversed.
     */
    fun normalizeRelationshipEndpoints(
        fromMediaItemId: Long,
        toMediaItemId: Long,
        relationshipType: String,
    ): Pair<Long, Long>? {
        if (fromMediaItemId <= 0L || toMediaItemId <= 0L || fromMediaItemId == toMediaItemId) return null
        val type = runCatching { MediaRelationshipType.valueOf(relationshipType) }.getOrNull() ?: return null
        val symmetric = type in setOf(
            MediaRelationshipType.SAME_CHARACTER,
            MediaRelationshipType.SAME_GENERATION_JOB,
            MediaRelationshipType.VISUALLY_SIMILAR,
            MediaRelationshipType.SAME_SCENE,
        )
        return if (symmetric && fromMediaItemId > toMediaItemId) {
            toMediaItemId to fromMediaItemId
        } else {
            fromMediaItemId to toMediaItemId
        }
    }

    fun isValidCharacterName(name: String): Boolean = name.trim().isNotEmpty() && name.trim().length <= MAX_CHARACTER_NAME_LENGTH

    const val MAX_CHARACTER_NAME_LENGTH = 80
    const val MAX_ALGORITHM_VERSION_LENGTH = 120
}
