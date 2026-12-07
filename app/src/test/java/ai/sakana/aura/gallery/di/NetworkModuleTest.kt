package ai.sakana.aura.gallery.di

import ai.sakana.aura.gallery.data.agent.ColabBridgeClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertSame
import org.junit.Test

class NetworkModuleTest {
    @Test
    fun sharedClientUsesBoundedTimeoutsPoolingRetriesAndNoRedirects() {
        val pool = NetworkModule.provideConnectionPool()
        val client = NetworkModule.provideOkHttpClient(pool)

        assertEquals(ColabBridgeClient.CONNECT_TIMEOUT_MS, client.connectTimeoutMillis)
        assertEquals(ColabBridgeClient.READ_TIMEOUT_MS, client.readTimeoutMillis)
        assertEquals(ColabBridgeClient.READ_TIMEOUT_MS, client.writeTimeoutMillis)
        assertEquals(ColabBridgeClient.READ_TIMEOUT_MS + ColabBridgeClient.CONNECT_TIMEOUT_MS, client.callTimeoutMillis)
        assertTrue(client.retryOnConnectionFailure)
        assertFalse(client.followRedirects)
        assertFalse(client.followSslRedirects)
        assertSame(pool, client.connectionPool)
    }
}
