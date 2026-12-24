package ai.sakana.aura.gallery.presentation

import ai.sakana.aura.gallery.domain.agent.AgentCapabilityRegistry

/**
 * Deterministic task-specialist ownership for Aura's existing tool allowlist.
 *
 * These are Kotlin execution domains, not additional LLM sessions. The local Boss model plans;
 * Kotlin validates and routes approved actions to the domain handler that owns the operation.
 */
internal enum class AgentSpecialistId(val displayName: String) {
    MEDIA_DISCOVERY("Media Discovery"),
    LIBRARY_INTELLIGENCE("Library Intelligence"),
    PHOTO_EDITING("Photo Editing"),
    VIDEO_EDITING("Video Editing"),
    COLLECTIONS_RECOVERY("Collections & Recovery"),
    SETTINGS("Settings"),
    WEB_RESEARCH("Web Research"),
}

internal data class AgentSpecialistDefinition(
    val id: AgentSpecialistId,
    val purpose: String,
    val tools: Set<String>,
) {
    val displayName: String get() = id.displayName
}

/** Every published tool belongs to exactly one specialist; unknown tools fail closed. */
internal object AgentSpecialistRegistry {
    val all: List<AgentSpecialistDefinition> = listOf(
        AgentSpecialistDefinition(
            AgentSpecialistId.MEDIA_DISCOVERY,
            "Find and open permission-accessible media, navigate, and refresh the local index.",
            setOf("navigate", "search_media", "open_latest_media", "refresh_library"),
        ),
        AgentSpecialistDefinition(
            AgentSpecialistId.LIBRARY_INTELLIGENCE,
            "Run on-device face/scene analysis and read-only duplicate discovery.",
            setOf("analyze_library", "scan_duplicates"),
        ),
        AgentSpecialistDefinition(
            AgentSpecialistId.PHOTO_EDITING,
            "Open non-destructive photo editing workflows and leave preview/save decisions to the user.",
            setOf("open_ai_erase", "open_tone_editor"),
        ),
        AgentSpecialistDefinition(
            AgentSpecialistId.VIDEO_EDITING,
            "Open Video Studio; remote processing remains user-applied and separately consented.",
            setOf("open_video_editor"),
        ),
        AgentSpecialistDefinition(
            AgentSpecialistId.COLLECTIONS_RECOVERY,
            "Suggest sequences and manage user-reviewed AI Sets, recoverable trash, and restore.",
            setOf("find_continuation_shots", "save_continuation_set", "move_media_to_trash", "restore_from_trash"),
        ),
        AgentSpecialistDefinition(
            AgentSpecialistId.SETTINGS,
            "Open application settings without changing device or account state.",
            setOf("open_settings"),
        ),
        AgentSpecialistDefinition(
            AgentSpecialistId.WEB_RESEARCH,
            "Stage a bounded public web search for separate user confirmation.",
            setOf("search_web"),
        ),
    )

    private val byTool: Map<String, AgentSpecialistDefinition> =
        all.flatMap { specialist -> specialist.tools.map { tool -> tool to specialist } }.toMap()

    init {
        val publishedTools = AgentCapabilityRegistry.all.map { it.tool }.toSet()
        val assignedTools = all.flatMap { it.tools }
        check(assignedTools.size == assignedTools.toSet().size) { "An Aura tool is assigned to multiple specialists." }
        check(byTool.keys == publishedTools) { "Specialist routing must cover the exact published Aura tool allowlist." }
    }

    fun find(tool: String): AgentSpecialistDefinition? = byTool[tool]

    fun require(tool: String): AgentSpecialistDefinition =
        find(tool) ?: throw IllegalArgumentException("No specialist owns this Aura capability.")
}
