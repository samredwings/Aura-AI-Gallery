package ai.sakana.aura.gallery.data.local

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AgentMessageDaoTest {
    private lateinit var database: AuraGalleryDatabase
    private lateinit var dao: AgentMessageDao

    @Before
    fun setUp() {
        database = Room.inMemoryDatabaseBuilder(
            InstrumentationRegistry.getInstrumentation().targetContext,
            AuraGalleryDatabase::class.java,
        ).allowMainThreadQueries().build()
        dao = database.agentMessageDao()
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun keepsNewestHundredMessagesInChronologicalOrder() = runBlocking {
        repeat(105) { index ->
            dao.appendMessage(
                AgentMessageEntity(
                    fromUser = index % 2 == 0,
                    text = "message-$index",
                    createdAtEpochMillis = index.toLong(),
                ),
                maxMessages = 100,
            )
        }

        val messages = dao.getLatestMessages(100).asReversed()
        assertEquals(100, messages.size)
        assertEquals("message-5", messages.first().text)
        assertEquals("message-104", messages.last().text)
    }

    @Test
    fun retainsUpToFiveHundredButCanRestoreOnlyTheNewestHundred() = runBlocking {
        repeat(520) { index ->
            dao.appendMessage(
                AgentMessageEntity(
                    fromUser = index % 2 == 0,
                    text = "message-$index",
                    createdAtEpochMillis = index.toLong(),
                ),
                maxMessages = 500,
            )
        }

        val restored = dao.getLatestMessages(100).asReversed()
        assertEquals(100, restored.size)
        assertEquals("message-420", restored.first().text)
        assertEquals("message-519", restored.last().text)
        assertEquals(500, dao.getLatestMessages(500).size)
    }

    @Test
    fun clearHistoryRemovesSavedMessages() = runBlocking {
        dao.appendMessage(
            AgentMessageEntity(fromUser = true, text = "private prompt", createdAtEpochMillis = 1L),
            maxMessages = 100,
        )
        dao.clearHistory()

        assertEquals(0, dao.getLatestMessages(100).size)
    }
}
