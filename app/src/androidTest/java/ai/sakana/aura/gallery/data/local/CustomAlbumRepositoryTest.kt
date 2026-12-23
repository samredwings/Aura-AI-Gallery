package ai.sakana.aura.gallery.data.local

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import ai.sakana.aura.gallery.data.repository.RoomCustomAlbumRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CustomAlbumRepositoryTest {
    private lateinit var database: AuraGalleryDatabase
    private lateinit var repository: RoomCustomAlbumRepository

    @Before
    fun setUp() {
        database = Room.inMemoryDatabaseBuilder(
            InstrumentationRegistry.getInstrumentation().targetContext,
            AuraGalleryDatabase::class.java,
        ).allowMainThreadQueries().build()
        repository = RoomCustomAlbumRepository(database)
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun createRenameAndReplaceMembershipsPersistsNormalizedAlbum() = runBlocking {
        val albumId = repository.createAlbum("  Weekend trip  ")
        repository.replaceAlbumMedia(
            albumId,
            listOf(
                " content://media/external/images/media/1 ",
                "content://media/external/images/media/1",
                "content://media/external/video/media/2",
            ),
        )
        repository.renameAlbum(albumId, "  Memories  ")

        val album = repository.observeAlbums().first().single()
        assertEquals("Memories", album.name)
        assertEquals(
            setOf("content://media/external/images/media/1", "content://media/external/video/media/2"),
            album.mediaUris.toSet(),
        )
    }

    @Test
    fun invalidMembershipDoesNotErasePreviouslySavedMembers() = runBlocking {
        val albumId = repository.createAlbum("Protected membership")
        val existingUri = "content://media/external/images/media/5"
        repository.replaceAlbumMedia(albumId, listOf(existingUri))

        assertThrows(IllegalArgumentException::class.java) {
            runBlocking { repository.replaceAlbumMedia(albumId, listOf("file:///private/photo.jpg")) }
        }

        assertEquals(listOf(existingUri), repository.observeAlbums().first().single().mediaUris)
    }

    @Test
    fun deletingAlbumRemovesMembershipRowsButNeverDeletesOriginalMedia() = runBlocking {
        val originalUri = "content://media/external/images/media/91"
        database.openHelper.writableDatabase.execSQL(
            "INSERT INTO media_items (volumeName, mediaStoreId, contentUri, sizeBytes, dateTakenEpochMillis, width, height, isFavorite, sourceType, isAvailable) VALUES ('external_primary', 91, ?, 1234, 1700000000000, 640, 480, 0, 'MEDIA_STORE', 1)",
            arrayOf(originalUri),
        )
        val albumId = repository.createAlbum("Delete me")
        repository.replaceAlbumMedia(albumId, listOf(originalUri))

        repository.deleteAlbum(albumId)

        assertTrue(repository.observeAlbums().first().isEmpty())
        database.openHelper.readableDatabase.query(
            "SELECT contentUri FROM media_items WHERE contentUri = ?",
            arrayOf(originalUri),
        ).use { cursor -> assertTrue("Original gallery item must remain", cursor.moveToFirst()) }
        database.openHelper.readableDatabase.query(
            "SELECT contentUri FROM custom_album_memberships WHERE albumId = ?",
            arrayOf(albumId),
        ).use { cursor -> assertFalse("Album membership must cascade on album deletion", cursor.moveToFirst()) }
    }
}
