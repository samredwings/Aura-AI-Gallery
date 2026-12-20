package ai.sakana.aura.gallery.data.agent

import com.google.ai.edge.litertlm.OpenApiTool
import com.google.ai.edge.litertlm.ToolProvider
import com.google.ai.edge.litertlm.tool

/**
 * Publishes Aura's bounded action vocabulary to LiteRT-LM. automaticToolCalling remains disabled:
 * the model can propose actions, but the app persists them and waits for explicit user approval.
 */
internal object AuraAgentToolProvider {
    fun providers(): List<ToolProvider> = AuraAgentToolDefinitions.all.map { definition ->
        tool(object : OpenApiTool {
            override fun getToolDescriptionJsonString(): String = definition.toOpenApiJsonString()

            override fun execute(paramsJsonString: String): String = definition.approvalRequiredResult()
        })
    }
}
