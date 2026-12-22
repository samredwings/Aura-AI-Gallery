package ai.sakana.aura.gallery.domain.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AgentLocalCommandRouterTest {
    @Test
    fun routesExplicitSettingsNavigationCommandsWithoutModelInference() {
        listOf("Open Settings", "open settings screen", "Please open the settings", "Go to Settings", "Show Settings.", "settings")
            .forEach { prompt -> assertEquals(prompt, "open_settings", AgentLocalCommandRouter.resolve(prompt)?.tool) }
    }

    @Test
    fun opensNewestPhotoMatchingAlbumOrFolderQuery() {
        val action = AgentLocalCommandRouter.resolve("open last image of the couple")
        assertEquals("open_latest_media", action?.tool)
        assertEquals("photo", action?.arguments?.get("media_type"))
        assertEquals("couple", action?.arguments?.get("query"))
    }

    @Test
    fun opensNewestVideoWhenClipIsRequested() {
        val action = AgentLocalCommandRouter.resolve("show the most recent video")
        assertEquals("open_latest_media", action?.tool)
        assertEquals("video", action?.arguments?.get("media_type"))
        assertNull(action?.arguments?.get("query"))
    }

    @Test
    fun sendsFaceAndSimilarShotRequestsToLibraryAnalyzer() {
        val action = AgentLocalCommandRouter.resolve("recognize faces and similar shots")
        assertEquals("analyze_library", action?.tool)
        assertEquals("people", action?.arguments?.get("destination"))
    }

    @Test
    fun startsFullGalleryAnalysisWithInformalWording() {
        val action = AgentLocalCommandRouter.resolve("you start to analyze with whole gallery")
        assertEquals("analyze_library", action?.tool)
        assertEquals("people", action?.arguments?.get("destination"))
    }

    @Test
    fun routesSimilarSceneRequestsToAiSets() {
        val action = AgentLocalCommandRouter.resolve("find similar shots")
        assertEquals("analyze_library", action?.tool)
        assertEquals("ai_sets", action?.arguments?.get("destination"))
    }

    @Test
    fun routesOrganizeMyPicturesToLibraryInsteadOfAskingForImageSelection() {
        val action = AgentLocalCommandRouter.resolve("organize my pictures")
        assertEquals("navigate", action?.tool)
        assertEquals("photos", action?.arguments?.get("screen"))
    }

    @Test
    fun routesExplicitVideoStudioRequestsAndUsesTheSelectedVideoContext() {
        val selected = AgentLocalCommandRouter.resolve("Edit this video", hasCurrentVideo = true)
        assertEquals("open_video_editor", selected?.tool)
        assertEquals(AgentVideoMediaContextPolicy.CURRENT_VIDEO_QUERY, selected?.arguments?.get("query"))

        val latest = AgentLocalCommandRouter.resolve("Edit the latest video")
        assertEquals("open_video_editor", latest?.tool)
        assertEquals("", latest?.arguments?.get("query"))

        val openStudio = AgentLocalCommandRouter.resolve("Open Video Studio")
        assertEquals("open_video_editor", openStudio?.tool)
        assertEquals("", openStudio?.arguments?.get("query"))

        assertNull(AgentLocalCommandRouter.resolve("Edit this video"))
    }

    @Test
    fun doesNotTurnQuestionsOrGeneralDiscussionIntoActions() {
        listOf(
            "How do I open settings?", "Where can I find settings?", "Tell me about the settings screen",
            "Can settings change the gallery theme?", "Open my photo settings album",
            "Which photo is the latest?", "How does face recognition work?", "Maybe I should organize my photos",
        ).forEach { prompt -> assertNull(prompt, AgentLocalCommandRouter.resolve(prompt)) }
    }
}
