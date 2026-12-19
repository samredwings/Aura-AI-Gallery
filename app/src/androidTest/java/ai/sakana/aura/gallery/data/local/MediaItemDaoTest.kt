package ai.sakana.aura.gallery.data.local

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import ai.sakana.aura.gallery.data.repository.MediaStoreRefreshMerger
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MediaItemDaoTest {
    private lateinit var database: AuraGalleryDatabase
    private lateinit var dao: MediaItemDao

    @Before
    fun setUp() {
        database = Room.inMemoryDatabaseBuilder(
            InstrumentationRegistry.getInstrumentation().targetContext,
            AuraGalleryDatabase::class.java,
        ).allowMainThreadQueries().build()
        dao = database.mediaItemDao()
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun availableMediaCountExcludesUnavailableAndTrashedRows() = runBlocking {
        val available = mediaItem()
        val unavailable = mediaItem().copy(
            contentUri = "content://media/external/images/media/13",
            isAvailable = false,
        )
        val trashed = mediaItem().copy(
            contentUri = "content://media/external/images/media/14",
            isTrashed = true,
        )
        dao.upsertAll(listOf(available, unavailable, trashed))

        assertEquals(1, dao.countAvailableNotTrashed())

        dao.moveToAuraTrash(available.contentUri, trashedAt = 9_000L)

        assertEquals(0, dao.countAvailableNotTrashed())
    }

    @Test
    fun favoriteToggleIsPersistedAndEmittedByAvailableMediaFlow() = runBlocking {
        val media = mediaItem()
        dao.upsertAll(listOf(media))

        dao.toggleFavorite(media.contentUri)

        assertTrue(dao.getAvailableNotTrashed().single().isFavorite)
        assertTrue(dao.observeAvailable().first().single().isFavorite)

        dao.toggleFavorite(media.contentUri)

        assertFalse(dao.getAvailableNotTrashed().single().isFavorite)
        assertFalse(dao.observeAvailable().first().single().isFavorite)
    }

    @Test
    fun mediaStoreMetadataRefreshPreservesDependentEditHistory() = runBlocking {
        val media = mediaItem()
        dao.upsertAll(listOf(media))
        val mediaId = dao.getAvailableNotTrashed().single().id
        database.generationIntelligenceDao().upsertProvenance(
            GenerationProvenanceEntity(
                mediaItemId = mediaId,
                extractedAtEpochMillis = 8_000L,
            ),
        )
        database.editHistoryDao().insertActive(
            EditHistoryEntity(
                contentUri = media.contentUri,
                name = "Warm",
                brightness = 0.1f,
                contrast = 0.2f,
                saturation = 0.3f,
                warmth = 0.4f,
                appliedAt = 7_000L,
            ),
        )

        val existingState = dao.getMediaStoreRowsSnapshot().associateBy { it.contentUri}
        val refreshed = MediaStoreRefreshMerger.merge(
            freshItems = listOf(media.copy(displayName = "renamed.jpg", dateModifiedEpochMillis = 9_000L)),
            existingByUri = existingState,
        )
        dao.upsertAll(refreshed)

        assertTrue(database.editHistoryDao().getAllForUri(media.contentUri).single().isActive)
        assertTrue(database.generationIntelligenceDao().getProvenance(mediaId) != null)
        assertTrue(dao.getAvailableNotTrashed().single().displayName == "renamed.jpg")
    }

    @Test
    fun editHistoryIsBoundedPerPhotoAndRetainsTheNewestActiveEntry() = runBlocking {
        val media = mediaItem()
        dao.upsertAll(listOf(media))
        val contentUri = media.contentUri
        val editDao = database.editHistoryDao()
        repeat(EditHistoryDao.MAX_ENTRIES_PER_PHOTO + 5) { index ->
            editDao.insertActive(
                EditHistoryEntity(
                    contentUri = contentUri,
                    name = "Edit ${index + 1}",
                    appliedAt = index.toLong(),
                ),
            )
        }
        val history = editDao.getAllForUri(contentUri)
        assertEquals(EditHistoryDao.MAX_ENTRIES_PER_PHOTO, history.size)
        assertEquals("Edit ${EditHistoryDao.MAX_ENTRIES_PER_PHOTO + 5}", history.first().name)
        assertTrue(history.first().isActive)
        assertEquals(1, history.count { it.isActive })
    }

    @Test
    fun trashRemovesMediaFromLibraryAndRestoreMakesItAvailableAgain() = runBlocking {
        val media = mediaItem()
        dao.upsertAll(listOf(media))

        dao.moveToAuraTrash(media.contentUri, trashedAt = 5_000L)

        assertTrue(dao.observeAvailable().first().isEmpty())
        assertTrue(dao.observeTrashed().first().single().isTrashed)

        dao.restoreFromTrash(media.contentUri)

        assertTrue(dao.observeTrashed().first().isEmpty())
        assertTrue(dao.observeAvailable().first().single().isAvailable)
    }

    private fun mediaItem() = MediaItemEntity(
        volumeName = "external",
        mediaStoreId = 12L,
        contentUri = "content://media/external/images/media/12",
        displayName = "favourite.jpg",
        mimeType = "image/jpeg",
        sizeBytes = 4_096L,
        dateTakenEpochMillis = 1_700_000_000_000L,
        width = 1_600,
        height = 1_200,
        sourceType = "MEDIA_STORE",
    )
}