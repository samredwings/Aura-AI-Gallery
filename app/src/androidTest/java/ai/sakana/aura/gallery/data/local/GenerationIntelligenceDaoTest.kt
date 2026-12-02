package ai.sakana.aura.gallery.data.local

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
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
