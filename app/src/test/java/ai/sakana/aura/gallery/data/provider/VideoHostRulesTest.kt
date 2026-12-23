package ai.sakana.aura.gallery.data.provider

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoHostRulesTest {
    @Test
    fun allowsKnownProviderHostsAndTheirSubdomains() {
        assertTrue(VideoHostRules.isAllowed("router.huggingface.co", "router.huggingface.co"))
        assertTrue(VideoHostRules.isAllowed("router.huggingface.co", "cdn.huggingface.co"))
        assertTrue(VideoHostRules.isAllowed("router.huggingface.co", "assets.hf.co"))
        assertTrue(VideoHostRules.isAllowed("router.huggingface.co", "cdn.fal.media"))
        assertTrue(VideoHostRules.isAllowed("fal.media", "fal.media"))
    }

    @Test
    fun rejectsUnknownInitialHostsEvenWhenThereIsNoRedirect() {
        assertFalse(VideoHostRules.isAllowed("attacker.example", "attacker.example"))
        assertFalse(VideoHostRules.isAllowed("storage.attacker.example", "storage.attacker.example"))
    }

    @Test
    fun rejectsRedirectsToUnknownHosts() {
        assertFalse(VideoHostRules.isAllowed("router.huggingface.co", "attacker.example"))
        assertFalse(VideoHostRules.isAllowed("router.huggingface.co", "huggingface.co.attacker.example"))
        assertFalse(VideoHostRules.isAllowed("router.huggingface.co", "fakehuggingface.co"))
    }

    @Test
    fun rejectsKnownRedirectTargetsWhenTheInitialHostIsUntrusted() {
        assertFalse(VideoHostRules.isAllowed("attacker.example", "cdn.huggingface.co"))
    }
}
