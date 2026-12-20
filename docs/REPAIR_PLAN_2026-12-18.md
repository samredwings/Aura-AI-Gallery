# Aura AI Gallery — Full Reliability Repair Plan

**Document date:** 18 December 2026  
**Status:** 18 December baseline plan; execution ledger reconciled 20 December 2026  
**Repository:** `samredwings/Aura-AI-Gallery`  
**Baseline branch:** `main`  
**Baseline commit:** `fa002793c1fff6d28ce6720686a8a21b95a4ba24`  
**Baseline Android CI:** [Run #619](https://github.com/samredwings/Aura-AI-Gallery/actions/runs/49780487527) — passed for the exact baseline commit  
**Diagnostic evidence:** app diagnostic report generated 18 December 2026, app version 0.1.0-617, Android SDK 36, realme RMX5303

This document is the consolidated repair work order for the reliability, local-agent, media-analysis, model-management and performance issues observed during December 2026. The source/diagnostic baseline and initial findings below are historical to 18 December. The execution ledger at the end is reconciled through 20 December 2026; a listed repair is not complete until its tests, build, device checks and evidence are recorded.

---

## 1. Executive decision

**Keep LiteRT-LM as Aura's only supported local language-model runtime. Repair the integration. Do not replace the engine to work around defects in Aura's current adapter.**

The most consequential confirmed gap is in the agent runtime adapter:

- Aura pins LiteRT-LM 0.19.1.
- The pinned SDK exposes tool registration, structured tool calls, manual tool responses and LoRA configuration.
- Aura creates conversations without registered tools.
- Aura disables automatic tool execution, which is appropriate for Aura's explicit approval policy, but then the runtime wrapper returns only text and discards the structured tool-call field.
- The existing text parser is therefore asked to recover action intent from a plain string even when the runtime can return structured tool calls.

The repair is to make Aura use LiteRT-LM's **manual structured tool-call flow**, preserving Aura's current allowlist, durable action review, explicit user approval and safe execution rules.

The other urgent workstreams are:

1. Fix bitmap ownership so MediaPipe cannot recycle a bitmap still being used by ML Kit.
2. Make model loading/unloading follow one explicit lifecycle policy, while still respecting genuine Android memory pressure.
3. stop redundant re-imports of the same model and verify model identity/artifact metadata.
4. Make Recently Deleted semantics observable and testable against MediaStore, not just Room/UI state.
5. Improve handling of unreadable video metadata.
6. Replace tiny, inconclusive scroll measurements with repeatable physical-device benchmarks.
7. Make diagnostics explain why the model unloaded, why a tool call was rejected, and why media analysis skipped an item.

No new inference runtime, arbitrary model execution, generated-code execution, or automatic destructive action is introduced by this plan.

## 2. Repository and evidence baseline

### 2.1 Current source baseline

At the time this plan was written:

- GitHub main points to commit `fa002793c1fff6d28ce6720686a8a21b95a4ba24`.
- Android verification run #619 completed successfully for that exact commit.
- The current Gradle catalog pins LiteRT-LM 0.19.1.
- Custom local language-model import accepts .litertlm files only.
- The current app uses Qwen3 0.6B as its built-in local agent model.
- The current source has Room-backed chat history, durable pending-action review and a strict action allowlist.

The checked-in ROADMAP and some older handoff documents still refer to earlier source/CI checkpoints. Reconcile those claims against the current main SHA before treating old checkboxes or run numbers as current evidence.

### 2.2 Confirmed issues from source and diagnostics

| ID | Severity | Finding | Evidence and interpretation |
|---|---|---|---|
| AGENT-01 | P0 | Structured tool calls are discarded by Aura's runtime adapter. | AgentConversationRuntime currently extracts only Content.Text and returns String. ConversationConfig has no registered tools. LiteRT-LM 0.19.1 exposes ConversationConfig.tools, Message.toolCalls and manual ToolResponse messages. |
| AGENT-02 | P0 | Model unloading has several independent triggers. | LocalAgentViewModel handles ComponentCallbacks2 memory events and idle unloads. UI-hidden handling sets unloadAfterCurrentTurn, which schedules an accelerated unload after the active turn. Screen disposal/navigation also has an explicit unload path that must be traced before changing it. |
| MEDIA-01 | P0 | A recycled bitmap reaches ML Kit. | The 18 December report includes IllegalStateException: Can't call getPixels() on a recycled bitmap. The stack reaches ML Kit face conversion and OnDeviceMediaAnalyzer.analyze. This is consistent with shared bitmap ownership across processors. |
| MODEL-01 | P1 | The same custom model was imported three times. | The report records three import events with the same display name, byte count and SHA-256. AgentModelManager writes to one fixed custom-model destination, so the log does not prove three retained physical copies; it does prove redundant imports were performed. |
| MODEL-02 | P1 | The importer identifies a custom model mainly by extension and self-computed hash. | A .litertlm extension and a locally calculated hash do not prove model identity, source revision, license, function-calling capability or compatibility with Aura's agent protocol. |
| MEDIA-02 | P1 | Some video duration reads fail. | The diagnostic records IOException: The video duration could not be read from OnDeviceMediaAnalyzer.readVideoFrames. The current pipeline skips an unavailable/unreadable item, but the reason and fallback behavior need stronger classification. |
| GALLERY-01 | P1 | Recently Deleted behavior is not yet verified end-to-end against MediaStore state. | A user-observed item appears in Aura's Recycle Bin while the underlying file appears unchanged. Android MediaStore trash normally marks an item as trashed rather than physically moving its path; the app must prove IS_TRASHED state and consistent UI/query behavior. |
| PERF-01 | P1 | Scroll-jank data is too small to support a performance conclusion. | The 18 December report has scroll samples of only 3–13 frames per sample. These values are diagnostic hints, not a representative benchmark. |
| PERF-02 | P1 | Memory readings vary substantially. | One refresh snapshot reached approximately 158 MB and later snapshots fell substantially. This does not establish a memory leak. Java heap alone also does not represent native, graphics and bitmap memory. |
| DIAG-01 | P1 | Diagnostics cannot currently distinguish every unload cause. | The report contains app-owned logs only; Android system logs and other apps are not included. Aura should log its own lifecycle callback level, unload reason, generation state and model-session state. |
| DOC-01 | P1 | Project status documents refer to different source checkpoints. | ROADMAP and the build guide include historical main/CI references. This plan pins the repair baseline to the exact main SHA and exact passing CI run above. |

### 2.3 What is not yet proven

Do not turn these into asserted root causes without a targeted reproduction:

- A permanent memory leak. The available heap readings fluctuate and later fall.
- Android force-killing Aura as the cause of every model unload. App-owned logging does not yet correlate every unload with a recorded trim-memory callback.
- Three separate retained model files. The importer uses one fixed destination; repeated imports can overwrite that file.
- Physical file movement as the required trash behavior. MediaStore trash is a state/visibility operation and does not require changing the underlying storage path.
- A corrupt BI-1s artifact solely from a display name, byte count or locally calculated checksum. Verify the exact upstream revision and manifest before making that judgment.
- General inability of LiteRT-LM to call tools. The pinned 0.19.1 SDK exposes a native tool-call API. Model capability and Aura integration are separate questions.

## 3. Architecture rules that must remain true

1. **LiteRT-LM remains the only supported local LLM runtime in Aura.** Imported LLM files remain .litertlm. GGUF, GGML, raw TFLite and ONNX are not silently accepted as chat models.
2. Keep the runtime integration behind the existing AgentConversationRuntime seam. UI and domain code must not depend directly on JNI classes.
3. Use native structured tool calls when the selected model/runtime supports them. Keep the text-format parser only as an explicitly declared compatibility path, not as an assumed universal protocol.
4. Keep automatic tool execution disabled for Aura's user-facing agent. The model may propose; Aura validates; the user approves; Aura executes.
5. Never run model-generated Kotlin, Java, shell commands, scripts, downloaded code or unknown tool names.
6. Keep tool names and argument schemas app-owned. Treat model output, imported skills, media metadata and tool results as untrusted input.
7. Persist pending action proposals and execution state durably. Never replay an action automatically after process restart.
8. Preserve source media. Editing, restore and export create distinct derivatives. Destructive operations require an explicit review and Android system approval where required.
9. Local/offline operations must not silently fall back to remote processing. Remote media transfer remains explicit, visible and request-scoped.
10. Do not introduce LLMCompiler-style parallel execution until single-call and sequential tool execution are proven correct. Parallel execution comes later and only for independent, idempotent operations.

## 4. Repair waves and implementation order

The work is deliberately ordered to reduce the chance that a repair hides another defect. Each wave ends with tests and a commit before the next begins. No new branch should be created for individual commits; changes go directly to main under the repository's agreed workflow.

### Wave 0 — Establish a reliable baseline and freeze the repair scope

**Priority:** P0  
**Purpose:** ensure every later result can be compared with a known source and build.

Tasks:
- Reconcile ROADMAP, LOCAL_AGENT, ANDROID_AI_RUNTIME_ARCHITECTURE, DIAGNOSTICS and build-completion documentation with main commit fa002793.
- Record the exact Gradle/JDK/SDK versions, Room schema version, LiteRT-LM version, built-in model ID and model import contract.
- Run the current Android workflow locally/CI-equivalent and preserve the exact result. Current main's run #619 is the starting evidence; every repair commit must receive its own matching CI result.
- Inventory current agent, recognition, MediaStore, import, lifecycle and performance tests before adding new tests.
- Add a repair checklist with one issue ID per test group. Do not mark an item done because the code compiles.

Exit criteria:
- Repository documentation identifies one current source SHA.
- Existing tests pass before changes begin.
- Current baseline build can be reproduced.
- The issue list and evidence links are committed.

### Wave 1 — Fix media bitmap ownership and video metadata handling

**Priority:** P0  
**Primary files:** OnDeviceMediaAnalyzer, RoomMediaRecognitionRepository and their tests.

#### 1A. Bitmap ownership

Tasks:
- Trace every bitmap created, transformed, wrapped in MPImage and passed to ML Kit.
- Establish one owner for every bitmap and document whether each consumer borrows or owns it.
- Give MediaPipe an independent ARGB_8888 copy when its MPImage lifecycle can recycle the backing bitmap.
- Keep the bitmap passed to ML Kit alive until the ML Kit task has completed.
- Release each bitmap exactly once, including exceptions and cancellation.
- Do not share a mutable/recyclable bitmap between concurrent consumers unless ownership is explicitly reference-counted.
- Add tests that close the MediaPipe image before the ML Kit analysis completes and prove the ML Kit input remains readable.

Required tests:
- Original bitmap remains unrecycled after closing the MediaPipe-owned copy.
- ML Kit can read pixels after MediaPipe cleanup.
- The MediaPipe copy is eventually released on success, failure and cancellation.
- Concurrent face/scene analysis cannot recycle the other's input.
- Repeated analysis does not retain copies indefinitely.

#### 1B. Video metadata fallback

Tasks:
- Classify missing duration, unsupported codec/container, inaccessible URI, zero-frame video and corrupt stream as distinct skip/failure reasons.
- Read metadata defensively and attempt a bounded frame-extraction fallback when duration metadata is unavailable but frame retrieval remains possible.
- Enforce existing file-size, duration and frame-count limits even when metadata is missing.
- Always release MediaMetadataRetriever and frame resources in finally blocks.
- Keep one unreadable item from aborting the full library analysis.
- Add structured counters for processed, already-analyzed, skipped-by-policy, unreadable and failed items. Avoid repeated full stack traces for expected skips.

Required tests:
- Valid MP4, rotation-tagged MP4, zero-duration metadata, inaccessible content URI, corrupt file, no-frame video and cancellation.
- Every path closes retrievers/bitmaps.
- One bad video does not prevent later items from being processed.

Exit criteria:
- The recycled-bitmap exception is absent in a repeated real-device recognition pass.
- All expected skip reasons are visible and distinguishable.
- No regression in scene/face persistence or resume behavior.

### Wave 2 — Repair the native LiteRT-LM tool-calling pipeline

**Priority:** P0; main functional blocker for Aura Agent  
**Primary files:** AgentConversationRuntime, AgentConversationOrchestrator, LocalAgentViewModel, AgentResponseParser, tool registry, pending-action use cases and tests.

#### 2A. Preserve structured responses

Replace the String-only runtime result with a typed turn result that can preserve:
- text content;
- structured tool calls (name and typed/JSON arguments);
- model channels if present;
- completion/error state;
- model/runtime diagnostics needed for the turn.

The streaming path must preserve final structured tool calls as well as text deltas. It must not render unvalidated tool arguments as user-visible assistant prose.

#### 2B. Register Aura tools with LiteRT-LM

- Build an app-owned registry of approved Aura tools and JSON schemas.
- Register the supported tools through LiteRT-LM 0.19.1 ToolProvider/ToolSet or OpenApiTool support.
- Keep tool names, descriptions, required parameters, types and limits in one source of truth.
- Do not register a tool that the current device/app state cannot execute.
- Do not expose raw storage paths, content URIs, credentials or arbitrary file access to the model.
- Use a reduced tool set for each request when a deterministic router can safely select a subset; never omit an always-needed safety or clarification tool.

#### 2C. Manual approval loop

Keep automaticToolCalling=false. Implement this sequence:

1. Send the user request with only the relevant registered tool schemas.
2. Receive a LiteRT-LM Message and inspect its structured toolCalls.
3. Validate each tool name against the current allowlist and each argument against the app-owned schema.
4. Reject unknown names, missing required arguments, invalid enum values, out-of-range values and oversized payloads.
5. Persist valid proposals into the existing durable pending-action store.
6. Present the exact action and arguments to the user for approval.
7. Execute only after explicit approval. Discard means no execution.
8. Feed the approved tool result back to LiteRT-LM using the v0.19.1 manual tool-response message format.
9. Ask the model for the user-facing completion response.
10. Persist the result and final assistant response. Keep an execution ID/idempotency key to prevent double execution.

For multi-call responses, validate the entire batch before showing it. If one call is unsafe or invalid, do not partially execute the batch without an explicit, visible policy decision.

#### 2D. Keep a controlled text fallback

Some LiteRT-LM models may produce textual structured output rather than native Message.toolCalls. Keep the existing parser only as a declared fallback protocol:
- the selected model's compatibility record must declare which protocol is supported;
- parse complete responses, not half-formed streaming fragments;
- validate against the same registry and policy as native calls;
- never assume that valid JSON implies valid tool intent;
- failed parsing must yield a clear non-action response, not a silent no-op.

#### 2E. ReAct loop and error behavior

- Implement one tool-result continuation first.
- Add a small bounded turn/action limit and explicit cycle detection.
- Add timeouts and cancellation for every tool.
- Sanitize/bound tool results before returning them to the model.
- Retry only recoverable model/runtime failures. Never retry an action whose side effect may already have happened unless it is proven idempotent.
- Use deterministic local routing for simple, high-confidence app navigation commands where it already exists.
- Preserve user approval and existing web-search privacy checks.

Required tests:
- normal chat response with zero tools;
- one native tool call;
- two tool calls in one response;
- one tool call followed by a tool response and final answer;
- model asks for a clarification instead of calling a tool;
- unknown tool name;
- malformed/missing/extra arguments;
- tool throws or times out;
- user approves, discards or cancels;
- process death before approval and after approval;
- double tap / duplicate callback / repeated delivery;
- streaming text plus structured tool call;
- untrusted media metadata or skill text attempts to inject a tool.

Exit criteria:
- A compatible model can propose a real Aura action.
- The structured call is not lost.
- No action executes before approval.
- The executed result returns to the model.
- Aura gives a truthful completion/error response.
- No arbitrary tool or code can execute.

### Wave 3 — Model identity, import integrity and capability qualification

**Priority:** P1  
**Primary files:** AgentModelManager, AgentModelCatalog, device compatibility policy, importer UI and model tests.

Tasks:
- Add a model manifest to each known model selection: repository ID, immutable revision, artifact filename, byte size, expected SHA-256, license identifier, runtime, model family, context limit, supported input modes and tool-call protocol.
- Distinguish self-computed import checksum from an upstream publisher checksum. A local hash proves file consistency after copy; it does not prove publisher identity.
- On import, compute size/hash while copying, compare any available trusted manifest checksum, and store the verified metadata.
- If the same SHA-256 is already selected/imported, show “Already imported” and offer Load/Select rather than copying the same file again.
- Preserve the existing atomic temporary-file replacement and failure cleanup.
- Add clear states: imported, integrity verified, runtime loadable, text smoke-test passed, tool-call test passed, vision test passed (where applicable).
- Do not label a model “agent ready” merely because Engine.initialize succeeds.
- Verify the exact BI-1s repository revision and file manifest against the diagnostic import. Record both source checksum and imported checksum; do not infer corruption from a name or approximate file size.
- Keep .litertlm as the only import format supported by this runtime.
- If an external LoRA adapter is required, either merge/export it into a single validated .litertlm artifact or define a versioned model bundle manifest with explicit base/adapter pairing. Never accept a loose adapter without checking compatibility with the pinned LiteRT-LM runtime.

Model evaluation:
- Use FunctionGemma Mobile Actions only as an integration/benchmark candidate, not as a drop-in Aura agent. Its training domain differs from Aura's gallery tools.
- Prepare an Aura-specific evaluation set from the actual Aura tool catalog.
- Measure tool selection, argument exactness, no-tool responses, clarification behavior, multi-step success, ordinary-chat quality and refusal behavior.
- Evaluate base model, prompt-only configuration and any fine-tuned/LoRA export separately.
- Export a pinned LiteRT-LM artifact and run the same tests against the Android Kotlin runtime used by Aura.
- Keep the model chat UX truthful about unsupported capabilities and context limits.

Required tests:
- same checksum import is deduplicated;
- bad upstream checksum is rejected;
- interrupted/short copy leaves no selected partial model;
- unknown repository or license metadata is not marked verified;
- model loads and completes a smoke test;
- tool capability is recorded only after actual tool tests pass;
- device compatibility rejection remains correct.

Exit criteria:
- One import creates one retained custom artifact.
- The displayed model identity matches the verified manifest.
- Tool capability is evidenced by tests, not guessed from model tags.
- BI-1s and future models have honest capability/readiness labels.

### Wave 4 — Model lifecycle, retention and memory pressure

**Priority:** P0  
**Primary files:** LocalAgentViewModel, AgentPreferencesStore, AgentConversationGateway, LocalAgentScreen navigation/host wiring and lifecycle tests.

Tasks:
- Trace every path that calls requestModelUnload: idle timer, screen disposal, explicit navigation exit, ComponentCallbacks2.onTrimMemory, onLowMemory, model replacement, runtime error and ViewModel clear.
- Give every unload a structured reason code and log the current model, model state, generation state, app foreground/background state, trim-memory level and configured idle timeout.
- Separate ordinary UI-hidden/background transitions from critical memory-pressure events. The configured 0/30/90/300-second retention applies to ordinary idle retention; severe OS pressure may override it.
- Remove accidental fast-unload behavior caused by unloadAfterCurrentTurn being set for ordinary background transitions unless the selected policy explicitly requires it.
- Ensure Compose disposal/navigation does not accidentally close a session still owned by the active Agent ViewModel.
- Guarantee one in-flight initialization/load/unload operation. Prevent two simultaneous imports, loads or closes from racing.
- On model switching, cancel the active generation safely, await session cleanup, then load the next model.
- On process death, restore UI state and mark the model unloaded; never claim a native session survived process death.
- Display a reason such as “Unloaded after 5 minutes idle” or “Android memory pressure” rather than the generic “Unloaded”.
- Never promise that Android will keep a large model resident. Retention is best effort and OS memory pressure always has final authority.
- Do not add a permanent foreground service just to keep the model loaded without a separate Android policy, battery and user-visible notification review.

Required tests:
- each supported idle timeout;
- change timeout while loaded;
- foreground idle versus app background;
- UI-hidden callback at each relevant trim level;
- critical memory pressure during idle and generation;
- screen composition disposal/navigation;
- model switch during generation;
- repeated load/unload calls;
- process recreation;
- active generation cancellation and native resource cleanup.

Exit criteria:
- Every unload has a recorded cause.
- A configured five-minute idle setting is not silently replaced with a 500 ms timer by an ordinary lifecycle transition.
- Critical memory pressure can still release the model safely.
- No leaked/double-closed native sessions or false “ready” UI state.

### Wave 5 — Recently Deleted / MediaStore state reconciliation

**Priority:** P1  
**Primary files:** MediaStoreDataSource, trash/restore use cases, recently-deleted repository/query, Room reconciliation and instrumentation tests.

Tasks:
- Define the data contract for an item in Recently Deleted: MediaStore URI, MediaStore trash flag/state, Room metadata, original URI, trashed timestamp and restore eligibility.
- Trace the current trash operation to confirm whether it invokes the Android MediaStore trash request and handles the user's system approval result.
- On API levels that support MediaStore trash, verify the resulting item has IS_TRASHED set after approval. Do not assume that a changed file path is required; MediaStore may retain the same underlying path while changing its visibility/state.
- Ensure normal gallery queries exclude trashed items and Recently Deleted queries include the trashed items.
- Restore must clear the MediaStore trash state and refresh the Room/UI index.
- Permanent deletion remains a separate, explicit system-approved operation. Do not add permanent deletion to the Agent tool catalog.
- Reconcile partial approval, denial, missing URI, revoked media permission, external deletion and process death during the request.
- Prevent a Room-only tombstone from being presented as a successful OS-level trash operation.
- Show a clear status if an operation is pending system approval or only locally hidden.

Required tests:
- successful trash, denied trash and partial selection;
- normal-library query versus Recently Deleted query;
- restore success and restore after process recreation;
- already-trashed and externally deleted items;
- permissions revoked between selection and request;
- API-level policy paths for legacy and modern Android versions;
- original URI and file bytes remain intact for reversible trash.

Implementation progress (2026-12-19):
- API 30+ shared MediaStore items now use `MediaStore.createTrashRequest` and `StartIntentSenderForResult`; Room is updated only after Android returns approval. Restore uses the same system approval path with `isTrashed = false`.
- Android versions below API 30 and non-MediaStore/Photo Picker URIs use explicitly labelled Aura-only recovery. Recently Deleted shows whether each row is Android system trash or Aura-only; it no longer implies that Aura-only items have been moved into the device trash.
- MediaStore scans request `QUERY_ARG_MATCH_TRASHED = MATCH_INCLUDE` and read `IS_TRASHED`, allowing the Room refresh to reconcile external trash/restore state rather than losing system-trashed rows.
- Room schema v18 stores Aura-owned and nullable system-owned trash state separately. Migration 17→18 maps existing `isTrashed` rows to Aura-only recovery and preserves their timestamps.
- Unit coverage added for API eligibility, legacy query policy, Aura/system state merge and de-duplication. A v17→v18 migration instrumentation test is added. Local emulator execution is unavailable in this workspace; API 34/36 migration CI and real Android consent-dialog behavior remain verification gates.
- The implementation does not permanently delete media. Denied/cancelled Android approval leaves system-managed items in the main library or Recently Deleted, as appropriate. Process recreation is reconciled from MediaStore on the next refresh; interactive process-death behavior still requires device acceptance.

Exit criteria:
- Aura UI state matches MediaStore state.
- A trashed item disappears from the normal library and appears in Recently Deleted.
- Restore returns it to the normal library.
- No permanent deletion occurs without explicit system approval.

### Wave 6 — Gallery performance and memory stabilization

**Priority:** P1  
**Primary files:** gallery paging/refresh, thumbnail loading, Compose item rendering, MediaStoreDataSource, bitmap cache and benchmark instrumentation.

Known baseline:
- Cold-start-to-first-gallery-content was approximately 3.7–5.8 seconds in the 18 December report.
- Initial MediaStore scan samples were approximately 2.5–2.6 seconds.
- Incremental refresh ranged from sub-second to around 2.4 seconds in the same session.
- Scroll samples were too short (3–13 frames) to be valid acceptance evidence.
- Heap snapshots varied; there is no confirmed leak finding yet.

Tasks:
- Separate cold-start UI readiness from completion of the full MediaStore scan.
- Keep thumbnail decode and media analysis off the main thread; enforce decode-size bounds.
- Review stable keys, item recomposition, image request cancellation, cache sizing and grid virtualization.
- Avoid duplicate refresh work and preserve the existing queued-refresh behavior.
- Add trace sections for query, Room reconciliation, thumbnail decode, image request, Compose frame and analysis work.
- Capture Java heap, native heap, bitmap bytes, PSS/RSS and cache sizes before/after repeatable workflows.
- Run the existing 1,000-item benchmark on physical hardware. Use at least three warmed passes, report median/p95/p99 and record device/build/thermal conditions.
- Use the existing project frame objective as the target: at least 95% of measured scroll frames within 16 ms, with no OOM or sustained UI stall.
- Do not tune from a 3-frame or 5-frame sample. Increase the measured interval and preserve the raw benchmark artifact.

Required tests:
- 1,000+ item grid and 4,000+ item real-library scenario;
- repeated fast scroll, fling, reverse direction and open/close viewer;
- repeated refresh while a scan is active;
- low-memory cache trim;
- media permission revoke/re-grant;
- memory after multiple scan/scroll cycles and eventual collection.

Exit criteria:
- Physical-device benchmark meets the frame target on the designated baseline device.
- No sustained memory growth after repeated identical workloads.
- Cold-start and refresh metrics are reproducible and separated by stage.

### Wave 7 — Diagnostics and operational observability

**Priority:** P1  
**Primary files:** diagnostics logger, event taxonomy, export report, agent/model and recognition instrumentation.

Tasks:
- Add a structured event taxonomy for model import, integrity verification, load start/success/failure, tool call received/validated/rejected, approval, execution, tool result, model unload, memory trim, media analysis skip/failure, trash/restore and performance milestones.
- Include correlation IDs for one Agent turn, one model load and one media-analysis batch.
- Log unload reason code and trim-memory level. App-owned callback logs are the source of truth for the causes Aura itself observes.
- Record counts and durations rather than logging full prompts, model arguments containing private data, file names, image/video content, raw content URIs, credentials or token values.
- Record device/build/model/runtime identity and available memory class. Avoid recording sensitive user data.
- Show repeated/expected skips as summarized counts and sample reason codes, not unlimited stack-trace spam.
- Update diagnostic export docs to explain that the report contains app-owned logs and does not include full Android system logs.
- Add a diagnostic self-check so every major failure category has a stable error code and user-safe recovery hint.

Required tests:
- secret/URI/file-name redaction;
- large log rotation;
- export after a model crash/unload;
- event order/correlation for import → load → tool request → approval → execution → response;
- report includes lifecycle trim level and actual unload reason;
- report excludes prompt bodies, API keys and media contents.

Exit criteria:
- The next diagnostic report can distinguish an idle timeout from Android memory pressure, navigation disposal, model switch and runtime failure.
- No private media or credential data is emitted by the new telemetry.

### Wave 8 — Release acceptance and documentation closure

**Priority:** P0 release gate  
**Purpose:** make sure repairs work together, not only in isolation.

Tasks:
- Run unit tests, Android instrumentation, lint, Room migration/schema checks, debug/release assembly and the exact GitHub Android workflow.
- Validate on the realme RMX5303 / Android 16 / SDK 36 baseline used by the diagnostic report.
- Add a second supported Android device with a different memory/SoC profile for model loading and gallery performance.
- Perform the complete user journey: import once → verify identity → load → chat → request an action → inspect → approve → execute → receive result → background/resume → idle unload → reload.
- Perform the full media journey: scan → recognize → scroll → trash → confirm MediaStore state → restore → edit/export derivative → verify original remains unchanged.
- Capture before/after diagnostic reports and benchmark artifacts.
- Update ROADMAP, LOCAL_AGENT, ANDROID_AI_RUNTIME_ARCHITECTURE, DIAGNOSTICS and build-completion docs with the exact tested commit and evidence. Historical audit snapshots should remain historical; do not rewrite them as current results.
- Publish a release candidate only after the release gates below pass.

## 5. Cross-cutting test strategy

Every repair is test-first and follows red → green → refactor.

| Layer | Required coverage |
|---|---|
| Pure JVM | Ownership policies, model identity rules, tool schema validation, parser behavior, lifecycle policy, trash reconciliation policy, error classification |
| Runtime adapter tests | Typed LiteRT-LM messages, text plus tool calls, multiple tool calls, tool-response round trip, cancellation and cleanup |
| Room tests | Durable pending actions, idempotent execution state, media-version integrity, trash metadata reconciliation, migrations |
| Android instrumentation | MediaStore trash/restore, URI permission changes, bitmap/retriever lifecycle, model import/storage, Compose screen disposal |
| Physical device | Model load/unload, actual inference, action approval, thermal/memory behavior, large-library scroll and real media analysis |
| CI | Exact-SHA Android build, unit/instrumentation matrix, lint, schema guard and APK artifact verification |

Do not use mocks as the only evidence for JNI, MediaStore, bitmap recycling, native model memory or physical-device frame timing.

## 6. Global release gates

A release candidate is **NO-GO** until all P0 items pass and all P1 user-visible incidents have either been fixed or explicitly accepted with documented limitations.

### Agent
- A real LiteRT-LM model can produce a structured Aura tool proposal.
- Aura preserves it, validates it and asks for approval.
- Approval triggers exactly one execution.
- Tool result is returned to the model and a final truthful response is shown.
- Unknown tools and invalid arguments never execute.
- Normal chat continues to work without a tool call.

### Model management
- Re-importing the identical artifact is idempotent.
- Hash, byte count, source revision and license metadata are visible/recorded.
- Load readiness is not confused with tool-call capability.
- A model that fails initialization or capability tests is marked unavailable for that capability.

### Lifecycle and memory
- The selected idle timeout is honored during ordinary idle retention.
- OS memory pressure may override retention and is clearly reported.
- Every unload has a reason.
- No stale “loaded” or “ready” state remains after native session cleanup.

### Media
- The recycled-bitmap failure is not reproduced.
- Unreadable video metadata is handled safely and observably.
- Trash/restore UI and MediaStore state agree.
- Original media bytes remain unchanged after edit/export/restore workflows.

### Performance
- Physical-device 1,000+ item scroll meets the existing 95% within-16-ms target over at least three warmed passes.
- Memory measurements include more than Java heap and show no sustained growth under repeated workflows.

### Build and documentation
- The exact release SHA has a passing Android workflow.
- Room schema/migrations, debug/release builds and lint pass.
- User-facing documentation reflects the tested source SHA and limitations.
- No unresolved release-blocking crash or silent data-loss path remains.

## 7. Delivery discipline

For each wave:
1. Re-read the current main SHA and affected source/tests.
2. Write failing regression tests first.
3. Implement the smallest deep module behind the existing testable seam.
4. Run focused tests, then the relevant full test/build gates.
5. Inspect the diff and diagnostics for regressions.
6. Commit to main and push.
7. Verify GitHub Actions against that exact commit.
8. Update this plan with commit SHA, test result, physical-device evidence and any remaining limitation.
9. Do not begin the next dependent wave until the current wave's exit criteria are met.

Do not create a new branch for every commit. Do not claim a fix is complete because a document was updated or a patch was committed. A fix is complete only when its acceptance evidence exists.

## 8. Upstream references and reuse policy

The following projects were reviewed as design references, not as drop-in dependencies:

- [LiteRT-LM v0.19.1 Config.kt](https://github.com/google-ai-edge/LiteRT-LM/blob/v0.19.1/kotlin/java/com/google/ai/edge/litertlm/Config.kt) — ConversationConfig tools, manual tool calling and LoRA configuration.
- [LiteRT-LM v0.19.1 Message.kt](https://github.com/google-ai-edge/LiteRT-LM/blob/v0.19.1/kotlin/java/com/google/ai/edge/litertlm/Message.kt) — Message.toolCalls and ToolResponse.
- [LiteRT-LM v0.19.1 Conversation.kt](https://github.com/google-ai-edge/LiteRT-LM/blob/v0.19.1/kotlin/java/com/google/ai/edge/litertlm/Conversation.kt) — manual structured tool-call handling.
- [JohannLai/openai-function-calling-tools](https://github.com/JohannLai/openai-function-calling-tools) — tool registry/schema and call-result loop concepts; MIT, but Node/OpenAI implementation is not an Android adapter.
- [SqueezeAILab/LLMCompiler](https://github.com/SqueezeAILab/LLMCompiler) — dependency-aware parallel planning; MIT. Defer parallel scheduling until sequential action execution is reliable.
- [funnycups/Toolify](https://github.com/funnycups/Toolify) — robust incremental parsing/error-retry concepts. GPL-3.0-or-later; do not copy implementation code into Aura without a separate licensing review.
- [pguso/ai-agents-from-scratch](https://github.com/pguso/ai-agents-from-scratch) — ReAct, simple-agent, error handling and embedding-based tool-routing concepts; its runtime examples use node-llama-cpp and GGUF and are not directly reusable in Aura's LiteRT-LM implementation.
- [FunctionGemma model card](https://huggingface.co/google/functiongemma-270m-it) — model-specific fine-tuning guidance; a model candidate must be fine-tuned/evaluated on Aura's own tools before it is treated as an Aura-ready agent.

## 9. Status ledger

Status snapshot: 20 December 2026. Waves 1–5 are source-implemented as described below; this session added the cross-audit fixes recorded in the new rows. The exact code checkpoint at the time of this reconciliation is `73fd446e8c47b9b662bbeb96d7aec14435b26fce`; Android verification run [#674](https://github.com/samredwings/Aura-AI-Gallery/actions/runs/50616139941) was pending for that exact SHA.

| Issue / wave | Current status (2026-12-20) |
|---|---|
| Baseline pinning and documentation reconciliation | In progress — Wave 0 historical archive moves are already present; this update reconciles README, ROADMAP, changelog, implementation status, project/repair plans and feature guides. |
| MEDIA-01 bitmap ownership | Implemented in source — explicit bitmap ownership and focused regression tests; device/library stress acceptance remains open. |
| MEDIA-02 video metadata fallback | Implemented in source — MediaStore → MediaMetadataRetriever → MediaExtractor duration fallback; PiP ffprobe also reads display-matrix and legacy rotation metadata, with an FFmpeg 8 integration fixture. |
| AGENT-01 native structured tool-call pipeline | Implemented in source — native tool schemas, allowlist/argument bounds and native ToolResponse delivery. Approval preserves the pending native session across review; dismissal closes and rebuilds the unresolved session from persisted chat history. Regression tests added; compatible physical-device model/tool smoke test remains open. |
| MODEL-01 import deduplication | Implemented in source — same-content imports compare incoming SHA-256 with stored identity and actual installed file hash; duplicate copies are discarded without replacing the installed model. |
| MODEL-02 model manifest/capability qualification | Implemented in source — manifest records source/installed filename, size, SHA-256, import timestamp and LiteRT-LM version. Tool-calling capability remains UNVERIFIED until an Aura device/model probe passes. |
| AGENT-02 lifecycle/retention | Implemented in source — unload causes are explicit/reason-coded; idle preference applies only to ordinary idle cleanup; background/memory-pressure overrides are logged and covered by policy tests. Physical-device lifecycle acceptance remains open. |
| GALLERY-01 MediaStore trash/restore verification | Implemented in source — API 30+ trash/restore uses Android user approval; legacy/Picker items are Aura-only; Room v18 separates state. API 34/36 CI, interactive consent, process recreation and physical-device acceptance remain open. |
| AUDIT-ONNX JNI/R8 | Implemented in source — keep rules cover JNI-resolved wrappers; release verification checks their descriptors in minified DEX. Device minified-session smoke test remains open. |
| AUDIT-ONNX telemetry | Implemented in source — provider removed from merged manifest and `ORT_DISABLE_TELEMETRY=1` is set before ORT initialization. Actual outbound traffic still requires a device network capture. |
| AUDIT-AI Erase state | Implemented in source — leaving the screen clears pending review/bitmap state; late cancellation does not restore stale errors. |
| AUDIT-MediaStore/export policy | Implemented in source — API 26–28 READ/WRITE request policy added. Synchronous OperationJobStore commit/check replaced with apply(). |
| AUDIT-Colab contracts | Implemented in source — PiP rotation metadata/fixture, 192 MiB multipart cap, fail-closed audio mux contract and mask-cropped inpainting with lossless PNG/40 MiB rejection. Python security/video/speed/inpaint suites are part of Android and release CI. |
| PERF-01 / PERF-02 performance and memory validation | Partially implemented — repeatable benchmark infrastructure remains; memory snapshots now include Java heap, native heap and total/Dalvik/native/graphics PSS, with Android low-RAM and memory-class profile. Representative physical-device runs and percentile/frame gates remain open. |
| DIAG-01 diagnostic observability | Partially implemented — unload reason codes, lifecycle events and richer memory snapshots are logged. Device/system log correlation and full diagnostic taxonomy review remain open. |
| Release workflow controls | Implemented in source — explicit NDK/CMake pinning, Python media contract suites, minified ONNX/telemetry check and private 14-day R8 mapping artifact. Exact current CI and signed release acceptance remain separate gates. |
| Physical-device and release acceptance | Open — target-device Qwen/native-tool inference, API 33/34/36 interactive permissions, MediaStore flows, gallery scroll/memory/thermal benchmark, ONNX network capture, live Colab/Hugging Face requests and signed release need their own evidence. |

**Honest status:** source-level fixes and regression/CI contracts are implemented as identified above. This does not claim that physical-device, real-account provider, outbound network-capture or signed-store release acceptance has been performed. The AES-GCM backup heap concern and Hugging Face queue URL behavior remain unproven until their proposed device/live fixtures are run.
