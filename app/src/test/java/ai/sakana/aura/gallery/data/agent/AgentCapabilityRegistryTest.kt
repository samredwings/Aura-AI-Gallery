package ai.sakana.aura.gallery.data.agent

import ai.sakana.aura.gallery.domain.agent.AgentCapabilityRegistry
import ai.sakana.aura.gallery.domain.agent.AgentExecutionClass
import ai.sakana.aura.gallery.domain.agent.AgentRiskClass
import com.google.gson.JsonParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentCapabilityRegistryTest {
    @Test
    fun registryExactlyMatchesThePublishedToolAllowlist() {
        val published = AuraAgentToolDefinitions.all.map { it.name }.toSet()
        val registered = AgentCapabilityRegistry.all.map { it.tool }.toSet()

        assertEquals(15, registered.size)
        assertEquals(published, registered)
        assertTrue(AgentCapabilityRegistry.all.all { it.postcondition.isNotBlank() })
    }

    @Test
    fun registryArgumentContractsMatchEveryPublishedToolSchema() {
        val definitions = AuraAgentToolDefinitions.all.associateBy { it.name }
        AgentCapabilityRegistry.all.forEach { capability ->
            val definition = JsonParser.parseString(definitions.getValue(capability.tool).toOpenApiJsonString()).asJsonObject
            val parameters = definition.getAsJsonObject("parameters")
            val propertyNames = parameters.getAsJsonObject("properties").keySet()
            val requiredNames = parameters.getAsJsonArray("required")?.map { it.asString }?.toSet().orEmpty()

            assertEquals(capability.tool, capability.allowedArguments, propertyNames)
            assertEquals(capability.tool, capability.requiredArguments, requiredNames)
        }
    }

    @Test
    fun capabilityMetadataHonestAboutSearchEditorHandoffAndExternalConfirmation() {
        val search = AgentCapabilityRegistry.require("search_media")
        assertEquals(AgentRiskClass.READ_ONLY, search.risk)
        assertTrue(search.postcondition.contains("metadata"))

        val imageEditor = AgentCapabilityRegistry.require("open_ai_erase")
        assertEquals(AgentExecutionClass.EDITOR_HANDOFF, imageEditor.executionClass)
        assertEquals(AgentRiskClass.EXTERNAL_TRANSFER, imageEditor.risk)
        assertTrue(imageEditor.postcondition.contains("exact-effect consent"))
        assertTrue(imageEditor.postcondition.contains("CLIPSeg upload needs separate consent"))

        val videoEditor = AgentCapabilityRegistry.require("open_video_editor")
        assertEquals(AgentRiskClass.EXTERNAL_TRANSFER, videoEditor.risk)
        assertTrue(videoEditor.postcondition.contains("exact-effect consent"))

        assertEquals(
            AgentExecutionClass.EXTERNAL_CONFIRMATION,
            AgentCapabilityRegistry.require("search_web").executionClass,
        )
        assertNotNull(AgentCapabilityRegistry.find("navigate"))
        assertFalse(AgentCapabilityRegistry.all.any { it.postcondition.contains("semantic visual search") })
    }
}
