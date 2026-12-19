package ai.sakana.aura.gallery.data.provider

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GeneratedVideoRulesTest {
    @Test fun acceptsAnIsoBaseMediaMp4Header() {
        assertTrue(GeneratedVideoRules.isMp4(byteArrayOf(0, 0, 0, 24, 102, 116, 121, 112, 105, 115, 111, 109)))
    }

    @Test fun rejectsEmptyShortAndNonMp4Payloads() {
        assertFalse(GeneratedVideoRules.isMp4(byteArrayOf()))
        assertFalse(GeneratedVideoRules.isMp4(byteArrayOf(0, 0, 0, 8, 102, 116, 121, 112)))
        assertFalse(GeneratedVideoRules.isMp4(byteArrayOf(0, 0, 0, 12, 119, 101, 98, 109, 0, 0, 0, 0)))
    }
}
