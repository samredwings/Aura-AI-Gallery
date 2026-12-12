package ai.sakana.aura.gallery.diagnostics

import org.junit.Assert.assertEquals
import org.junit.Test

class ColdStartPolicyTest {
    @Test fun userLaunchMeasuresFromProcessStart() {
        assertEquals(1_000L, ColdStartPolicy.resolveStart(1_000L, 1_800L))
        assertEquals("process", ColdStartPolicy.basis(1_000L, 1_800L))
    }

    @Test fun backgroundStartedProcessMeasuresFromActivityCreation() {
        val activityCreatedAt = 601_000L
        assertEquals(activityCreatedAt, ColdStartPolicy.resolveStart(1_000L, activityCreatedAt))
        assertEquals("activity", ColdStartPolicy.basis(1_000L, activityCreatedAt))
    }

    @Test fun exactlyTenSecondsStillCountsAsAUserLaunch() {
        val processStartedAt = 5_000L
        assertEquals(processStartedAt, ColdStartPolicy.resolveStart(processStartedAt, processStartedAt + ColdStartPolicy.MAX_PROCESS_TO_ACTIVITY_MS))
    }

    @Test fun moreThanTenSecondsUsesActivityCreation() {
        val processStartedAt = 5_000L
        val activityCreatedAt = processStartedAt + ColdStartPolicy.MAX_PROCESS_TO_ACTIVITY_MS + 1L
        assertEquals(activityCreatedAt, ColdStartPolicy.resolveStart(processStartedAt, activityCreatedAt))
        assertEquals("activity", ColdStartPolicy.basis(processStartedAt, activityCreatedAt))
    }

    @Test fun missingOrInvalidProcessStartFallsBackToActivityCreation() {
        assertEquals(2_000L, ColdStartPolicy.resolveStart(0L, 2_000L))
        assertEquals("activity", ColdStartPolicy.basis(0L, 2_000L))
        assertEquals(500L, ColdStartPolicy.resolveStart(1_000L, 500L))
    }
}
