package ai.sakana.aura.gallery.data.local

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MediaVersionDaoTest {
    private lateinit var database: AuraGalleryDatabase
    private lateinit var dao: MediaVersionDao

    @Before
    fun setUp() {
        database = Room.inMemoryDatabaseBuilder(
            InstrumentationRegistry.getInstrumentation().targetContext,
            AuraGalleryDatabase::class.java,
        ).allowMainThreadQueries().build()
        dao = database.mediaVersionDao()
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun toneDerivativeMetadataIsStoredAndObservableByOriginalUri() = runBlocking {
        val version = MediaVersionEntity(
            sourceContentUri = "content://media/original/42",
            versionContentUri = "content://media/edited/99",
            operation = "TONE_EDIT",
            prompt = "{\"editor\":\"Aura\"}",
            modelId = "aura-tone-color-matrix-v1",
            createdAtEpochMillis = 1_700_000_000_000L,
        )

        val insertedId = dao.insertVersion(version)
        val observed = dao.observeVersions(version.sourceContentUri).first()
        val found = dao.findVersion(version.versionContentUri)

        assertEquals(1L, insertedId)
        assertEquals(1, observed.size)
        assertEquals(version.sourceContentUri, observed.single().sourceContentUri)
        assertEquals(version.versionContentUri, observed.single().versionContentUri)
        assertEquals(version.operation, observed.single().operation)
        assertEquals(version.modelId, observed.single().modelId)
        assertEquals(version.createdAtEpochMillis, observed.single().createdAtEpochMillis)
        assertNotNull(found)
        assertEquals(version.sourceContentUri, found?.sourceContentUri)
    }

    @Test
    fun generatedImageCanObserveItsOwnPromptAndModelMetadata() = runBlocking {
        val generatedUri = "content://media/images/aura-generated/77"
        val version = MediaVersionEntity(
            sourceContentUri = "aura://image-studio/job-abc",
            versionContentUri = generatedUri,
            operation = "TEXT_TO_IMAGE",
            prompt = "A mountain lake at dawn",
            modelId = "hf-inference:owner/model",
            createdAtEpochMillis = 30L,
        )
        dao.insertVersion(version)

        val history = dao.observeVersions(generatedUri).first()

        assertEquals(1, history.size)
        assertEquals("TEXT_TO_IMAGE", history.single().operation)
        assertEquals(version.prompt, history.single().prompt)
        assertEquals(version.modelId, history.single().modelId)
    }

    @Test
    fun versionHistoryIsOrderedNewestFirst() = runBlocking {
        val source = "content://media/original/ordered"
        dao.insertVersion(
            MediaVersionEntity(
                sourceContentUri = source,
                versionContentUri = "content://media/edited/older",
                operation = "TONE_EDIT",
                prompt = "first",
                modelId = "aura-tone-color-matrix-v1",
                createdAtEpochMillis = 10L,
            ),
        )
        dao.insertVersion(
            MediaVersionEntity(
                sourceContentUri = source,
                versionContentUri = "content://media/edited/newer",
                operation = "RESTORE_VERSION",
                prompt = "1",
                modelId = "aura-version-restore-v1",
                createdAtEpochMillis = 20L,
            ),
        )

        val history = dao.observeVersions(source).first()

        assertEquals(
            listOf("content://media/edited/newer", "content://media/edited/older"),
            history.map(MediaVersionEntity::versionContentUri),
        )
    }

    @Test
    fun duplicateDerivativeUriCannotBeRegisteredAgainstAnotherOriginal() = runBlocking {
        dao.insertVersion(
            MediaVersionEntity(
                sourceContentUri = "content://media/original/1",
                versionContentUri = "content://media/edited/shared",
                operation = "TONE_EDIT",
                prompt = "first",
                modelId = "aura-tone-color-matrix-v1",
                createdAtEpochMillis = 1L,
            ),
        )

        assertThrows(Exception::class.java) {
            runBlocking {
                dao.insertVersion(
                    MediaVersionEntity(
                        sourceContentUri = "content://media/original/2",
                        versionContentUri = "content://media/edited/shared",
                        operation = "AI_ERASE",
                        prompt = "second",
                        modelId = "lama-v1",
                        createdAtEpochMillis = 2L,
                    ),
                )
            }
        }
        Unit
    }
}
