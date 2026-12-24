# Aura Local Agent and AI Erase

This guide describes the Android implementation on `main` as reconciled on 24 December 2026. It distinguishes available workflows from model-quality and device-acceptance work that remains open.

## 1. Aura Local Agent

### Entry point

Open the persistent **Ask Aura** pill above the gallery navigation, or choose Aura Agent from Explore or the More sheet. The chat opens at its middle detent over the current gallery destination. Dragging expands it to full height; Back from full height collapses to the middle detent, and a second Back dismisses it to the persistent launcher peek. The thread uses persisted message IDs as stable list keys, retains local timestamps, and does not yank the reader to the bottom after they scroll away; a Jump to Latest control appears for unseen messages. On-device LiteRT-LM output streams into a temporary assistant bubble. Text responses and native structured function calls are parsed into the existing allowlisted action contract; tool arguments remain hidden until the complete response passes validation. Stop interrupts native generation and recreates the local conversation session. Qwen3.5 uses LiteRT-LM ThinkingConfig with thinking enabled and a 256-token budget, alongside the configured sampler (temperature 0.7, top-p 0.8, top-k 20). The composer stays anchored above the keyboard. Model-download status, skill import, quick actions and a review/execute step for supported gallery actions remain available. Explicit imperative Settings commands route deterministically to the open_settings action; explanatory questions remain ordinary chat. The chat model and image-edit model are independent downloads: Qwen3.5 powers conversation and native tool planning; LaMa powers local inpainting in AI Erase. Long-running model downloads use WorkManager's data-sync foreground-service type on Android Q and later; LaMa download and inference were exercised on an Android 15 emulator.

### Language model

| Property | Value |
|---|---|
| Model | Qwen3.5 0.8B (mixed int4/int8) |
| Runtime | LiteRT-LM 0.20.1 |
| Backend | CPU |
| Approximate download | 464 MiB (486,539,264 bytes) |
| Local file | files/ai-models/Qwen3.5-0.8B_mixed48_h1024.litertlm |
| Source | https://huggingface.co/litert-community/Qwen3.5-0.8B |
| License | Apache-2.0 |
| SHA-256 | 61c65dbcaa86461184df1b60a82941c5d3e65fb535411d1b2192ccf222e98b35 |

The selected mixed48 bundle includes the Qwen3.5 thinking and tool-calling chat template and requires LiteRT-LM 0.20.0 or later. Its Hugging Face model card reports a successful single `get_weather(location)` native-tool smoke test using a 0.20.0 development runtime; that publisher test is not an Aura end-to-end Android acceptance test. Aura configures a bounded 256-token thinking budget and keeps native tool execution behind the existing user approval step.

**Device validation status (20 December 2026):** the exact model artifact was downloaded and its SHA-256 matched the Hugging Face manifest. Android unit tests, debug APK assembly and lint passed, and the app launched on the API 35 emulator without a fatal startup exception. The emulator reports about 2.5 GiB total RAM, below Aura's 4 GiB eligibility floor, so the model correctly remains ineligible there; live model inference and Aura-specific native tool calling still need a compatible physical device.

The text model is downloaded through WorkManager. The app checks the file against the checksum pinned in AgentModelCatalog before making it available. Network access is needed for the initial download; after installation, conversation inference runs locally. Before download or initialization, Aura requires at least 4,096 MiB reported device RAM, a 256 MiB Android app heap, 1,536 MiB currently available RAM and either `arm64-v8a` or `x86_64`. Unsupported devices see the reason and cannot queue the Qwen download. These are conservative eligibility thresholds, not a performance guarantee; see [model device compatibility](MODEL_DEVICE_COMPATIBILITY.md). The configured Qwen3.5 0.8B is a general-purpose chat and tool-calling model; it is not an adult-roleplay fine-tune or an explicitly uncensored model. No alternate NSFW/LoRA adapter is currently installed.

### Supported agent actions

The response parser accepts only the following named tools and validates their arguments:

- navigate(screen)
- search_media(query, media_type)
- open_latest_media(media_type, query, media_ref)
- refresh_library()
- analyze_library(destination)
- scan_duplicates(mode)
- open_ai_erase(query, operation, media_ref)
- open_tone_editor(query, media_ref)
- open_video_editor(query, media_ref)
- find_continuation_shots()
- save_continuation_set(group_index, name)
- move_media_to_trash(query, media_ref)
- restore_from_trash(query)
- open_settings()
- search_web(query)

`open_video_editor` resolves the selected or searched video from the current permission-filtered gallery snapshot and opens Video Studio as an editor handoff. It stops the approved action plan; the user must choose and apply an operation in Video Studio. Opening the editor does not upload, edit or save the video. The same handoff rule applies to photo editors.

The model does not execute generated Kotlin, Java, shell commands, downloaded scripts or arbitrary plugin code. Unknown tools and malformed tool structures are rejected. Tool output is bounded and sanitized before it is returned to the model; media names and folder labels are framed as untrusted data. Overlapping chat requests are ignored, recoverable native conversation-state errors can rebuild the local session and retry once, and coroutine cancellation is propagated rather than turned into an apparent success.

### Continuation-shot suggestions

Continuation grouping is heuristic. It uses capture-time proximity, image aspect ratio and perceptual-hash similarity. A suggestion is not proof of a burst or a shared scene. Model-facing output is bounded to at most six groups and six media samples per group, while the app retains the full local groups for the user's save action. Saving a named group requires an explicit request.

### Skills

Use Learn Skill to import a Markdown or text file. Aura parses the skill name, description and instructions and stores them in Room. Skill reads are bounded at 20,000 characters. At most five enabled skills and up to 6,000 instruction characters are included as reference context for a turn.

Imported skills are untrusted guidance, not executable plugins, system instructions or new user requests. Importing a skill does not install a binary, run a script, grant permissions, add tools or bypass action allowlists and confirmation requirements.

### Durable action review

Model-proposed and deterministic gallery actions are saved to the local `agent_pending_actions` Room table. The app restores unapproved proposals after process restart and shows the original request, proposed tools and their arguments in an action-review card. Actions are not invoked by a Compose lifecycle callback. The user must tap **Approve & Run** or **Discard**. Approval atomically takes and clears the saved batch before handing it to the existing tool executor, preventing repeated callbacks or a process restart from automatically replaying it. For a native LiteRT-LM tool call, the live conversation session is retained while the user reviews the proposal; after execution, Aura sends the approved tool result through the session's native ToolResponse API. If the user discards the proposal, Aura closes the unresolved native session and rebuilds from persisted chat history before accepting another turn. If the app is interrupted after approval, the batch is not silently retried; the user can ask Aura to prepare it again.

### Trash and restore

The agent may move matching media to Aura's recoverable trash only when the user explicitly asks to delete, trash or move it to Recently Deleted. A request to remove text or a watermark is an edit request, not a request to trash the photo. Permanent deletion is not exposed as an agent action. Users can ask the agent to restore items from Recently Deleted.

### Web access and privacy

The search_web action is used only when the user requests external search or outside information is needed. Before opening an external browser, Aura validates the query and presents the exact text for user approval. The app rejects content URIs, local storage paths, common photo/video filenames and values matching visible or recently deleted gallery metadata. No photo or file is attached to the search.

Network access is used for model downloads, approved searches and the explicitly user-selected Colab GPU inpainting route. Local chat, scene/face analysis, gallery actions and the LaMa inpainting route are device-side operations. Do not send private photo content, local URIs or library metadata to external search. Colab is a separate, user-owned third-party processing destination, not part of local inference.

## 2. AI Erase

### User workflow

1. Open a photo and enter AI Erase, choose Remove object or Remove text / watermark from the Editor's AI Tools tab, or ask Aura Agent to open AI Erase for a matching photo.
2. For requests mentioning text, writing, captions, subtitles or a watermark, Aura runs ML Kit Text Recognition locally and highlights candidate text regions.
3. Review the OCR suggestions and brush mask. Clear selections or undo strokes as needed; OCR is a selection aid, not an automatic destructive action.
4. Choose **On-device** or **Colab GPU**. The local choice requires the LaMa model to be installed. The Colab choice requires the user-owned bridge to be connected in Aura Agent.
5. Choose the matching erase action. Colab uploads only the selected image and reviewed mask after this explicit action; each file must be 15 MiB or smaller. The bridge inpaints a padded crop around the reviewed mask, composites only white-mask pixels into the original full-resolution image, and returns lossless PNG up to 40 MiB. Larger results are rejected with HTTP 413 instead of being re-encoded. The returned image must have the same dimensions as the reviewed source/mask. Neither engine overwrites the original.
6. The generated output is saved as a separate MediaStore item and linked to the source through Room version metadata. The Room-backed gallery index refreshes so the derivative appears without restarting Aura.

### Inpainting model

| Property | Value |
|---|---|
| Model | LaMa Inpainting ONNX |
| Runtime | ONNX Runtime Android 1.32.0 |
| Approximate download | 208 MB |
| Local file | files/ai-models/lama_fp32.onnx |
| Source | https://huggingface.co/sapienkit/LaMa-ONNX |
| SHA-256 | 1faef5301d78db7dda502fe59966957ec4b79dd64e16f03ed96913c7a4eb68d6 |

The model is downloaded through WorkManager and verified against the checksum in AgentModelCatalog. Download requires network access; inference runs locally after installation. LaMa requires at least 3,072 MiB reported device RAM, a 192 MiB Android app heap and either `arm64-v8a` or `x86_64`. Unsupported configurations are blocked before download and native inference.

### Processing behavior

- ML Kit Text Recognition proposes candidate text/watermark regions on-device. The user reviews the regions before saving.
- Object-removal requests use the manual brush mask; the model does not infer arbitrary object masks from free-form prompts.
- The processor prepares a bounded source image/mask input for LaMa inference and composites generated pixels only into masked regions of a copy.
- Full-size input decoding is bounded by a 4,096-pixel maximum edge using a tested power-of-two sample size.
- Temporary mask ownership is explicit and resources are released on success, failure and cancellation.
- The screen-owned preview bitmap is released when the photo/screen changes. OCR and inpainting acquire reference-counted leases, so a pending background operation can finish safely before the bitmap is recycled. The disposed-resource cache uses weak identity references, avoiding retention of recycled bitmap objects for the ViewModel lifetime; deferred/duplicate disposal and unbalanced releases are covered by unit tests.
- The resulting pixels are exported as a separate media item. The prompt, operation and model identity are retained in version metadata. Colab output is accepted only when its dimensions match the reviewed source/mask; failed version-metadata insertion removes the derivative.

This is targeted inpainting, not general prompt-driven image generation. The Editor's object/text removal actions route to AI Erase and use the explicitly selected local LaMa or Colab GPU engine. Extend image/canvas expansion remains unavailable without a separately configured generative image model. Colab use sends user-selected media to a third-party runtime; local execution remains the default and no automatic cloud fallback occurs. Quality depends on mask placement, context around the mask, model behavior and source-image content. A broad real-photo quality benchmark remains open.

## 3. Chat, skills and media-version persistence

The current Room database is version 21. Local Agent tool proposals are stored in `agent_pending_actions`; unapproved proposals are restored after process restart and require an explicit Approve & Run action. Discard removes them without running a tool. Approval consumes the saved batch atomically before execution to prevent automatic replay.

- media_versions stores the source URI, derivative URI, operation, prompt, model ID and creation timestamp.
- agent_skills stores skill identity, name, description, instructions, optional source URI, enabled state and creation timestamp.
- agent_messages stores local chat messages, generated row IDs and timestamps. UI rows retain these values rather than deriving keys from position or message text.

Migration 9→10 creates media_versions and agent_skills. Migration 10→11 creates agent_messages; migration 11→12 adds Generation Intelligence persistence; 12→13 adds pending Agent actions; 13→14 adds character references; 14→15 adds message attachment references and an edit-job table; 15→16 adds Agent memories; 16→17 removes the then-unused edit-job table while preserving attachments and memories; 17→18 adds distinct Aura-trash and system-trash state; 18→19 restores the active Agent edit-job table; 19→20 adds custom albums and memberships; 20→21 adds the durable operation-job ledger. The Agent restores the latest 100 messages and caps stored history at 500 messages; clearing history is an explicit user action.

The original media row remains the source of truth. Inpainted output is a separate derivative. The current database schema export is app/schemas/ai.sakana.aura.gallery.data.local.AuraGalleryDatabase/21.json.

## 4. Implementation map

| Area | Source |
|---|---|
| Agent chat, model lifecycle and local message persistence | presentation/LocalAgentViewModel.kt; domain/agent/AgentSystemPrompt.kt |
| Agent launcher, overlay host and gallery navigation | presentation/GalleryScreen.kt |
| Agent screen orchestration and model/skill state | presentation/LocalAgentScreen.kt |
| Keyed lazy conversation thread, message/stream/typing bubbles and scroll surface | presentation/AgentThread.kt, presentation/AgentThreadScrollPolicy.kt |
| Keyboard-safe composer, quick commands, Stop and skill entry points | presentation/AgentComposer.kt |
| Tool response parser and allowlist | domain/agent/AgentResponseParser.kt |
| Continuation-shot grouping and action policy | domain/agent/LocalAgentRules.kt |
| Model IDs, URLs and checksums | data/agent/AgentModelCatalog.kt |
| Model download and storage | data/agent/AgentModelManager.kt, data/agent/AgentModelDownloadWorker.kt |
| Model RAM/heap/ABI eligibility | data/agent/AgentModelDevicePolicy.kt |
| LiteRT conversation runtime, native streaming/cancellation and turn orchestration | data/agent/AgentConversationRuntime.kt, data/agent/AgentConversationOrchestrator.kt, domain/agent/AgentMessageStreamDecoder.kt |
| AI Erase UI, local/Colab engine choice, prompt handoff and masks | presentation/AiEraseScreen.kt, presentation/AiEraseViewModel.kt, data/agent/ColabBridgeCredentialStore.kt, presentation/GalleryScreen.kt |
| Prompt-to-OCR selection rules | domain/editing/AiEraseRequestRules.kt |
| Inpainting inference | data/agent/AiEraseProcessor.kt |
| Version, skills and message persistence | data/local/MediaVersionEntity.kt, data/local/AgentSkillEntity.kt, data/local/AgentMessageEntity.kt, data/local/AgentDataDao.kt |
| Room schema and migrations | data/local/AuraGalleryDatabase.kt |

## 5. Known limitations and acceptance gates

- Model eligibility checks now reject devices below the configured RAM/app-heap floors or without a supported 64-bit ABI. This does not replace physical-device verification of downloads, initialization, inference latency, memory pressure or thermal behavior.
- LaMa output has not yet passed a comprehensive real-photo benchmark for object, text and watermark removal.
- OCR-driven text selection is a reviewed suggestion; general object selection remains brush-driven.
- Free-form conversational generative image editing is not implemented.
- Continuation-shot suggestions require precision/recall evaluation against labelled sequences.
- Browser search is external, requires user review and must not receive local media data.
- Skills remain parsed Markdown/text guidance only; there is no arbitrary code execution or unrestricted shell access.

Run from the repository root:

    ./gradlew --no-daemon :app:check
    ./gradlew --no-daemon :app:testDebugUnitTest
    ./gradlew --no-daemon :app:assembleDebug

See docs/PROJECT_PLAN.md and ROADMAP.md for milestone acceptance status.

## 5. Optional alternate-model research status

The configured Qwen3.5 0.8B LiteRT model is not an adult-roleplay fine-tune or explicitly uncensored model. An adult-roleplay LoRA published for Qwen3.5 4B requires its matching 4B base model and is not interchangeable with Aura's 0.8B `.litertlm` bundle.

LiteRT-LM 0.20.1 exposes conversation-level thinking and tool-calling configuration, but the current model bundle has not been verified as LoRA-enabled and no alternate adapter/base pair has been exported and tested in Aura's Android runtime. Do not download a `.gguf` or PEFT `.safetensors` adapter into the `.litertlm` model path; these are different model formats. Before offering an alternate model in Settings, verify the exact base/adapter pairing, export format, runtime compatibility, on-device memory, output quality, license and explicit age/content restrictions.
