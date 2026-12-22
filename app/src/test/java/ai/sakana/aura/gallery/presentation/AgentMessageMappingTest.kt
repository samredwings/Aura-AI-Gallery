package ai.sakana.aura.gallery.presentation

import ai.sakana.aura.gallery.data.local.AgentMessageEntity
import ai.sakana.aura.gallery.domain.agent.AgentAttachmentPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class AgentMessageMappingTest {
    @Test
    fun restoresRoomIdentityDirectionTextAndTimestamp() {
        val saved = AgentMessageEntity(
            id = 42L,
            fromUser = true,
            text = "Find the pier photos",
            createdAtEpochMillis = 1_801_234_567_890L,
        )

        val restored = saved.toAgentChatEntry()

        assertEquals(42L, restored.id)
        assertEquals(true, restored.fromUser)
        assertEquals("Find the pier photos", restored.text)
        assertEquals(1_801_234_567_890L, restored.createdAtEpochMillis)
    }

    @Test
    fun restoresBoundedMessageAttachmentUris() {
        val uris = listOf("content://media/external/images/media/1", "content://media/external/video/media/2")
        val saved = AgentMessageEntity(
            id = 43L,
            fromUser = true,
            text = "Compare these references",
            createdAtEpochMillis = 1_801_234_567_891L,
            attachmentUrisJson = AgentAttachmentPolicy.encodeUris(uris),
        )

        val restored = saved.toAgentChatEntry()

        assertEquals(uris, restored.attachmentUris)
    }

    @Test
    fun restoredEntriesKeepDistinctIdsForIdenticalMessages() {
        val first = AgentMessageEntity(id = 7L, fromUser = false, text = "Done", createdAtEpochMillis = 100L)
        val second = AgentMessageEntity(id = 8L, fromUser = false, text = "Done", createdAtEpochMillis = 200L)

        val restored = listOf(first, second).map(AgentMessageEntity::toAgentChatEntry)

        assertEquals(listOf(7L, 8L), restored.map { it.id })
    }
    @Test
    fun newlyCreatedUnsavedMessagesReceiveUniqueTemporaryKeys() {
        val first = AgentChatEntry(fromUser = false, text = "Same response")
        val second = AgentChatEntry(fromUser = false, text = "Same response")

        assertNotEquals(first.id, second.id)
        assertEquals(true, first.id < 0L)
        assertEquals(true, second.id < 0L)
    }

}
