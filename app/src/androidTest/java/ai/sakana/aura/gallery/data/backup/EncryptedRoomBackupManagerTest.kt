package ai.sakana.aura.gallery.data.backup

import android.net.Uri
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import ai.sakana.aura.gallery.data.local.AgentMemoryEntity
import ai.sakana.aura.gallery.data.local.AuraGalleryDatabase
import ai.sakana.aura.gallery.data.local.MediaItemEntity
import java.io.File
import java.io.IOException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
        val restoreFilesBefore = context.cacheDir.listFiles { file -> file.name.startsWith("aura-restore-") }
            ?.map(File::getName)?.toSet().orEmpty()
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

            database.mediaItemDao().toggleFavorite(original.contentUri)
            database.mediaItemDao().restoreFromTrash(original.contentUri)
            database.agentMemoryDao().clearMemories()
            assertEquals(0, database.agentMemoryDao().countMemories())

            manager.restoreFrom(Uri.fromFile(archive), password)

            val restored = database.mediaItemDao().getMediaStoreRowsSnapshot().single()
            assertTrue(restored.isFavorite)
            assertTrue(restored.isTrashed)
            assertEquals(20_000L, restored.trashedAtEpochMillis)
            assertEquals("test-sha256", restored.sha256Hash)
            assertEquals("Prefer metric units.", database.agentMemoryDao().getLatestMemories(10).single().content)
            val restoreFilesAfter = context.cacheDir.listFiles { file -> file.name.startsWith("aura-restore-") }
                ?.map(File::getName)?.toSet().orEmpty()
            assertEquals("Restore must not leave decrypted backup temp files.", restoreFilesBefore, restoreFilesAfter)
        } finally {
            database.close()
            archive.delete()
            password.fill('\u0000')
        }
    }
    @Test
    fun tamperedEncryptedBackupRollsBackWithoutChangingExistingRows() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val database = Room.inMemoryDatabaseBuilder(context, AuraGalleryDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val archive = File.createTempFile("aura-room-original-", ".aura", context.cacheDir)
        val tamperedArchive = File.createTempFile("aura-room-tampered-", ".aura", context.cacheDir)
        val password = "correct horse battery staple".toCharArray()
        try {
            val media = MediaItemEntity(
                volumeName = "external_primary",
                mediaStoreId = 88L,
                contentUri = "content://media/external/images/media/88",
                displayName = "keep-current-state.jpg",
                mimeType = "image/jpeg",
                sizeBytes = 123_456L,
                dateTakenEpochMillis = 30_000L,
                width = 800,
                height = 600,
                isFavorite = true,
                sourceType = "MEDIA_STORE",
            )
            database.mediaItemDao().upsertAll(listOf(media))
            val manager = EncryptedRoomBackupManager(context, database)
            manager.exportTo(Uri.fromFile(archive), password)
            database.mediaItemDao().toggleFavorite(media.contentUri)
            assertFalse("Test setup must change the current row before attempting restore.",
                database.mediaItemDao().getMediaStoreRowsSnapshot().single().isFavorite)

            val modified = archive.readBytes().also { bytes ->
                bytes[bytes.lastIndex] = (bytes.last().toInt() xor 0x40).toByte()
            }
            tamperedArchive.writeBytes(modified)

            val failure = runCatching<Unit> {
                manager.restoreFrom(Uri.fromFile(tamperedArchive), password)
            }.exceptionOrNull()
            assertTrue("Tampered archive must fail authentication: $failure", failure is IOException)
            assertFalse("A failed authentication must roll back every database change. Failure: $failure",
                database.mediaItemDao().getMediaStoreRowsSnapshot().single().isFavorite)
        } finally {
            database.close()
            archive.delete()
            tamperedArchive.delete()
            password.fill('\u0000')
        }
    }

}
