package ai.sakana.aura.gallery.domain.agent

/**
 * Compiled capability truth for the current Agent allowlist. This is policy metadata, not a
 * provider discovery mechanism: execution still happens only in the corresponding Kotlin handler.
 */
enum class AgentExecutionClass {
    LOCAL_READ,
    LOCAL_ACTION,
    EDITOR_HANDOFF,
    EXTERNAL_CONFIRMATION,
}

enum class AgentRiskClass {
    READ_ONLY,
    REVERSIBLE,
    USER_REVIEW,
    EXTERNAL_TRANSFER,
}

enum class AgentApprovalPolicy {
    APP_ACTION_REVIEW,
    APP_ACTION_AND_DESTINATION_CONFIRMATION,
}

data class AgentToolCapability(
    val tool: String,
    val allowedArguments: Set<String>,
    val requiredArguments: Set<String> = emptySet(),
    val executionClass: AgentExecutionClass,
    val risk: AgentRiskClass,
    val approval: AgentApprovalPolicy,
    val postcondition: String,
)

/**
 * One authoritative static registry for the exact tool names, accepted arguments and declared
 * execution/risk/postcondition semantics. Unknown tools fail closed.
 */
object AgentCapabilityRegistry {
    val all: List<AgentToolCapability> = listOf(
        AgentToolCapability("navigate", setOf("screen"), setOf("screen"), AgentExecutionClass.LOCAL_ACTION, AgentRiskClass.READ_ONLY, AgentApprovalPolicy.APP_ACTION_REVIEW, "The requested Aura destination is opened."),
        AgentToolCapability("search_media", setOf("query", "media_type"), setOf("query"), AgentExecutionClass.LOCAL_READ, AgentRiskClass.READ_ONLY, AgentApprovalPolicy.APP_ACTION_REVIEW, "Matches are limited to accessible name, folder, path and MIME metadata."),
        AgentToolCapability("open_latest_media", setOf("media_type", "query", "media_ref"), executionClass = AgentExecutionClass.LOCAL_ACTION, risk = AgentRiskClass.READ_ONLY, approval = AgentApprovalPolicy.APP_ACTION_REVIEW, postcondition = "A matching accessible item is opened; no file is changed."),
        AgentToolCapability("refresh_library", emptySet(), executionClass = AgentExecutionClass.LOCAL_ACTION, risk = AgentRiskClass.READ_ONLY, approval = AgentApprovalPolicy.APP_ACTION_REVIEW, postcondition = "A local media-index refresh is requested."),
        AgentToolCapability("analyze_library", setOf("destination"), setOf("destination"), AgentExecutionClass.LOCAL_ACTION, AgentRiskClass.READ_ONLY, AgentApprovalPolicy.APP_ACTION_REVIEW, "The selected on-device analysis is started or reported already running."),
        AgentToolCapability("scan_duplicates", setOf("mode"), executionClass = AgentExecutionClass.LOCAL_ACTION, risk = AgentRiskClass.READ_ONLY, approval = AgentApprovalPolicy.APP_ACTION_REVIEW, postcondition = "Optimize opens and a read-only duplicate scan starts."),
        AgentToolCapability("open_ai_erase", setOf("query", "operation", "media_ref", "region_prompt"), executionClass = AgentExecutionClass.EDITOR_HANDOFF, risk = AgentRiskClass.EXTERNAL_TRANSFER, approval = AgentApprovalPolicy.APP_ACTION_REVIEW, postcondition = "The existing AI inpainting editor opens for region edits or erase; mask review is required, CLIPSeg upload needs separate consent, and Colab upload needs separate exact-effect consent."),
        AgentToolCapability("open_tone_editor", setOf("query", "media_ref"), executionClass = AgentExecutionClass.EDITOR_HANDOFF, risk = AgentRiskClass.USER_REVIEW, approval = AgentApprovalPolicy.APP_ACTION_REVIEW, postcondition = "Tone editor opens; preview and save are separate user actions."),
        AgentToolCapability("open_video_editor", setOf("query", "media_ref"), executionClass = AgentExecutionClass.EDITOR_HANDOFF, risk = AgentRiskClass.EXTERNAL_TRANSFER, approval = AgentApprovalPolicy.APP_ACTION_REVIEW, postcondition = "Video Studio opens; remote upload requires a separate exact-effect consent at Apply."),
        AgentToolCapability("find_continuation_shots", emptySet(), executionClass = AgentExecutionClass.LOCAL_READ, risk = AgentRiskClass.READ_ONLY, approval = AgentApprovalPolicy.APP_ACTION_REVIEW, postcondition = "Permission-filtered sequence suggestions are returned for review."),
        AgentToolCapability("save_continuation_set", setOf("group_index", "name"), setOf("group_index"), AgentExecutionClass.LOCAL_ACTION, AgentRiskClass.USER_REVIEW, AgentApprovalPolicy.APP_ACTION_REVIEW, "The chosen permitted sequence is saved as a named AI Set."),
        AgentToolCapability("move_media_to_trash", setOf("query", "media_ref"), executionClass = AgentExecutionClass.LOCAL_ACTION, risk = AgentRiskClass.USER_REVIEW, approval = AgentApprovalPolicy.APP_ACTION_REVIEW, postcondition = "A recoverable Recently Deleted confirmation is shown; no permanent delete is available."),
        AgentToolCapability("restore_from_trash", setOf("query"), setOf("query"), AgentExecutionClass.LOCAL_ACTION, AgentRiskClass.REVERSIBLE, AgentApprovalPolicy.APP_ACTION_REVIEW, "Matching trashed items are restored through Android-approved access."),
        AgentToolCapability("open_settings", emptySet(), executionClass = AgentExecutionClass.LOCAL_ACTION, risk = AgentRiskClass.READ_ONLY, approval = AgentApprovalPolicy.APP_ACTION_REVIEW, postcondition = "Aura Settings opens."),
        AgentToolCapability("search_web", setOf("query"), setOf("query"), AgentExecutionClass.EXTERNAL_CONFIRMATION, AgentRiskClass.EXTERNAL_TRANSFER, AgentApprovalPolicy.APP_ACTION_AND_DESTINATION_CONFIRMATION, "The exact query is staged for separate user confirmation; no search is sent yet."),
    )

    private val byName = all.associateBy(AgentToolCapability::tool)

    fun find(tool: String): AgentToolCapability? = byName[tool]

    fun require(tool: String): AgentToolCapability =
        find(tool) ?: throw IllegalArgumentException("Unsupported Aura Agent capability.")
}
