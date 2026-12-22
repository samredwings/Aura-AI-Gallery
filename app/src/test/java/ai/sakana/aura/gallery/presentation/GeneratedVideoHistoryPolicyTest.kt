package ai.sakana.aura.gallery.presentation

import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GeneratedVideoHistoryPolicyTest {
    @Test
    fun successfulHistoryWriteIsReportedAsRecorded() = runBlocking {
        var persisted = false

        val result = recordGeneratedVideoHistory(
            persist = { persisted = true },
            onFailure = { throw AssertionError("No error was expected", it) },
        )

        assertTrue(result)
        assertTrue(persisted)
    }

    @Test
    fun historyDatabaseFailureDoesNotFailTheAlreadyPublishedVideo() = runBlocking {
        var reported: Exception? = null

        val result = recordGeneratedVideoHistory(
            persist = { throw IOException("Room database is unavailable") },
            onFailure = { reported = it },
        )

        assertFalse(result)
        assertEquals("Room database is unavailable", reported?.message)
    }

    @Test
    fun cancellationDuringOptionalHistoryWriteDoesNotDiscardPublishedVideo() = runBlocking {
        val result = recordGeneratedVideoHistory(
            persist = { throw CancellationException("screen closed after video was published") },
            onFailure = { throw AssertionError("Cancellation is not a history failure", it) },
        )

        assertFalse(result)
    }
}
