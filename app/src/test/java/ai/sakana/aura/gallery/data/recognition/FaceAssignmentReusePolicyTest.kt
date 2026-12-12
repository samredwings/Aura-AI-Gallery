package ai.sakana.aura.gallery.data.recognition

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FaceAssignmentReusePolicyTest {
    @Test fun assignmentsAreReusedForIdenticalSourceContentDuringModelReanalysis() {
        assertTrue(FaceAssignmentReusePolicy.shouldReuse("source-v1", "source-v1"))
    }

    @Test fun changedOrUnknownSourceNeverInheritsPreviousPersonAssignments() {
        assertFalse(FaceAssignmentReusePolicy.shouldReuse("source-v1", "source-v2"))
        assertFalse(FaceAssignmentReusePolicy.shouldReuse(null, "source-v2"))
    }
}
