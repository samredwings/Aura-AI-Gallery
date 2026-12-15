package ai.sakana.aura.gallery.domain.agent

import org.junit.Assert.assertEquals
import org.junit.Test

class AgentEditorModelActionPolicyTest {
    @Test
    fun downloadedModelUsesLoadInsteadOfStartingAnotherDownload() {
        assertEquals(AgentEditorModelAction.LOAD, AgentEditorModelActionPolicy.resolve("Downloaded", false, false, false))
        assertEquals(AgentEditorModelAction.LOAD, AgentEditorModelActionPolicy.resolve("Load failed", false, false, false))
        assertEquals(AgentEditorModelAction.LOAD, AgentEditorModelActionPolicy.resolve("Memory constrained", false, false, false))
    }

    @Test
    fun customModelUsesLoadAndFailedDownloadUsesRetry() {
        assertEquals(AgentEditorModelAction.LOAD, AgentEditorModelActionPolicy.resolve("Unknown", false, false, true))
        assertEquals(AgentEditorModelAction.RETRY, AgentEditorModelActionPolicy.resolve("Failed", false, false, false))
        assertEquals(AgentEditorModelAction.RETRY, AgentEditorModelActionPolicy.resolve("Cancelled", false, false, false))
    }

    @Test
    fun activeOrUnsupportedStatesDoNotOfferAnAction() {
        assertEquals(AgentEditorModelAction.NONE, AgentEditorModelActionPolicy.resolve("Ready", true, false, false))
        assertEquals(AgentEditorModelAction.NONE, AgentEditorModelActionPolicy.resolve("Downloaded", false, true, false))
        assertEquals(AgentEditorModelAction.NONE, AgentEditorModelActionPolicy.resolve("Downloading", false, false, false))
        assertEquals(AgentEditorModelAction.NONE, AgentEditorModelActionPolicy.resolve("Unsupported", false, false, false))
    }

    @Test
    fun missingModelOffersDownload() {
        assertEquals(AgentEditorModelAction.DOWNLOAD, AgentEditorModelActionPolicy.resolve("Not downloaded", false, false, false))
    }
}
