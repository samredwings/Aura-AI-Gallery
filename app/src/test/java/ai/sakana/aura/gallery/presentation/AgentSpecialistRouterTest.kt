package ai.sakana.aura.gallery.presentation

import ai.sakana.aura.gallery.domain.agent.AgentToolRequest
import ai.sakana.aura.gallery.domain.agent.DuplicateMode
import ai.sakana.aura.gallery.domain.model.MediaItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlinx.coroutines.runBlocking

class AgentSpecialistRouterTest {
    @Test
    fun mediaDiscoverySpecialistOwnsNavigationAndReturnsTheRealOutcome() = runBlocking {
        var destination: String? = null
        val result = AgentSpecialistRouter().execute(
            action("navigate"),
            AgentToolRequest.Navigate("photos"),
            "Open Photos",
            AgentActionDispatchContext(
                callbacks = AgentActionCallbacks(requestNavigation = {
                    destination = it
                    "Opened Photos."
                }),
            ),
        )

        assertEquals("photos", destination)
        assertEquals("Opened Photos.", result)
    }

    @Test
    fun photoEditingSpecialistPassesTheNaturalLanguageRegionEditPromptIntoExistingInpaintingEditor() = runBlocking {
        val photo = mediaItem(11, "portrait.jpg")
        var openedPrompt: String? = null
        var openedRegionPrompt: String? = null
        var openedUri: String? = null
        val result = AgentSpecialistRouter().execute(
            action("open_ai_erase"),
            AgentToolRequest.OpenAiErase("portrait", "Change the dress to black", null, "the dress"),
            "Change the dress to black",
            AgentActionDispatchContext(
                visibleItems = listOf(photo),
                latestVisibleItems = listOf(photo),
                callbacks = AgentActionCallbacks(
                    markEditJobEditorOpened = { _, uri -> openedUri = uri; true },
                    openAiErase = { _, item, prompt, regionPrompt ->
                        openedUri = item.contentUri
                        openedPrompt = prompt
                        openedRegionPrompt = regionPrompt
                    },
                ),
            ),
        )

        assertEquals(photo.contentUri, openedUri)
        assertEquals("Change the dress to black", openedPrompt)
        assertEquals("the dress", openedRegionPrompt)
        assertTrue(result.contains("AI inpainting"))
    }

    @Test
    fun libraryIntelligenceSpecialistRunsOnlyForTheVisibleLibrary() = runBlocking {
        val photo = mediaItem(1, "library.jpg")
        var analyzed: List<MediaItem> = emptyList()
        var destination: String? = null
        val result = AgentSpecialistRouter().execute(
            action("analyze_library"),
            AgentToolRequest.AnalyzeLibrary("people"),
            "Analyze people",
            AgentActionDispatchContext(
                visibleItems = listOf(photo),
                callbacks = AgentActionCallbacks(
                    selectAnalysisDestination = { destination = it },
                    analyzeLibrary = { analyzed = it },
                ),
            ),
        )

        assertEquals("people", destination)
        assertEquals(listOf(photo), analyzed)
        assertTrue(result.contains("Started on-device"))
    }

    @Test
    fun libraryIntelligenceSpecialistStartsTheRequestedReadOnlyDuplicateScan() = runBlocking {
        val photo = mediaItem(2, "candidate.jpg")
        var mode: String? = null
        var scannedUris: Set<String> = emptySet()
        val result = AgentSpecialistRouter().execute(
            action("scan_duplicates"),
            AgentToolRequest.ScanDuplicates(DuplicateMode.SIMILAR),
            "Find similar duplicates",
            AgentActionDispatchContext(
                visibleItems = listOf(photo),
                latestVisibleItems = listOf(photo),
                callbacks = AgentActionCallbacks(
                    openOptimize = {},
                    scanDuplicates = { selectedMode, uris ->
                        mode = selectedMode
                        scannedUris = uris
                    },
                ),
            ),
        )

        assertEquals("similar", mode)
        assertEquals(setOf(photo.contentUri), scannedUris)
        assertTrue(result.contains("read-only similar duplicate scan"))
    }

    @Test
    fun collectionsSpecialistRestoresOnlyTheMatchingTrashedMedia() = runBlocking {
        val trashed = mediaItem(3, "deleted.jpg")
        var restored: List<MediaItem> = emptyList()
        val result = AgentSpecialistRouter().execute(
            action("restore_from_trash"),
            AgentToolRequest.RestoreFromTrash("deleted"),
            "Restore deleted",
            AgentActionDispatchContext(
                visibleTrashedItems = listOf(trashed),
                callbacks = AgentActionCallbacks(restoreFromTrash = { restored = it }),
            ),
        )

        assertEquals(listOf(trashed), restored)
        assertTrue(result.contains("Requested Android-approved restore"))
    }

    @Test
    fun settingsSpecialistOpensSettingsWithoutChangingOtherState() = runBlocking {
        var opened = false
        val result = AgentSpecialistRouter().execute(
            action("open_settings"),
            AgentToolRequest.OpenSettings,
            "Open settings",
            AgentActionDispatchContext(
                callbacks = AgentActionCallbacks(openSettings = { opened = true }),
            ),
        )

        assertTrue(opened)
        assertEquals("Opened Aura Settings.", result)
    }

    @Test
    fun webResearchSpecialistStagesTheQueryButDoesNotSearchIt() = runBlocking {
        var staged: String? = null
        val result = AgentSpecialistRouter().execute(
            action("search_web"),
            AgentToolRequest.SearchWeb("public documentation"),
            "Find public documentation",
            AgentActionDispatchContext(
                callbacks = AgentActionCallbacks(queueWebSearch = { staged = it }),
            ),
        )

        assertEquals("public documentation", staged)
        assertTrue(result.contains("No browser was opened"))
    }

    private fun action(tool: String) =
        PendingAgentAction("specialist-$tool", tool, emptyMap(), "Run $tool")

    private fun mediaItem(id: Long, name: String) = MediaItem(
        id = id,
        contentUri = "content://media/external/$id",
        displayName = name,
        mimeType = "image/jpeg",
        sizeBytes = 10,
        dateTakenEpochMillis = id * 100,
        width = 100,
        height = 100,
        isFavorite = false,
        mediaType = "IMAGE",
        bucketName = "Camera",
    )
}
