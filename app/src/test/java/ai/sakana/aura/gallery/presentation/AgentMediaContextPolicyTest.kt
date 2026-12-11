package ai.sakana.aura.gallery.presentation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentMediaContextPolicyTest {
    @Test fun `recognizes references to the image already open in the viewer`() {
        listOf("this photo", "this image", "the currently open image", "selected photo", "this one", "latest photo", "photo", " ").forEach {
            assertTrue("Expected current photo reference for '$it'", AgentMediaContextPolicy.isCurrentPhotoReference(it))
        }
    }

    @Test fun `does not replace an explicit photo search with current context`() {
        assertFalse(AgentMediaContextPolicy.isCurrentPhotoReference("IMG_20261211_1234"))
    }

    @Test fun `context prompt tells Aura to target the open image and wait for saved confirmation`() {
        val prompt = AgentMediaContextPolicy.promptWithCurrentPhoto("Remove the watermark", "trip.jpg", 4000, 3000)
        assertTrue(prompt.contains(AgentMediaContextPolicy.CURRENT_PHOTO_QUERY))
        assertTrue(prompt.contains("Do not ask for a directory"))
        assertTrue(prompt.contains("never claim the pixels were edited or saved"))
        assertTrue(prompt.endsWith("User request: Remove the watermark"))
    }
}
