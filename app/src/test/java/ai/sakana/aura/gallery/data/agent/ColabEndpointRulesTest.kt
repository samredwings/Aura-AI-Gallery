package ai.sakana.aura.gallery.data.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class ColabEndpointRulesTest {
    @Test fun normalizesSecureTunnelUrl() {
        assertEquals("https://aura-example.trycloudflare.com", ColabEndpointRules.normalizeBaseUrl(" https://aura-example.trycloudflare.com/ "))
    }

    @Test fun acceptsExplicitDefaultHttpsPort() {
        assertEquals("https://aura-example.trycloudflare.com", ColabEndpointRules.normalizeBaseUrl("https://aura-example.trycloudflare.com:443"))
    }

    @Test fun rejectsUntrustedHttpsHosts() {
        assertThrows(IllegalArgumentException::class.java) {
            ColabEndpointRules.normalizeBaseUrl("https://attacker.example")
        }
        assertThrows(IllegalArgumentException::class.java) {
            ColabEndpointRules.normalizeBaseUrl("https://trycloudflare.com.attacker.example")
        }
    }

    @Test fun rejectsInsecureHttpUrls() {
        assertThrows(IllegalArgumentException::class.java) { ColabEndpointRules.normalizeBaseUrl("http://aura.example") }
    }

    @Test fun rejectsUrlsWithPathsOrCredentials() {
        assertThrows(IllegalArgumentException::class.java) { ColabEndpointRules.normalizeBaseUrl("https://aura.example/api") }
        assertThrows(IllegalArgumentException::class.java) { ColabEndpointRules.normalizeBaseUrl("https://user:pass@aura.example") }
    }

    @Test fun rejectsBlankTokens() {
        assertThrows(IllegalArgumentException::class.java) { ColabEndpointRules.validateToken("  ") }
    }
}
