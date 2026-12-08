package ai.sakana.aura.gallery.data.local

import androidx.room.Room
import ai.sakana.aura.gallery.data.recognition.SceneVectorCodec
import ai.sakana.aura.gallery.domain.generation.CharacterReferenceRole
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class GenerationIntelligenceDaoTest {
    private lateinit var database: AuraGalleryDatabase
    private lateinit var dao: GenerationIntelligenceDao

    @Before
    fun setUp() {
        database = Room.inMemoryDatabaseBuilder(
            InstrumentationRegistry.getInstrumentation().targetContext,
            AuraGalleryDatabase::class.java,
        ).allowMainThreadQueries().build()
        dao = database.generationIntelligenceDao()
        runBlocking { database.mediaItemDao().upsertAll(listOf(media(1), media(2))) }
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun provenanceAndTypedRelationshipsAreStoredWithoutUsingFaceIdentityTables() = runBlocking {
        val provenance = GenerationProvenanceEntity(
            mediaItemId = 2L,
            originKind = "EMBEDDED_METADATA",
            providerId = "comfyui",
            modelId = "checkpoint-a",
            parentMediaItemId = 1L,
            promptHash = "local-sha256",
            metadataTrust = "UNVERIFIED",
            extractedAtEpochMillis = 100L,
        )
        dao.upsertProvenance(provenance)
        val relationshipId = dao.insertRelationship(
            MediaRelationshipEntity(
                fromMediaItemId = 1L,
                toMediaItemId = 2L,
                relationshipType = "DERIVED_FROM",
                evidenceSource = "PROVENANCE",
                createdAtEpochMillis = 101L,
            ),
        )

        assertEquals(provenance, dao.observeProvenance(2L).first())
        assertTrue(relationshipId > 0L)
        val relationship = dao.observeRelationships(2L).first().single()
        assertEquals("DERIVED_FROM", relationship.relationshipType)
        assertEquals("PROVENANCE", relationship.evidenceSource)
        assertEquals("SUGGESTED", relationship.reviewState)
    }

    @Test
    fun characterMembershipIsUserManagedAndDuplicateRelationshipsAreIgnored() = runBlocking {
        dao.insertCharacter(
            GenerationCharacterEntity(
                id = "character-1",
                name = "Fictional character",
                coverMediaItemId = 1L,
                createdAtEpochMillis = 1L,
                updatedAtEpochMillis = 1L,
            ),
        )
        val firstMemberId = dao.addCharacterMember(
            GenerationCharacterMemberEntity("character-1", 1L, "USER_CONFIRMED", 2L),
        )
        assertTrue(firstMemberId != -1L)
        assertEquals(1, dao.observeCharacterMembers("character-1").first().size)

        val edge = MediaRelationshipEntity(
            fromMediaItemId = 1L,
            toMediaItemId = 2L,
            relationshipType = "SAME_CHARACTER",
            evidenceSource = "USER",
            createdAtEpochMillis = 3L,
        )
        assertTrue(dao.insertRelationship(edge) > 0L)
        assertEquals(-1L, dao.insertRelationship(edge))
    }

    @Test
    fun repositoryValidatesWritesAndNormalizesSymmetricRelationships() = runBlocking {
        val repository = GenerationIntelligenceRepository(dao)
        assertEquals(null, repository.createCharacter("   ", null))
        val characterId = repository.createCharacter("  Nova  ", 1L)
        assertNotNull(characterId)
        assertTrue(repository.addCharacterMember(characterId!!, 1L))
        assertTrue(repository.addCharacterMember(characterId, 1L))
        assertEquals(1, dao.observeCharacterMembers(characterId).first().size)

        assertTrue(repository.createRelationship(2L, 1L, "SAME_CHARACTER", now = 5L))
        assertFalse(repository.createRelationship(1L, 2L, "SAME_CHARACTER", now = 6L))
        val edge = dao.observeAllRelationships().first().single()
        assertEquals(1L, edge.fromMediaItemId)
        assertEquals(2L, edge.toMediaItemId)
        assertEquals("USER", edge.evidenceSource)
        assertEquals("CONFIRMED", edge.reviewState)
        assertFalse(repository.createRelationship(1L, 1L, "DERIVED_FROM"))
        assertFalse(repository.reviewRelationship(edge.id, "PENDING"))
    }

    @Test
    fun characterReferenceImagesRequireMembershipAndKeepOnePrimaryAnchor() = runBlocking {
        val repository = GenerationIntelligenceRepository(dao)
        val characterId = requireNotNull(repository.createCharacter("Nova", null, now = 1L))
        database.mediaItemDao().upsertAll(listOf(media(3L).copy(mimeType = "video/mp4", mediaType = "VIDEO")))

        // A reference is not an implicit membership; the user must add the image first.
        assertFalse(repository.addCharacterReference(characterId, 1L, now = 2L))
        assertTrue(repository.addCharacterMember(characterId, 1L, now = 3L))
        assertTrue(repository.addCharacterMember(characterId, 2L, now = 4L))
        assertTrue(repository.addCharacterReference(characterId, 1L, CharacterReferenceRole.PRIMARY, now = 5L))
        assertTrue(repository.addCharacterReference(characterId, 2L, CharacterReferenceRole.SUPPORTING, now = 6L))

        var references = dao.observeCharacterReferences(characterId).first()
        assertEquals(2, references.size)
        assertEquals(1, references.count { it.referenceRole == CharacterReferenceRole.PRIMARY })
        assertEquals(1, references.count { it.referenceRole == CharacterReferenceRole.SUPPORTING })

        // Promoting another reference atomically demotes the previous primary.
        assertTrue(repository.setCharacterReferenceRole(characterId, 2L, CharacterReferenceRole.PRIMARY, now = 7L))
        references = dao.observeCharacterReferences(characterId).first()
        assertEquals(1, references.count { it.referenceRole == CharacterReferenceRole.PRIMARY })
        assertEquals(2L, references.single { it.referenceRole == CharacterReferenceRole.PRIMARY }.mediaItemId)
        assertEquals(CharacterReferenceRole.SUPPORTING, references.single { it.mediaItemId == 1L }.referenceRole)

        // Removing a reference does not remove membership or source media.
        assertTrue(repository.removeCharacterReference(characterId, 1L))
        assertFalse(repository.hasCharacterReference(characterId, 1L))
        assertTrue(dao.hasCharacterMember(characterId, 1L))
        assertTrue(repository.hasCharacterReference(characterId, 2L))

        // Removing membership also removes its reference row.
        assertTrue(repository.removeCharacterMember(characterId, 2L))
        assertFalse(repository.hasCharacterReference(characterId, 2L))
        assertEquals(0, dao.observeCharacterReferences(characterId).first().size)
    }

    @Test
    fun deletingCharacterCascadesReferenceRowsButKeepsMediaRows() = runBlocking {
        val repository = GenerationIntelligenceRepository(dao)
        val characterId = requireNotNull(repository.createCharacter("Mira", null, now = 1L))
        assertTrue(repository.addCharacterMember(characterId, 1L))
        assertTrue(repository.addCharacterReference(characterId, 1L, CharacterReferenceRole.PRIMARY))

        assertTrue(repository.deleteCharacter(characterId))

        assertEquals(0, dao.observeAllCharacterReferences().first().size)
        val mediaCount = database.openHelper.writableDatabase.query("SELECT COUNT(*) FROM media_items")
            .use { cursor -> cursor.moveToFirst(); cursor.getInt(0) }
        assertEquals(2, mediaCount)
    }

    @Test
    fun userConfirmedLineageSurvivesReimportedUnverifiedMetadata() = runBlocking {
        val repository = GenerationIntelligenceRepository(dao)
        assertTrue(repository.createRelationship(1L, 2L, "DERIVED_FROM", now = 10L))
        assertEquals(1L, dao.getProvenance(2L)?.parentMediaItemId)
        val metadata = ai.sakana.aura.gallery.domain.generation.ParsedGenerationMetadata(
            providerId = "comfyui", modelId = "checkpoint", seed = "42", promptHash = "a".repeat(64),
        )
        assertTrue(repository.saveEmbeddedMetadata(2L, metadata, now = 11L))
        val saved = dao.getProvenance(2L)
        assertEquals(1L, saved?.parentMediaItemId)
        // The lineage edge is USER-confirmed; embedded generator fields remain unverified.
        assertEquals("UNVERIFIED", saved?.metadataTrust)
        assertEquals("USER_MARKED", saved?.originKind)
        assertEquals(null, saved?.prompt)
        val lineage = dao.observeAllRelationships().first().single()
        assertEquals("USER", lineage.evidenceSource)
        assertEquals("CONFIRMED", lineage.reviewState)
        assertTrue(repository.confirmEmbeddedMetadata(2L))
        assertEquals("USER_CONFIRMED", dao.getProvenance(2L)?.metadataTrust)
        assertTrue(repository.saveEmbeddedMetadata(2L, metadata, now = 12L))
        assertEquals("USER_CONFIRMED", dao.getProvenance(2L)?.metadataTrust)
        val changedMetadata = metadata.copy(seed = "43")
        assertTrue(repository.saveEmbeddedMetadata(2L, changedMetadata, now = 13L))
        assertEquals("UNVERIFIED", dao.getProvenance(2L)?.metadataTrust)
    }

    @Test
    fun embeddedMetadataCannotOverwriteAuraRecordedProvenance() = runBlocking {
        dao.upsertProvenance(
            GenerationProvenanceEntity(
                mediaItemId = 2L,
                originKind = "AURA_JOB",
                providerId = "aura",
                modelId = "internal-generator",
                jobId = "job-123",
                metadataTrust = "AURA_RECORDED",
                extractedAtEpochMillis = 10L,
            ),
        )
        val repository = GenerationIntelligenceRepository(dao)
        val imported = ai.sakana.aura.gallery.domain.generation.ParsedGenerationMetadata(
            providerId = "comfyui", modelId = "other-model", seed = "77", promptHash = "b".repeat(64),
        )

        assertFalse(repository.saveEmbeddedMetadata(2L, imported, now = 11L))
        val saved = dao.getProvenance(2L)
        assertEquals("AURA_JOB", saved?.originKind)
        assertEquals("aura", saved?.providerId)
        assertEquals("internal-generator", saved?.modelId)
        assertEquals("job-123", saved?.jobId)
        assertEquals("AURA_RECORDED", saved?.metadataTrust)
        assertTrue(repository.createRelationship(1L, 2L, "DERIVED_FROM", now = 12L))
        val afterManualLink = dao.getProvenance(2L)
        assertEquals("AURA_JOB", afterManualLink?.originKind)
        assertEquals("AURA_RECORDED", afterManualLink?.metadataTrust)
        assertEquals("job-123", afterManualLink?.jobId)
    }

    @Test
    fun videoKeyframesAreBoundedReplacedAndScopedToTheirFeatureModel() = runBlocking {
        val repository = GenerationIntelligenceRepository(dao)
        val fingerprint = "a".repeat(64)
        val original = listOf(100L, 300L).mapIndexed { index, timestamp ->
            GenerationVisualFeatureEntity(
                mediaItemId = 1L,
                featureModelId = VIDEO_KEYFRAME_FEATURE_MODEL_ID,
                subjectIndex = 0,
                frameTimeMillis = timestamp,
                sourceFingerprint = fingerprint,
                vectorBytes = SceneVectorCodec.encode(floatArrayOf(1f, index.toFloat() + 1f)),
                dimensions = 2,
                analyzedAtEpochMillis = 10L,
            )
        }
        assertTrue(repository.saveVideoKeyframes(1L, fingerprint, original))
        assertEquals(2, repository.getVideoKeyframes(1L).size)

        val unrelated = GenerationVisualFeatureEntity(
            mediaItemId = 1L,
            featureModelId = "another-model-v1",
            subjectIndex = 0,
            frameTimeMillis = 0L,
            sourceFingerprint = fingerprint,
            vectorBytes = SceneVectorCodec.encode(floatArrayOf(0f, 1f)),
            dimensions = 2,
            analyzedAtEpochMillis = 11L,
        )
        dao.upsertVisualFeature(unrelated)

        val replacement = listOf(
            GenerationVisualFeatureEntity(
                mediaItemId = 1L,
                featureModelId = VIDEO_KEYFRAME_FEATURE_MODEL_ID,
                subjectIndex = 0,
                frameTimeMillis = 500L,
                sourceFingerprint = fingerprint,
                vectorBytes = SceneVectorCodec.encode(floatArrayOf(0.5f, 0.5f)),
                dimensions = 2,
                analyzedAtEpochMillis = 12L,
            ),
        )
        assertTrue(repository.saveVideoKeyframes(1L, fingerprint, replacement))
        assertEquals(listOf(500L), repository.getVideoKeyframes(1L).map { it.frameTimeMillis })
        val unrelatedAfterReplacement = dao.getVisualFeatures(1L, "another-model-v1").single()
        assertEquals(unrelated.featureModelId, unrelatedAfterReplacement.featureModelId)
        assertEquals(unrelated.frameTimeMillis, unrelatedAfterReplacement.frameTimeMillis)
        assertArrayEquals(unrelated.vectorBytes, unrelatedAfterReplacement.vectorBytes)
        assertEquals(1, repository.observeVideoKeyframeCount().first())

        val tooMany = (0 until MAX_VIDEO_KEYFRAMES + 1).map { index ->
            replacement.single().copy(frameTimeMillis = 600L + index)
        }
        assertFalse(repository.saveVideoKeyframes(1L, fingerprint, tooMany))
        assertFalse(repository.saveVideoKeyframes(1L, "not-a-fingerprint", replacement))
        assertEquals(listOf(500L), repository.getVideoKeyframes(1L).map { it.frameTimeMillis })
    }

    @Test
    fun provenanceParentIsClearedWhenSourceMediaIsDeleted() = runBlocking {
        dao.upsertProvenance(
            GenerationProvenanceEntity(
                mediaItemId = 2L,
                parentMediaItemId = 1L,
                extractedAtEpochMillis = 1L,
            ),
        )
        database.openHelper.writableDatabase.execSQL("DELETE FROM media_items WHERE id = 1")

        assertNotNull(dao.observeProvenance(2L).first())
        assertEquals(null, dao.observeProvenance(2L).first()?.parentMediaItemId)
    }

    private fun media(id: Long) = MediaItemEntity(
        volumeName = "external",
        mediaStoreId = id,
        contentUri = "content://test/media/$id",
        displayName = "generated-$id.png",
        mimeType = "image/png",
        sizeBytes = 10L,
        dateTakenEpochMillis = id,
        width = 100,
        height = 100,
        sourceType = "PICKER",
    )
}
