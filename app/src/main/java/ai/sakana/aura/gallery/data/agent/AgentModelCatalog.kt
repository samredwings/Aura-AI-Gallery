package ai.sakana.aura.gallery.data.agent

data class AgentModelSpec(
    val id: String,
    val displayName: String,
    val fileName: String,
    val downloadUrl: String,
    val sha256: String,
    val approximateSizeLabel: String,
    val purpose: String,
    val minimumRamMb: Int = 0,
    val minimumAppHeapMb: Int = 0,
    val supportedAbis: Set<String> = setOf("arm64-v8a", "x86_64"),
    val minimumAvailableRamMb: Int = 0,
)

object AgentModelCatalog {
    const val LITERT_LM_RUNTIME_VERSION = "0.20.1"

    val LOCAL_LLM = AgentModelSpec(
        id = "qwen3.5-0.8b",
        displayName = "Qwen3.5 0.8B",
        fileName = "Qwen3.5-0.8B_mixed48_h1024.litertlm",
        downloadUrl = "https://huggingface.co/litert-community/Qwen3.5-0.8B/resolve/main/Qwen3.5-0.8B_mixed48_h1024.litertlm",
        sha256 = "61c65dbcaa86461184df1b60a82941c5d3e65fb535411d1b2192ccf222e98b35",
        approximateSizeLabel = "464 MiB",
        purpose = "Offline chat and native Aura tool calling",
        minimumRamMb = 4_096,
        minimumAppHeapMb = 256,
        minimumAvailableRamMb = 1_536,
    )

    val INPAINTING = AgentModelSpec(
        id = "lama-inpaint",
        displayName = "LaMa Inpainting",
        fileName = "lama_fp32.onnx",
        downloadUrl = "https://huggingface.co/sapienkit/LaMa-ONNX/resolve/main/lama_fp32.onnx",
        sha256 = "1faef5301d78db7dda502fe59966957ec4b79dd64e16f03ed96913c7a4eb68d6",
        approximateSizeLabel = "208 MB",
        purpose = "Local object, text and watermark removal",
        minimumRamMb = 3_072,
        minimumAppHeapMb = 192,
        minimumAvailableRamMb = 512,
    )

    val all = listOf(LOCAL_LLM, INPAINTING)
    fun find(id: String): AgentModelSpec? = all.firstOrNull { it.id == id }
}
