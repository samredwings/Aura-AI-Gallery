package ai.sakana.aura.gallery.data.vision.ncnn

import java.net.URL
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NcnnModelDownloadPolicyTest {
    @Test
    fun redirectStatusCodesAreExplicit() {
        listOf(301, 302, 303, 307, 308).forEach {
            assertTrue(NcnnModelDownloadPolicy.isRedirect(it))
        }
        listOf(200, 206, 304, 400, 404, 500).forEach {
            assertFalse(NcnnModelDownloadPolicy.isRedirect(it))
        }
    }

    @Test
    fun redirectLimitIsBounded() {
        assertEquals(5, NcnnModelDownloadPolicy.MAX_REDIRECTS)
    }

    @Test
    fun redirectsMustStayOnHttpsAndCannotEmbedCredentials() {
        val source = URL("https://models.example/model.bin")
        assertEquals(
            "cdn.example",
            NcnnModelDownloadPolicy.redirectTarget(source, "https://cdn.example/model.bin").host,
        )
        assertTrue(
            runCatching {
                NcnnModelDownloadPolicy.redirectTarget(source, "http://cdn.example/model.bin")
            }.isFailure,
        )
        assertTrue(
            runCatching {
                NcnnModelDownloadPolicy.redirectTarget(source, "https://token:secret@cdn.example/model.bin")
            }.isFailure,
        )
        assertTrue(runCatching { NcnnModelDownloadPolicy.redirectTarget(source, null) }.isFailure)
    }

    @Test
    fun transientHttpFailuresAreRetryableButPermanentFailuresAreNot() {
        listOf(408, 429, 500, 502, 503, 599).forEach {
            assertTrue(NcnnModelDownloadPolicy.isRetryableHttpStatus(it))
        }
        listOf(400, 401, 403, 404, 422).forEach {
            assertFalse(NcnnModelDownloadPolicy.isRetryableHttpStatus(it))
        }
    }

    @Test
    fun retryCountIsBounded() {
        assertTrue(NcnnModelDownloadPolicy.shouldRetry(0, retryable = true))
        assertTrue(NcnnModelDownloadPolicy.shouldRetry(1, retryable = true))
        assertTrue(NcnnModelDownloadPolicy.shouldRetry(2, retryable = true))
        assertFalse(NcnnModelDownloadPolicy.shouldRetry(3, retryable = true))
        assertFalse(NcnnModelDownloadPolicy.shouldRetry(0, retryable = false))
    }

    @Test
    fun progressIsBoundedAndDoesNotReportCompletionBeforeInstall() {
        assertEquals(0, NcnnModelDownloadPolicy.progress(0, 100))
        assertEquals(1, NcnnModelDownloadPolicy.progress(1, 100))
        assertEquals(99, NcnnModelDownloadPolicy.progress(100, 100))
        assertEquals(99, NcnnModelDownloadPolicy.progress(150, 100))
        assertEquals(0, NcnnModelDownloadPolicy.progress(100, 0))
    }
}
