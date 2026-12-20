package ai.sakana.aura.gallery.data.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentModelCatalogTest {
    @Test
    fun defaultsToTheLiteRtQwen35FunctionCallingBundle() {
        val model = AgentModelCatalog.LOCAL_LLM

        assertEquals("qwen3.5-0.8b", model.id)
        assertEquals("Qwen3.5 0.8B", model.displayName)
        assertEquals("Qwen3.5-0.8B_mixed48_h1024.litertlm", model.fileName)
        assertEquals(
            "https://huggingface.co/litert-community/Qwen3.5-0.8B/resolve/main/Qwen3.5-0.8B_mixed48_h1024.litertlm",
            model.downloadUrl,
        )
        assertEquals(
            "61c65dbcaa86461184df1b60a82941c5d3e65fb535411d1b2192ccf222e98b35",
            model.sha256,
        )
        assertEquals("464 MiB", model.approximateSizeLabel)
        assertTrue(model.purpose.contains("tool calling"))
    }
}
