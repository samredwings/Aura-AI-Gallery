package ai.sakana.aura.gallery.data.local

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class OperationJobDaoTest {
    private lateinit var database: AuraGalleryDatabase
    private lateinit var dao: OperationJobDao

    @Before
    fun setUp() {
        database = Room.inMemoryDatabaseBuilder(
            InstrumentationRegistry.getInstrumentation().targetContext,
            AuraGalleryDatabase::class.java,
        ).allowMainThreadQueries().build()
        dao = database.operationJobDao()
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun partialJobsAreTerminalAndRemainEligibleForPendingOutputCleanup() {
        val partialWithoutPendingOutput = job(
            id = "partial-no-output",
            status = "PARTIAL",
            createdAt = 10L,
        )
        val partialWithPendingOutput = job(
            id = "partial-pending-output",
            status = "PARTIAL",
            createdAt = 20L,
            pendingOutputUri = "content://media/external/video/media/20",
        )
        val running = job(
            id = "running",
            status = "RUNNING",
            createdAt = 30L,
        )
        dao.insert(partialWithoutPendingOutput)
        dao.insert(partialWithPendingOutput)
        dao.insert(running)

        assertEquals(listOf(running), dao.unfinished())
        assertEquals(listOf(partialWithPendingOutput), dao.finishedWithPendingOutput())
    }

    @Test
    fun pruneRemovesOldPartialHistoryButNeverRemovesPartialJobsWithPendingOutput() {
        val oldPartial = job(
            id = "old-partial",
            status = "PARTIAL",
            createdAt = 10L,
        )
        val pendingPartial = job(
            id = "pending-partial",
            status = "PARTIAL",
            createdAt = 20L,
            pendingOutputUri = "content://media/external/images/media/20",
        )
        val newestRunning = job(
            id = "newest-running",
            status = "RUNNING",
            createdAt = 30L,
        )
        dao.insert(oldPartial)
        dao.insert(pendingPartial)
        dao.insert(newestRunning)

        dao.prune(keep = 1)

        assertNull(dao.get(oldPartial.id))
        assertNotNull(dao.get(pendingPartial.id))
        assertNotNull(dao.get(newestRunning.id))
    }

    private fun job(
        id: String,
        status: String,
        createdAt: Long,
        pendingOutputUri: String? = null,
    ) = OperationJobEntity(
        id = id,
        operation = "AGENT_ACTION",
        status = status,
        createdAtEpochMillis = createdAt,
        updatedAtEpochMillis = createdAt,
        startedAtEpochMillis = null,
        finishedAtEpochMillis = if (status == "PARTIAL") createdAt + 1 else null,
        progress = if (status == "PARTIAL") 100 else 0,
        sourceContentUri = null,
        pendingOutputUri = pendingOutputUri,
        publishedOutputUri = null,
        message = null,
        error = null,
    )
}
