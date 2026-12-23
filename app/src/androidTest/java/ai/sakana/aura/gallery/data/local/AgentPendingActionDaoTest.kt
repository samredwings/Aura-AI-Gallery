package ai.sakana.aura.gallery.data.local

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import ai.sakana.aura.gallery.data.operation.OperationJob
import ai.sakana.aura.gallery.data.operation.OperationJobRecovery
import ai.sakana.aura.gallery.data.operation.OperationJobStatus

@RunWith(AndroidJUnit4::class)
class AgentPendingActionDaoTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private var database: AuraGalleryDatabase? = null

    @After
    fun tearDown() {
        database?.close()
        context.deleteDatabase(TEST_DATABASE)
    }

    @Test
    fun pendingActionsSurviveDatabaseReopenAndAreConsumedOnlyOnce() = runBlocking {
        val expected = listOf(
            AgentPendingActionEntity(
                id = "action-1",
                sequence = 0,
                tool = "search_media",
                argumentsJson = "{\"query\":\"pier\"}",
                originalUserPrompt = "Find my pier photos",
                createdAtEpochMillis = 1_801_234_567_890L,
            ),
            AgentPendingActionEntity(
                id = "action-2",
                sequence = 1,
                tool = "open_latest_media",
                argumentsJson = "{\"media_type\":\"photo\"}",
                originalUserPrompt = "Find my pier photos",
                createdAtEpochMillis = 1_801_234_567_890L,
            ),
        )

        database = openDatabase()
        database!!.agentPendingActionDao().replacePendingActions(expected)
        database!!.close()

        database = openDatabase()
        val restored = database!!.agentPendingActionDao().getPendingActions()
        assertEquals(expected, restored)
        assertEquals(expected, database!!.agentPendingActionDao().takePendingActions(expected.map { it.id }))
        assertTrue(database!!.agentPendingActionDao().getPendingActions().isEmpty())
        assertNull(database!!.agentPendingActionDao().takePendingActions(expected.map { it.id }))
    }

    @Test
    fun concurrentApprovalCallbacksCanConsumeTheBatchOnlyOnce() = runBlocking {
        database = Room.inMemoryDatabaseBuilder(context, AuraGalleryDatabase::class.java).build()
        val dao = database!!.agentPendingActionDao()
        val pending = AgentPendingActionEntity(
            id = "single-action", sequence = 0, tool = "open_settings", argumentsJson = "{}",
            originalUserPrompt = "Open settings", createdAtEpochMillis = 1L,
        )
        dao.replacePendingActions(listOf(pending))

        val results = coroutineScope {
            val first = async(Dispatchers.IO) { dao.takePendingActions(listOf(pending.id)) }
            val second = async(Dispatchers.IO) { dao.takePendingActions(listOf(pending.id)) }
            listOf(first.await(), second.await())
        }

        assertEquals(1, results.count { it != null })
        assertEquals(listOf(pending), results.filterNotNull().flatten())
        assertTrue(dao.getPendingActions().isEmpty())
    }

    @Test
    fun claimedActionsAreNotReplayedAfterProcessRecovery() = runBlocking {
        database = Room.inMemoryDatabaseBuilder(context, AuraGalleryDatabase::class.java).build()
        val dao = database!!.agentPendingActionDao()
        val pending = AgentPendingActionEntity(
            id = "claimed-action", sequence = 0, tool = "open_settings", argumentsJson = "{}",
            originalUserPrompt = "Open settings", createdAtEpochMillis = 1L,
        )
        dao.replacePendingActions(listOf(pending))

        assertEquals(listOf(pending), dao.takePendingActions(listOf(pending.id)))

        val running = OperationJob(
            id = "agent-operation",
            operation = "AGENT_ACTION",
            status = OperationJobStatus.RUNNING,
            createdAtEpochMillis = 1L,
            updatedAtEpochMillis = 2L,
            message = "Executing user-approved actions",
        )
        val recovered = OperationJobRecovery.markInterrupted(listOf(running), nowEpochMillis = 99L).single()

        assertEquals(OperationJobStatus.INTERRUPTED, recovered.status)
        assertTrue(dao.getPendingActions().isEmpty())
        assertNull(dao.takePendingActions(listOf(pending.id)))
    }

    @Test
    fun replacingPendingActionsDiscardsTheOlderUnapprovedBatch() = runBlocking {
        database = Room.inMemoryDatabaseBuilder(context, AuraGalleryDatabase::class.java).build()
        val dao = database!!.agentPendingActionDao()
        val previous = AgentPendingActionEntity(
            id = "old-action", sequence = 0, tool = "open_settings", argumentsJson = "{}",
            originalUserPrompt = "Open settings", createdAtEpochMillis = 1L,
        )
        val current = AgentPendingActionEntity(
            id = "new-action", sequence = 0, tool = "navigate", argumentsJson = "{\"screen\":\"albums\"}",
            originalUserPrompt = "Show albums", createdAtEpochMillis = 2L,
        )

        dao.replacePendingActions(listOf(previous))
        dao.replacePendingActions(listOf(current))

        assertEquals(listOf(current), dao.getPendingActions())
    }

    private fun openDatabase(): AuraGalleryDatabase =
        Room.databaseBuilder(context, AuraGalleryDatabase::class.java, TEST_DATABASE).build()

    private companion object {
        const val TEST_DATABASE = "aura-agent-pending-action-test.db"
    }
}
