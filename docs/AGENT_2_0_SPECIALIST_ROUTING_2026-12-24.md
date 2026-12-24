# Aura Agent 2.0 — deterministic specialist routing

**Date:** 24 December 2026  
**Status:** All seven deterministic specialist executors are implemented on `main`; Android CI verification is pending for the current implementation commit.

## Execution model

Aura keeps one local Qwen model as the **Boss planner**. It proposes a bounded ordered plan through the existing tool contract. Kotlin validates the complete proposal, persists it for explicit user approval, then routes approved actions to deterministic specialist modules. Specialist modules are Kotlin execution components, not separate model sessions. This avoids duplicating model memory/latency costs on devices and keeps permissions, payload validation and postconditions inside trusted app code.

## Specialist ownership

| Specialist | Existing tools | Current responsibility |
|---|---|---|
| Media Discovery | `navigate`, `search_media`, `open_latest_media`, `refresh_library` | Permission-filtered lookup and navigation |
| Library Intelligence | `analyze_library`, `scan_duplicates` | On-device face/scene analysis and read-only duplicate scans |
| Photo Editing | `open_ai_erase`, `open_tone_editor` | Non-destructive photo-editor handoff |
| Video Editing | `open_video_editor` | Video Studio handoff |
| Collections & Recovery | `find_continuation_shots`, `save_continuation_set`, `move_media_to_trash`, `restore_from_trash` | Suggestions, user-managed sets and recoverable media recovery |
| Settings | `open_settings` | Settings navigation |
| Web Research | `search_web` | Stage a short public query for separate confirmation |

The routing registry must cover the exact published 15-tool allowlist with no duplicates. A missing or unknown route fails closed.

## Implemented in this slice

- Added a specialist ownership registry for all 15 current tools.
- Added one typed route per specialist and made the router exhaustive across all 15 allowlisted tools.
- Extracted media search/open/navigation/index refresh into `AgentMediaDiscoverySpecialist`.
- Extracted on-device face/scene analysis and read-only duplicate scans into `AgentLibraryIntelligenceSpecialist`.
- Kept AI Erase and tone-editor media resolution, approval re-check and editor handoff in `AgentPhotoEditingSpecialist`.
- Kept Video Studio media resolution, approval re-check and editor handoff in `AgentVideoEditingSpecialist`.
- Extracted continuation-shot suggestions, explicit AI Set save, recoverable trash and restore into `AgentCollectionsRecoverySpecialist`.
- Extracted Settings navigation into `AgentSettingsSpecialist`.
- Extracted web-query policy validation and separate-confirmation staging into `AgentWebResearchSpecialist`.
- Removed all tool execution branches from the central dispatcher; it now validates proposals, tracks plan-step state and delegates.
- Added focused router tests for the five newly extracted domains, alongside the existing photo/video and dispatcher regression tests.

## Existing behavior and safety preserved

- The Boss model still cannot execute native tool calls automatically. Every proposal remains in the existing review/approval flow.
- The dispatcher still revalidates saved arguments before invoking a specialist.
- Media references remain opaque and are resolved only against the current permission-filtered snapshot.
- Opening an editor is a handoff, not a completed edit. The user still reviews, applies and saves.
- AI Erase continues to use the existing local LaMa or explicitly selected Colab path. Remote upload consent remains bound to the exact current source/effect and is not inferred from this routing layer.
- Video Studio remains a remote workflow; no claim of local/offline video processing is introduced.
- Originals remain unchanged by these editor handoffs; the Agent still cannot permanently delete gallery media.

## Capability boundary

Current Photo Editing support is limited to existing AI Erase and tone-editor workflows. This provides a route for user-requested text/watermark/object cleanup where AI Erase can handle the selected mask, but it does not create a new automatic watermark model.

The current Video Editing specialist only opens the existing Video Studio. It does not add face tracking, face segmentation, lighting correction or other new video effects.

AI photo enhancement, upscaling, denoising, deblurring and generative restoration do not have an exposed Agent tool/verified engine in this implementation. Those capabilities, as well as new video face-mask/lighting processors, must not be presented as available until the underlying engine/provider, argument/result contract, approval/consent behavior, cancellation/recovery and end-to-end tests are implemented.

## Next implementation slices

1. Add new photo/video capabilities only when a real engine/provider, typed request/result contract, approval/consent rules, cancellation/recovery behavior and end-to-end tests are ready.
2. Run compatible physical-device tests for memory, latency, interruption, editor handoff and consent expiry/change rejection.
3. Test the configured Colab path against a live provider, including upload, failure, cancellation and result import.
4. Complete signed-production install/update verification.