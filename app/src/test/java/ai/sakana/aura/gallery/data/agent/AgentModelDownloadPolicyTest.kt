package ai.sakana.aura.gallery.data.agent

import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentModelDownloadPolicyTest {

    @Test
    fun unknownContentLengthUsesIndeterminateProgress() {
        assertEquals(-1, AgentModelDownloadPolicy.progress(25_000_000L, -1L))
        assertEquals(-1, AgentModelDownloadPolicy.progress(25_000_000L, 0L))
    }

    @Test
    fun knownContentLengthReportsBoundedProgress() {
        assertEquals(0, AgentModelDownloadPolicy.progress(0L, 100L))
        assertEquals(50, AgentModelDownloadPolicy.progress(50L, 100L))
        assertEquals(99, AgentModelDownloadPolicy.progress(150L, 100L))
    }

    @Test
    fun retriesTransientHttpStatusesOnly() {
        assertTrue(AgentModelDownloadPolicy.isRetryableHttpStatus(408))
        assertTrue(AgentModelDownloadPolicy.isRetryableHttpStatus(429))
        assertTrue(AgentModelDownloadPolicy.isRetryableHttpStatus(500))
        assertTrue(AgentModelDownloadPolicy.isRetryableHttpStatus(503))
        assertFalse(AgentModelDownloadPolicy.isRetryableHttpStatus(400))
        assertFalse(AgentModelDownloadPolicy.isRetryableHttpStatus(401))
        assertFalse(AgentModelDownloadPolicy.isRetryableHttpStatus(404))
    }

    @Test
    fun retriesIoFailuresWithBoundedAttempts() {
        assertTrue(AgentModelDownloadPolicy.shouldRetry(0, IOException("network reset")))
        assertTrue(AgentModelDownloadPolicy.shouldRetry(2, IOException("timeout")))
        assertFalse(AgentModelDownloadPolicy.shouldRetry(3, IOException("timeout")))
        assertFalse(
            AgentModelDownloadPolicy.shouldRetry(
                0,
                IllegalArgumentException("invalid catalog URL"),
            ),
        )
    }

    @Test
    fun cachedModelMustMeetMinimumSizeAndMatchItsCatalogChecksum() {
        val file = java.io.File.createTempFile("aura-model-cache", ".bin")
        try {
            file.writeBytes("verified model bytes".toByteArray())
            val digest = java.security.MessageDigest.getInstance("SHA-256")
                .digest(file.readBytes())
                .joinToString("") { "%02x".format(it) }

            assertTrue(AgentModelDownloadIntegrity.isUsableModelFile(file, digest, minimumBytes = 1L))
            assertFalse(AgentModelDownloadIntegrity.isUsableModelFile(file, "0".repeat(64), minimumBytes = 1L))
            assertFalse(AgentModelDownloadIntegrity.isUsableModelFile(file, digest, minimumBytes = 1_000L))
        } finally {
            file.delete()
        }
    }

    @Test
    fun integrityCheckRequiresExactSha256() {
        val file = java.io.File.createTempFile("aura-model-integrity", ".bin")
        try {
            file.writeBytes("aura-model".toByteArray())
            val digest = java.security.MessageDigest.getInstance("SHA-256")
                .digest("aura-model".toByteArray())
                .joinToString("") { "%02x".format(it) }

            assertTrue(AgentModelDownloadIntegrity.matchesSha256(file, digest))
            assertFalse(AgentModelDownloadIntegrity.matchesSha256(file, "0".repeat(64)))
            assertFalse(AgentModelDownloadIntegrity.matchesSha256(file, "bad-hash"))
        } finally {
            file.delete()
        }
    }
}
