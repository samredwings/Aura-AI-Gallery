package ai.sakana.aura.gallery.presentation

import ai.sakana.aura.gallery.domain.agent.AgentCapabilityRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentSpecialistRegistryTest {
    @Test
    fun everyPublishedToolBelongsToExactlyOneSpecialist() {
        val publishedTools = AgentCapabilityRegistry.all.map { it.tool }.toSet()
        val assignedTools = AgentSpecialistRegistry.all.flatMap { it.tools }

        assertEquals(publishedTools, assignedTools.toSet())
        assertEquals(assignedTools.size, assignedTools.toSet().size)
        assertEquals(7, AgentSpecialistRegistry.all.size)
        assertTrue(AgentSpecialistRegistry.all.all { it.purpose.isNotBlank() && it.tools.isNotEmpty() })
    }

    @Test
    fun photoAndVideoEditingHaveSeparateSpecialistOwners() {
        assertEquals(AgentSpecialistId.PHOTO_EDITING, AgentSpecialistRegistry.require("open_ai_erase").id)
        assertEquals(AgentSpecialistId.PHOTO_EDITING, AgentSpecialistRegistry.require("open_tone_editor").id)
        assertEquals(AgentSpecialistId.VIDEO_EDITING, AgentSpecialistRegistry.require("open_video_editor").id)
        assertFalse(AgentSpecialistRegistry.require("open_video_editor").tools.contains("open_ai_erase"))
    }

    @Test
    fun unsupportedPhotoRestorationAndVideoSegmentationAreNotAdvertisedAsTools() {
        assertNull(AgentSpecialistRegistry.find("restore_photo"))
        assertNull(AgentSpecialistRegistry.find("enhance_photo"))
        assertNull(AgentSpecialistRegistry.find("video_face_mask"))
        assertNull(AgentSpecialistRegistry.find("video_lighting"))
    }
}
