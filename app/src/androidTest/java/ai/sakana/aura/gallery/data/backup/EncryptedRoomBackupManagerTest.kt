package ai.sakana.aura.gallery.data.backup

import android.net.Uri
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import ai.sakana.aura.gallery.data.local.AgentMemoryEntity
import ai.sakana.aura.gallery.data.local.AuraGalleryDatabase
import ai.sakana.aura.gallery.data.local.MediaItemEntity
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class EncryptedRoomBackupManagerTest {
    @Test
    fun encryptedBackupRestoresMediaTrashFavoritesAndAgentMemory() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val database = Room.inMemoryDatabaseBuilder(context, AuraGalleryDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val archive = File.createTempFile("aura-room-test-", ".aura", context.cacheDir)
        val password = "correct horse battery staple".toCharArray()
        try {
            val original = MediaItemEntity(
                volumeName = "external_primary",
                mediaStoreId = 77L,
                contentUri = "content://media/external/images/media/77",
                displayName = "duplicate.jpg",
                mimeType = "image/jpeg",
                sizeBytes = 987_654L,
                dateTakenEpochMillis = 10_000L,
                width = 1920,
                height = 1080,
                isFavorite = true,
                sourceType = "MEDIA_STORE",
                isTrashed = true,
                trashedAtEpochMillis = 20_000L,
                sha256Hash = "test-sha256",
            )
            database.mediaItemDao().upsertAll(listOf(original))
            database.agentMemoryDao().insertMemory(
                AgentMemoryEntity("memory-1", "Prefer metric units.", 1_000L, 2_000L),
            )

            val manager = EncryptedRoomBackupManager(context, database)
            manager.exportTo(Uri.fromFile(archive), password)

            database.mediaItemDao().upsertAll(listOf(original.copy(isFavorite = false, isTrashed = false)))
            database.agentMemoryDao().clearMemories()
            assertEquals(0, database.agentMemoryDao().countMemories())

            manager.restoreFrom(Uri.fromFile(archive), password)

            val restored = database.mediaItemDao().getMediaStoreRowsSnapshot().single()
            assertTrue(restored.isFavorite)
            assertTrue(restored.isTrashed)
            assertEquals(20_000L, restored.trashedAtEpochMillis)
            assertEquals("test-sha256", restored.sha256Hash)
            assertEquals("Prefer metric units.", database.agentMemoryDao().getLatestMemories(10).single().content)
        } finally {
            database.close()
            archive.delete()
            password.fill('\u0000')
        }
    }
}
