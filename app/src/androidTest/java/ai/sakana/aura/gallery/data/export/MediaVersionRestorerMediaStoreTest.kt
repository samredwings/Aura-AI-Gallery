package ai.sakana.aura.gallery.data.export

import android.content.ContentValues
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import ai.sakana.aura.gallery.data.local.AuraGalleryDatabase
import ai.sakana.aura.gallery.data.local.MediaVersionEntity
import ai.sakana.aura.gallery.domain.model.MediaItem
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream

@RunWith(AndroidJUnit4::class)
class MediaVersionRestorerMediaStoreTest {
    @Test
    fun restoresSelectedVersionAsNewPublishedCopyAndKeepsBothInputsUnchanged() = runBlocking {
        assumeTrue("This integration test requires MediaStore IS_PENDING support.", Build.VERSION.SDK_INT >= 29)

        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val resolver = context.contentResolver
        val database = Room.inMemoryDatabaseBuilder(context, AuraGalleryDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val folder = "Pictures/Aura Version Restore Integration"
        val originalName = "Aura_Restore_Original_${System.nanoTime()}.png"
        val priorName = "Aura_Restore_Prior_${System.nanoTime()}.png"
        val originalBytes = pngBytes(Color.RED)
        val priorBytes = pngBytes(Color.BLUE)
        var originalUri: Uri? = null
        var priorUri: Uri? = null
        var restoredUri: Uri? = null

        fun insertImage(name: String, bytes: ByteArray): Uri {
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, name)
                put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                put(MediaStore.Images.Media.RELATIVE_PATH, folder)
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
            val uri = requireNotNull(resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values))
            resolver.openOutputStream(uri, "w")!!.use { it.write(bytes) }
            check(resolver.update(uri, ContentValues().apply {
                put(MediaStore.Images.Media.IS_PENDING, 0)
            }, null, null) > 0)
            return uri
        }

        try {
            originalUri = insertImage(originalName, originalBytes)
            priorUri = insertImage(priorName, priorBytes)
            val sourceItem = MediaItem(
                id = -1L,
                contentUri = originalUri.toString(),
                displayName = originalName,
                mimeType = "image/png",
                sizeBytes = originalBytes.size.toLong(),
                dateTakenEpochMillis = System.currentTimeMillis(),
                width = 8,
                height = 8,
                isFavorite = false,
                relativePath = folder,
            )
            val priorVersion = MediaVersionEntity(
                sourceContentUri = originalUri.toString(),
                versionContentUri = priorUri.toString(),
                operation = "AI_ERASE",
                prompt = "remove a mark",
                modelId = "lama-v1",
                createdAtEpochMillis = 1_700_000_000_000L,
            )

            val copiedProgress = mutableListOf<Int>()
            val result = MediaVersionRestorer.restoreToNewCopy(
                context = context,
                sourceItem = sourceItem,
                version = priorVersion,
                onProgress = copiedProgress::add,
            )
            restoredUri = result

            assertNotEquals(originalUri, result)
            assertNotEquals(priorUri, result)
            assertEquals(copiedProgress.sorted(), copiedProgress)
            assertEquals(100, copiedProgress.last())

            resolver.query(
                result,
                arrayOf(
                    MediaStore.Images.Media.IS_PENDING,
                    MediaStore.Images.Media.MIME_TYPE,
                    MediaStore.Images.Media.RELATIVE_PATH,
                ),
                null,
                null,
                null,
            )!!.use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals(0, cursor.getInt(cursor.getColumnIndexOrThrow(MediaStore.Images.Media.IS_PENDING)))
                assertEquals("image/png", cursor.getString(cursor.getColumnIndexOrThrow(MediaStore.Images.Media.MIME_TYPE)))
                assertEquals(
                    "${MediaVersionRestorer.DESTINATION}/",
                    cursor.getString(cursor.getColumnIndexOrThrow(MediaStore.Images.Media.RELATIVE_PATH)),
                )
            }

            val restoredBytes = resolver.openInputStream(result)!!.use { it.readBytes() }
            assertTrue("Restored file must be byte-identical to the selected prior version.", priorBytes.contentEquals(restoredBytes))
            assertTrue("Original source bytes must remain unchanged.", originalBytes.contentEquals(
                resolver.openInputStream(originalUri)!!.use { it.readBytes() },
            ))
            assertTrue("Selected derivative bytes must remain unchanged.", priorBytes.contentEquals(
                resolver.openInputStream(priorUri)!!.use { it.readBytes() },
            ))

            val priorVersionId = database.mediaVersionDao().insertVersion(priorVersion)
            val persistedPriorVersion = priorVersion.copy(id = priorVersionId)
            val restoreMetadata = MediaVersionRestoreMetadata.create(
                sourceContentUri = originalUri.toString(),
                restoredContentUri = result.toString(),
                restoredFrom = persistedPriorVersion,
                createdAtEpochMillis = 1_700_000_100_000L,
            )
            database.mediaVersionDao().insertVersion(restoreMetadata)

            val history = database.mediaVersionDao().observeVersions(originalUri.toString()).first()
            assertEquals(2, history.size)
            assertTrue(history.any { it.versionContentUri == priorUri.toString() })
            assertTrue(history.any {
                it.versionContentUri == result.toString() && it.operation == "RESTORE_VERSION"
            })
        } finally {
            database.close()
            restoredUri?.let { resolver.delete(it, null, null) }
            priorUri?.let { resolver.delete(it, null, null) }
            originalUri?.let { resolver.delete(it, null, null) }
        }
    }

    private fun pngBytes(color: Int): ByteArray {
        val bitmap = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888).apply { eraseColor(color) }
        return try {
            ByteArrayOutputStream().use { output ->
                check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, output))
                output.toByteArray()
            }
        } finally {
            bitmap.recycle()
        }
    }
}
