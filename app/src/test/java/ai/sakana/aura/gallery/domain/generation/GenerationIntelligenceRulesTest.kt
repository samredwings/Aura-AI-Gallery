package ai.sakana.aura.gallery.domain.generation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GenerationIntelligenceRulesTest {
    @Test
    fun `generation provenance rejects a media item as its own parent`() {
        assertFalse(
            GenerationIntelligenceRules.isValidProvenance(
                mediaItemId = 7L,
                parentMediaItemId = 7L,
                prompt = "variation",
            ),
        )
    }

    @Test
    fun `generation provenance accepts missing metadata and nullable parent`() {
        assertTrue(
            GenerationIntelligenceRules.isValidProvenance(
                mediaItemId = 7L,
                parentMediaItemId = null,
                prompt = null,
            ),
        )
    }

    @Test
    fun `generation provenance rejects blank and overlong prompts only when supplied`() {
        assertFalse(GenerationIntelligenceRules.isValidProvenance(7L, null, "   "))
        assertFalse(GenerationIntelligenceRules.isValidProvenance(7L, null, "x".repeat(4_097)))
    }

    @Test
    fun `relationship proposals reject self-links and invalid scores`() {
        assertFalse(GenerationIntelligenceRules.isValidRelationship(7L, 7L, "SAME_CHARACTER", "VISUAL_MODEL", 0.9f, "char-v1"))
        assertFalse(GenerationIntelligenceRules.isValidRelationship(7L, 8L, "SAME_CHARACTER", "VISUAL_MODEL", Float.NaN, "char-v1"))
        assertFalse(GenerationIntelligenceRules.isValidRelationship(7L, 8L, "SAME_CHARACTER", "VISUAL_MODEL", 1.2f, "char-v1"))
    }

    @Test
    fun `visual model relationship requires a versioned model identifier`() {
        assertFalse(GenerationIntelligenceRules.isValidRelationship(7L, 8L, "VISUALLY_SIMILAR", "VISUAL_MODEL", 0.8f, null))
        assertFalse(GenerationIntelligenceRules.isValidRelationship(7L, 8L, "VISUALLY_SIMILAR", "VISUAL_MODEL", 0.8f, "  "))
        assertTrue(GenerationIntelligenceRules.isValidRelationship(7L, 8L, "VISUALLY_SIMILAR", "VISUAL_MODEL", 0.8f, "mobile-embedder-v1"))
    }

    @Test
    fun `provenance links and user-confirmed relationships permit nullable scores`() {
        assertTrue(GenerationIntelligenceRules.isValidRelationship(7L, 8L, "DERIVED_FROM", "PROVENANCE", null, null))
        assertTrue(GenerationIntelligenceRules.isValidRelationship(7L, 8L, "SAME_CHARACTER", "USER", null, null))
    }

    @Test
    fun `unknown relationship kinds and evidence sources are rejected`() {
        assertFalse(GenerationIntelligenceRules.isValidRelationship(7L, 8L, "FACE_MATCH", "VISUAL_MODEL", 0.8f, "v1"))
        assertFalse(GenerationIntelligenceRules.isValidRelationship(7L, 8L, "VISUALLY_SIMILAR", "REMOTE_API", 0.8f, "v1"))
    }

    @Test
    fun `symmetric relationships normalize endpoint order`() {
        assertEquals(
            7L to 8L,
            GenerationIntelligenceRules.normalizeRelationshipEndpoints(8L, 7L, "SAME_CHARACTER"),
        )
        assertEquals(
            7L to 8L,
            GenerationIntelligenceRules.normalizeRelationshipEndpoints(7L, 8L, "VISUALLY_SIMILAR"),
        )
    }

    @Test
    fun `directional relationships preserve endpoint order`() {
        assertEquals(
            8L to 7L,
            GenerationIntelligenceRules.normalizeRelationshipEndpoints(8L, 7L, "DERIVED_FROM"),
        )
        assertEquals(
            8L to 7L,
            GenerationIntelligenceRules.normalizeRelationshipEndpoints(8L, 7L, "CONTINUATION_OF"),
        )
    }

    @Test
    fun `relationship endpoint normalization rejects invalid identifiers and unknown types`() {
        assertEquals(null, GenerationIntelligenceRules.normalizeRelationshipEndpoints(7L, 7L, "SAME_CHARACTER"))
        assertEquals(null, GenerationIntelligenceRules.normalizeRelationshipEndpoints(0L, 7L, "SAME_CHARACTER"))
        assertEquals(null, GenerationIntelligenceRules.normalizeRelationshipEndpoints(7L, 8L, "UNKNOWN"))
    }

}
