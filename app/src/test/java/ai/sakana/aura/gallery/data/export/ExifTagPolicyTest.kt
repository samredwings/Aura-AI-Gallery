package ai.sakana.aura.gallery.data.export

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExifTagPolicyTest {
    @Test fun locationMetadataIsExcludedWhenPrivacyOptionIsEnabled() {
        val written = mutableMapOf<String, String>()
        val copied = ExifTagPolicy.copy(
            read = { tag -> if (tag.startsWith("GPS")) "private-location" else "metadata" },
            write = { tag, value -> written[tag] = value },
            includeLocation = false,
        )
        assertFalse(copied.any { it.startsWith("GPS") })
        assertFalse(written.keys.any { it.startsWith("GPS") })
        assertTrue(written.containsKey("DateTimeOriginal"))
        assertTrue(written.containsKey("Make"))
    }

    @Test fun explicitLocationPreservationRemainsAvailable() {
        val written = mutableMapOf<String, String>()
        ExifTagPolicy.copy(
            read = { tag -> if (tag.startsWith("GPS")) "gps" else null },
            write = { tag, value -> written[tag] = value },
            includeLocation = true,
        )
        assertTrue(written.keys.any { it.startsWith("GPS") })
    }
}
