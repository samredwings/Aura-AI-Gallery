package ai.sakana.aura.gallery.domain.agent

import org.junit.Assert.assertEquals
import org.junit.Test

class AgentAttachmentPolicyTest {
    @Test fun normalizesContentUrisAndPreservesSelectionOrder() {
        assertEquals(
            listOf("content://media/images/1","content://media/images/2"),
            AgentAttachmentPolicy.normalize(listOf(" content://media/images/1 ","content://media/images/2","content://media/images/1","file:///tmp/a")),
        )
    }
    @Test fun capsAttachmentsAtNine() {
        assertEquals(9,AgentAttachmentPolicy.normalize((1..12).map{"content://media/images/$it"}).size)
    }
    @Test fun mergesWithoutDuplicates() {
        assertEquals(listOf("content://media/images/1","content://media/images/2"),
            AgentAttachmentPolicy.merge(listOf("content://media/images/1"),listOf("content://media/images/1","content://media/images/2")))
    }
}
