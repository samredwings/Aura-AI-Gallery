package ai.sakana.aura.gallery.data.local

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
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
    fun appendReturnsStableGeneratedIdAndKeepsOriginalTimestamp() = runBlocking {
        val createdAt = 1_801_234_567_890L
        val insertedId = dao.appendMessage(
            AgentMessageEntity(
                fromUser = true,
                text = "Find the pier photos",
                createdAtEpochMillis = createdAt,
            ),
            maxMessages = 100,
        )

        val restored = dao.getLatestMessages(1).single()
        assertTrue(insertedId > 0L)
        assertEquals(insertedId, restored.id)
        assertEquals(createdAt, restored.createdAtEpochMillis)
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
    fun persistsAttachmentUriJsonAlongsideTheChatMessage() = runBlocking {
        val uris = """["content://media/external/images/media/1","content://media/external/video/media/2"]"""
        dao.appendMessage(
            AgentMessageEntity(
                fromUser = true,
                text = "These are reference items",
                createdAtEpochMillis = 50L,
                attachmentUrisJson = uris,
            ),
            maxMessages = 100,
        )

        assertEquals(uris, dao.getLatestMessages(1).single().attachmentUrisJson)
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
