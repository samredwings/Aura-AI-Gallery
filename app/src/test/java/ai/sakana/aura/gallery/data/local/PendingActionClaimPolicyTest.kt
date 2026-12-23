package ai.sakana.aura.gallery.data.local

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PendingActionClaimPolicyTest {
    @Test
    fun exact_reviewed_order_can_be_claimed() {
        assertTrue(PendingActionClaimPolicy.matches(listOf("a", "b"), listOf("a", "b")))
    }

    @Test
    fun reordered_proposal_cannot_be_claimed() {
        assertFalse(PendingActionClaimPolicy.matches(listOf("a", "b"), listOf("b", "a")))
    }

    @Test
    fun changed_or_replaced_proposal_cannot_be_claimed() {
        assertFalse(PendingActionClaimPolicy.matches(listOf("a"), listOf("a", "c")))
        assertFalse(PendingActionClaimPolicy.matches(listOf("a"), listOf("c")))
    }

    @Test
    fun empty_proposal_cannot_be_claimed() {
        assertFalse(PendingActionClaimPolicy.matches(emptyList(), emptyList()))
    }
}
