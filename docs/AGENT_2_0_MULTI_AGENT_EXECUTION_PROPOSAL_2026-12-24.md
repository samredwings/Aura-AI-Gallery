# Aura AI Gallery — Agent 2.0 & Premium Upgrade Execution Proposal

**Date:** 24 December 2026  
**Target:** Android application, repository `samredwings/Aura-AI-Gallery`  
**Planning baseline:** `main` at `a77e1cadbeb325270f7ea1b79e92d309f5d4fc67`; application verification checkpoint `279c326cc26be91660c98c2781c697b60b45fc00`  
**Status:** Proposed architecture and roadmap; not a claim that the proposed work has been implemented.

**Current-main revalidation:** Rechecked against [main at df4eaec456bcf62c9b66edf00d8c1207e1ed7e7d](https://github.com/samredwings/Aura-AI-Gallery/commit/df4eaec456bcf62c9b66edf00d8c1207e1ed7e7d) on 24 December 2026. Section 21 supersedes conflicting earlier baseline statements and work items.

---

## 1. Executive decision

Evolve Aura from a gallery with an AI assistant into an **AI-native media workspace**. The user interacts with one Aura Agent. Internally, a central **Boss Agent** interprets the request, plans a task, obtains the required permissions and approvals, delegates work to specialist domains, monitors progress, validates results, and presents one consistent review-and-commit experience.

The initial system has six specialist domains:

1. Image Intelligence & Editing
2. Video Intelligence & Editing
3. People & Face Intelligence
4. Media Sequence & Storytelling
5. Provider & Connection Management
6. Gallery & Library Management

**Architecture decision:** keep one primary LiteRT-LM reasoning engine for the first release. Specialists are independently testable domain agents/adapters with explicit capabilities and bounded tools; they do not each need their own language model. Existing engines remain responsible for actual inference and media processing. Add specialist-specific models or runtimes only after a measurable device-quality benefit is demonstrated.

The program preserves the existing S0–S4 Premium Upgrade Blueprint. The Boss–Specialist architecture is an extension of its Agent-first S1 work and its provider, scheduler, performance and release work in S3/S4—not a replacement roadmap.

### Product principle

> One Boss Agent. Six specialist domains. One task pipeline. One approval and privacy boundary. One unified gallery experience.

## 2. Evidence baseline and current implementation

This proposal is grounded in the uploaded **Aura AI Gallery — Audit & Premium Upgrade Blueprint** (12 December 2026), the current `ROADMAP.md`, `docs/ANDROID_AI_RUNTIME_ARCHITECTURE.md`, and a read of the relevant current-main agent, task, provider and result-sanitization code.

### 2.1 Current-main checkpoint

- The latest repository `main` commit at planning time is `a77e1cad`, a documentation reconciliation commit dated 23 December 2026.
- Its parent application checkpoint is `279c326c`. The current roadmap records Android verification run #719 and supply-chain verification run #9 as passing on that exact application SHA.
- Current build baseline: Room v21, LiteRT-LM 0.20.1, Qwen3.5 0.8B, Android target SDK 36, JDK 21 in CI and Java 17 bytecode compatibility.
- These checks establish source/build/test evidence for the recorded SHA. They do not close physical-device, live-provider, labelled model-quality, permission-interaction, thermal/memory or signed Play-release gates.

References:
- [Latest main commit](https://github.com/samredwings/Aura-AI-Gallery/commit/a77e1cadbeb325270f7ea1b79e92d309f5d4fc67)
- [Verified application checkpoint](https://github.com/samredwings/Aura-AI-Gallery/commit/279c326cc26be91660c98c2781c697b60b45fc00)
- [Current implementation roadmap](../ROADMAP.md)
- [Android AI runtime architecture](ANDROID_AI_RUNTIME_ARCHITECTURE.md)

### 2.2 Existing foundations to preserve

| Area | Existing foundation | Decision |
|---|---|---|
| Local reasoning | Qwen3.5 0.8B through LiteRT-LM on CPU | Keep as the initial Boss reasoning engine |
| Function calling | 15 allowlisted Aura tools, native tool-call capture, automatic tool execution disabled | Extend schemas and routing without enabling autonomous native execution |
| Approval state | Pending agent proposals are persisted in Room and restored after process restart | Preserve explicit review and approval |
| Edit workflow | `AgentEditJobEntity` and `AgentEditJobRepository` | Keep edit-specific lineage; do not recreate the same table |
| Generic operation history | `OperationJobEntity`, `OperationJobDao` and `OperationJobStore` | Extend as the durable parent-operation record where appropriate |
| Image processing | ONNX Runtime + LaMa, tone editing, OCR suggestions, non-destructive MediaStore export | Keep existing processors and output rules |
| People recognition | ML Kit face detection, SFace/ONNX embeddings, reviewable person groups | Expose through a bounded People specialist |
| Scene/media understanding | Local scene features, AI Sets, video keyframe indexing and continuation-shot suggestions | Reuse; improve cross-modal sequencing in a later slice |
| Video | Existing Video Studio and Colab video-processing contracts | Preserve; only advertise verified operations |
| Providers | Colab bridge; Hugging Face Inference text-to-image; Fal image-to-video | Place behind a common capability and connection registry |
| Routing policy | `AiProviderRoutingRules`: Offline-only, Auto and Remote-only, with per-job remote consent | Integrate with real provider execution; do not replace the policy |
| CI and safety | Room migration tests, Roborazzi, instrumentation, strict dependency verification, SBOM/OSV/license tooling | Add pipeline contracts and end-to-end coverage to these gates |

### 2.3 Confirmed gaps and design constraints

1. **Structured tool-result integration defect — resolved in current main.** This was a valid finding at the original planning baseline. Current `AgentActionDispatcher` returns results through `AgentToolResultEnvelope.success/failure`; `AgentConversationOrchestrator` sanitizes results for both native `ToolResponse` and legacy continuation. `AgentActionDispatcherTest`, `AgentToolResultEnvelopeTest` and `AgentConversationOrchestratorTest` cover the structured arrays and response paths. Treat MA-00 as implemented in source; retain these as regression gates and verify them on the exact release SHA. Do not track this as an open implementation blocker.
2. **Insufficient integration-level tests.** Existing provider tests prove the allowed tool schemas and approval-required behavior. Sanitizer tests prove its own input validation. Add tests that run actual dispatcher results through the sanitizer and through both native ToolResponse and legacy continuation paths.
3. **No generic specialist task graph yet.** Pending actions and edit jobs are persisted. `OperationJobStore` persists generic operation history, but it currently marks unfinished operations interrupted on app startup rather than resuming a specialist DAG. There is no general parent/child specialist-step graph with dependency tracking and safe resumption.
4. **Provider routing is policy, not a complete registry.** `AiProviderRoutingRules` makes the local-first and per-job-consent decision. A registry still needs to expose configured capabilities, health, availability, operation limits and provider adapters to the scheduler.
5. **Current model/device gates are eligibility heuristics.** The Qwen and LaMa RAM/heap/ABI rules are conservative admission checks, not measured latency, thermal or sustained-memory guarantees.
6. **Runtime separation is intentional.** LiteRT-LM is for reasoning and tool planning, not image/video editing. ONNX/LaMa, MediaPipe, ML Kit, Colab and current cloud adapters have distinct roles. Do not standardize runtimes merely for visual architecture symmetry.

## 3. Product experience and success definition

A user should be able to say:

- “Find the photos and videos from last weekend.”
- “Group the shots with the same people.”
- “Put the best moments in chronological order.”
- “Make a short story from these clips and photos.”
- “Remove the object from this photo.”
- “Trim the video, add a speed ramp and prepare it for review.”
- “Check whether Colab or Hugging Face is connected.”
- “Find duplicate photos and show me what is safe to remove.”

Aura should respond with a clear plan, delegate to the right domains, show progress, and present a reviewable output. The user should not have to understand which runtime, model, provider or editor screen performed the task.

### User-visible flow

1. **Ask:** one conversation entry point with current selection and up to the supported attachment limit.
2. **Understand:** Boss identifies intent, media scope, constraints and whether one or several domains are required.
3. **Plan:** Aura presents a concise plan with operations, selected media, provider choice and expected outputs.
4. **Approve:** approval is required for mutations, external media transfer, irreversible or high-impact actions, and any operation requiring explicit user review. Remote consent is separate from action approval.
5. **Execute:** independent read-only or preparatory steps may run in parallel; dependent editing and commit steps run in order.
6. **Review:** show candidate matches, timeline/storyboard, before/after or video preview, warnings and provenance.
7. **Commit:** publish new derivatives or user-approved metadata changes. Originals remain immutable.
8. **Report:** return one consolidated summary with completed, skipped, failed and awaiting-review tasks.

Success means users can complete a cross-domain media task inside one Aura workflow without losing control of media, provider consent or save behavior.

## 4. Target architecture

```text
Compose Gallery / Agent Sheet
          |
          v
      Boss Agent
  intent • context • plan
  delegation • aggregation
          |
          v
   Policy & Approval Gate
  permissions • risk • consent
  capability • scope validation
          |
          v
  Task Graph + Resource Scheduler
  dependencies • concurrency
  persistence • retry • recovery
          |
          +--------------------+--------------------+
          |                    |                    |
          v                    v                    v
    Image Specialist     Video Specialist     People Specialist
          |                    |                    |
          +--------------------+--------------------+
          |                    |
          v                    v
  Sequence & Storytelling   Gallery & Library
          |                    |
          +---------+----------+
                    |
                    v
       Provider / Connection Manager
  capability registry • health • credentials
  Colab • Hugging Face • Fal • local adapters
                    |
                    v
       Existing engines and processors
  LiteRT-LM • ONNX/LaMa • ML Kit • MediaPipe
  SFace • Video Studio • Colab • verified APIs
                    |
                    v
       Result validation & provenance
                    |
                    v
           Review / Approval UI
                    |
                    v
     MediaStore derivative + Room history
                    |
                    v
             Boss final response
```

The diagram shows logical ownership, not six independent LLM processes. A specialist can be a deterministic use case, a task-specific pipeline, or a bounded agent that calls an existing processor. The Boss owns user intent and orchestration; it does not become a replacement for the domain processors.

### Layer responsibilities

- **Compose/UI:** captures request, selection, attachments, approvals, cancellation and review actions. It does not decide which model or provider is technically suitable.
- **Boss orchestrator:** turns requests into typed plans and delegates only through registered specialist capabilities.
- **Policy layer:** validates permissions, user intent, destructive-action rules, offline/remote preference, per-job consent and tool allowlists.
- **Task graph and scheduler:** persists parent/child work, respects dependencies, manages resources and coordinates retries/recovery.
- **Specialists:** implement bounded domain operations and return typed results.
- **Provider registry:** advertises only tested capabilities and tracks configuration and health.
- **Processors:** perform inference and editing; existing ONNX, MediaPipe, ML Kit, local and remote paths remain intact.
- **Result/commit layer:** validates outputs, enforces non-destructive export, updates version metadata and returns provenance.
- **Observability:** records state transitions, timing, model/provider identifiers and redacted error categories, never secrets or raw media.

## 5. Boss Agent specification

The Boss is the only agent the user needs to understand.

### Responsibilities

1. Interpret the user's request and resolve the relevant gallery context.
2. Decide whether the request is a simple tool call, one specialist task or a multi-specialist workflow.
3. Produce a typed plan and dependency graph.
4. Check every requested capability against the registry.
5. Apply the policy gate before scheduling any action.
6. Request user approval for writes, external uploads, sensitive identity operations or other gated actions.
7. Delegate work and monitor specialist progress.
8. Handle partial failure without hiding it; retry only when the operation is safe and idempotent.
9. Collect and validate specialist outputs.
10. Present one coherent review and final response.

### Boss must not

- execute arbitrary generated code, shell commands or unrestricted network requests;
- directly bypass the allowlisted tool catalog;
- grant itself media permissions or external-provider consent;
- treat a face cluster or visual similarity score as verified identity;
- publish, delete, overwrite or share media without the required approval;
- silently switch an offline job to a remote provider;
- claim an unsupported operation is available;
- accept a specialist's output without schema and source validation.

### Planning format

The Boss plan should be structured rather than free-form JSON embedded in a chat message. A plan includes:

- schema version and plan ID;
- user request/message reference;
- selected media references and required access scope;
- operation and specialist ID for each step;
- explicit dependencies;
- provider preference and consent requirement;
- risk category and required approval type;
- expected result type;
- cancellation and failure policy.

The displayed plan is a human-readable rendering of this structured object. A user approval must bind to the exact plan version being executed; changing the media, provider, operation or material parameters invalidates the prior approval.

## 6. Six specialist domains and task-level subagents

The six domains below are ownership boundaries, not six giant agents. Image and Video work must be delegated further to task-specific subagents such as inpainting/removal, restoration/enhancement, face masking and video lighting. The authoritative task-level roster and current implementation status are in [§22 — AI task sub-agent architecture](#22-ai-task-sub-agent-architecture).

### MA-01 — Image Intelligence & Editing Specialist

**Mission:** own the image task family and dispatch to narrow image subagents. It must not be a single monolithic image agent that chooses arbitrary processors.

Current task subagents/capabilities:
- Image Removal & Inpainting: reviewed manual masks, OCR-assisted text/watermark region suggestions and the existing LaMa ONNX path; optional Colab GPU route only after separate per-job consent.
- Basic Image Editing: deterministic tone edits, presets, freeform crop/rotation and non-destructive derivative/version export.
- Image Search & Context: metadata-based matching and permission-filtered media resolution; this does not yet mean semantic visual search.

Planned task subagents, gated by a real model/processor and quality tests:
- Image Restoration: repair old/damaged/blurred photos with a declared restoration model and verifiable output contract.
- Image Enhancement: denoise, sharpen, upscale or improve detail using separately evaluated operations; do not advertise still-image enhancement merely because Video Studio has enhancement operations.
- Face Masking: generate reviewable pixel masks for face/skin/subject-specific editing. Current face detection and face-embedding grouping do not themselves provide a precise segmentation mask.
- Background Removal and image-to-image variation, only after model/provider validation.

Boundaries:
- the specialist returns an edit plan; it cannot silently save over an original;
- remote image processing requires consent for that particular job;
- model output dimensions, MIME type, decoded size and URI ownership are validated before import;
- generated or edited files are new derivatives with source lineage.

### MA-02 — Video Intelligence & Editing Specialist

**Mission:** own video task planning and delegate to operation-specific video subagents rather than one unrestricted video worker.

Current task subagents/capabilities:
- Video Lighting & Color: the current `LIGHT_FIX` operation, with frame-consistent correction; document the current processor honestly (OpenCV correction, not a learned relighting model).
- Video Restore & Enhancement: the current `RESTORE`, `ENHANCE` and `UPSCALE` operation contracts, subject to the actual model/fallback selected by the bridge.
- Video Masked Text Editing: current `TEXT_REMOVE` and `TEXT_REPLACE` operations with a reviewed mask and frame tracking.
- Video Editing & Composition: current speed-ramp, soundtrack-replacement and picture-in-picture contracts where their preconditions are met.

Planned task subagents, gated by implementation and temporal-quality validation:
- Video Object Inpainting/Removal beyond the currently declared text-removal/replacement operations;
- Video Face Masking & Tracking for stable frame-to-frame masks;
- additional generative video editing or multi-clip composition only after verified provider and export contracts.

Boundaries:
- image capability does not imply video capability;
- a provider must declare a tested video operation and request/result schema before the UI exposes it;
- every remote upload requires per-job approval;
- validate codec, duration, dimensions, frame rate, audio behavior, output size and playback before publication;
- do not claim temporal consistency or generative video editing without a labelled quality test.

### MA-03 — People & Face Intelligence Specialist

**Mission:** manage local face observations and user-reviewed people groups.

Initial capabilities:
- schedule local face detection and embedding analysis;
- identify repeated-person candidates;
- search within accessible, indexed observations;
- present candidate groups with confidence and provenance;
- support user-reviewed rename, merge, split, remove and correction flows.

Boundaries:
- use the current ML Kit and SFace/ONNX pipeline;
- keep face analysis local by default;
- do not equate a face embedding with a person's verified identity;
- never auto-merge identity groups solely from model confidence;
- require explicit review for identity-affecting changes;
- keep biometric-like data out of prompts, provider logs and cloud requests unless a separately reviewed product decision authorizes it.

### MA-04 — Media Sequence & Storytelling Specialist

**Mission:** one cross-modal specialist for photo and video sequencing. Do not split this into separate photo-story and video-story agents.

Initial capabilities:
- group photos and videos by capture time, available scene features and visual similarity;
- use the existing photo continuation-shot suggestions and video keyframe/scene index;
- build a unified chronological event timeline;
- rank candidate highlights with transparent evidence;
- allow the user to reorder, include or exclude selected items;
- create storyboards, albums/AI Sets and export plans;
- generate titles or descriptive text through the Boss after the media sequence is reviewed.

Later capabilities:
- cross-clip scene continuity;
- narrative pacing suggestions and music/transition recommendations;
- automatic short-form assembly, only after a deterministic edit graph and export/preview pipeline are accepted.

Boundaries:
- this specialist proposes a sequence, it does not assert that similar photos or clips show the same event or person;
- media ordering must preserve original timestamps and source links;
- the user controls inclusion, order and final export;
- all video operations must preserve validated audio/video synchronization.

### MA-05 — Provider & Connection Management Specialist

**Mission:** maintain a unified view of providers, credentials, connection health, capabilities and job eligibility.

Initial providers:
- Colab bridge;
- Hugging Face Inference;
- Fal video workflow;
- on-device processors as local provider entries.

Responsibilities:
- connect/disconnect and validate provider configuration;
- test endpoint reachability and authentication without exposing credentials;
- report provider health, availability, supported capabilities and last successful check;
- detect expired/invalid credentials and give a guided reconnect action;
- track provider/model metadata and bounded upload/result constraints;
- enforce request-level remote consent and Offline-only routing;
- prevent a provider from advertising operations it has not passed contract tests for.

Boundaries:
- tokens stay in the existing encrypted credential storage;
- secrets never enter the LLM prompt, chat history, tool result or analytics;
- provider health is a deterministic service, not an LLM guess;
- no automatic upload or local-to-cloud fallback;
- no provider-specific SDK types leak into domain or Compose.

### MA-06 — Gallery & Library Management Specialist

**Mission:** make Aura's local library understandable and actionable.

Initial capabilities:
- search photos/videos by accessible metadata and approved local indexes;
- manage navigation, albums, favourites, AI Sets and Recently Deleted;
- refresh media index and report permission/access limitations;
- launch read-only duplicate scans and present review candidates;
- manage user-approved save/restore/organize operations.

Boundaries:
- permanent deletion is not exposed to the Boss or any specialist;
- trash and restore follow existing user-confirmation and system-permission requirements;
- candidate duplicates are never deleted automatically;
- all query results are restricted to currently accessible MediaStore/Photo Picker references.

## 7. Function-calling and delegation pipeline

This is the first engineering priority because every specialist depends on it.

### 7.1 End-to-end pipeline

1. **Capture context:** user message, selected photos/videos, attachment references, active album, current viewer/editor and permission state.
2. **Interpret request:** Boss classifies intent and selects candidate capabilities.
3. **Build typed plan:** generate a bounded plan with specialist IDs, tool names, arguments, dependencies and expected outputs.
4. **Validate plan:** enforce schemas, allowlists, argument limits, media ownership/access, supported operations and capability availability.
5. **Evaluate risk:** classify read-only, local mutation, remote transfer, identity-sensitive, destructive or share/export operations.
6. **Ask approval:** show the exact plan and require the correct approval/consent. User action approval and remote-media consent are separate grants.
7. **Persist acceptance:** create the parent operation and child step records transactionally before enqueueing work.
8. **Schedule:** run independent steps in parallel only within memory/provider/network limits; run dependent steps after prerequisite success.
9. **Execute specialist:** invoke a typed specialist interface and selected processor/provider.
10. **Validate output:** verify schema, URI, media type, dimensions/duration/size, lineage, provider and model information.
11. **Return tool result:** send sanitized structured results through LiteRT-LM native ToolResponse where applicable; keep the legacy continuation path on the same canonical result contract.
12. **Review:** render result/plan cards and let the user retry, discard, refine or commit.
13. **Commit:** publish a new MediaStore derivative or user-approved metadata change; reconcile Room version and operation history.
14. **Summarize:** Boss reports success, partial success, blocked steps and next review action.

### 7.2 Tool catalog

Keep the current 15 tools as the compatibility baseline. Extend by capability group, not by adding an unrestricted catch-all tool.

Each tool definition must specify:
- stable tool ID and schema version;
- owning specialist;
- operation/capability ID;
- required and optional arguments;
- maximum string/array/file/duration limits;
- permission and data scope;
- risk/approval category;
- whether remote consent is required;
- idempotency behavior;
- result schema and expected provenance.

The model can propose only a catalogued tool. The Android application remains the authority that validates and executes it.

### 7.3 Canonical result envelope

Adopt one canonical, versioned result contract for all tools and specialists. Suggested logical shape:

```json
{
  "schema_version": 1,
  "ok": true,
  "summary": "Found 3 matching photos.",
  "data": {
    "items": [
      {
        "uri": "content://...",
        "name": "Photo name",
        "type": "photo"
      }
    ]
  },
  "warnings": [],
  "provenance": {
    "specialist_id": "gallery.library",
    "provider_id": "android.media_store",
    "execution_kind": "on_device"
  }
}
```

Failure results should contain a bounded error code and safe user-facing message. Per-tool `data` schemas must be explicit. The sanitizer must reject unknown keys, unsafe URIs, oversized text/arrays, invalid media types, malformed timestamps and unexpected payload structures. Media names and metadata remain untrusted data, never model instructions.

Implementation detail:
- build typed Kotlin result objects in specialist adapters;
- serialize once at the boundary;
- sanitize the same canonical object for both native ToolResponse and legacy continuation;
- remove JSON-string nesting from the Compose dispatcher;
- move execution out of the large composable `when` block into an injectable dispatcher/registry.

### 7.4 Native tool-call lifecycle

Retain the current safe behavior:
- LiteRT-LM automatic tool calling stays disabled;
- the model proposes native tool calls;
- Aura parses and maps them to allowlisted pending actions;
- proposals are persisted and shown for review;
- only user-approved actions are dispatched;
- the tool result is matched to the correct pending call;
- dismissing unresolved native proposals closes and rebuilds the native conversation as currently designed.

Add:
- stable tool-call IDs and schema versions;
- exact result-to-call correlation;
- atomic transition from approved proposal to queued operation;
- dispatcher-to-sanitizer contract tests;
- explicit handling for unsupported model tool calls, malformed JSON, duplicate calls, timeouts and process death.

Do not enable automatic execution as a shortcut to the Boss architecture.

## 8. Task orchestration, persistence and recovery

### 8.1 Reuse current persistence instead of duplicating it

Current Room v21 already has three useful responsibilities:

- `AgentPendingActionEntity`: the proposal awaiting user approval;
- `AgentEditJobEntity`: edit-specific plan, source, review and committed-version lineage;
- `OperationJobEntity`: generic operation status, progress, source/output tracking and recovery metadata.

Keep those responsibilities distinct. Use `OperationJobEntity` as the top-level user-visible operation record and `AgentEditJobEntity` for edit-specific details. Do not create another generic job table that competes with them.

### 8.2 Proposed specialist-step persistence

Add a normalized child table such as `operation_job_steps` only after inspecting all current schemas and migration tests. The next Room version is **v22**; never replay historical v15 or other obsolete blueprint migrations.

Proposed fields:
- step ID and parent operation ID;
- stable step key and dependency IDs;
- specialist ID and capability ID;
- validated input/reference metadata;
- status, progress, attempt count and retry limit;
- idempotency key;
- provider ID, runtime and model revision;
- remote-consent requirement and approval timestamp;
- output references and bounded error category;
- created/updated/started/finished timestamps.

Do not store raw media bytes, provider secrets, unrestricted filesystem paths or duplicate full conversation history in the step table.

### 8.3 Parent/child lifecycle

Suggested parent states:

`CREATED → PLANNING → AWAITING_APPROVAL → QUEUED → RUNNING → AWAITING_REVIEW → COMMITTING → SUCCEEDED`

Additional terminal/holding states: `FAILED`, `CANCELLED`, `INTERRUPTED`, `BLOCKED`.

Suggested step states:
- `BLOCKED_BY_DEPENDENCY`
- `READY`
- `QUEUED`
- `RUNNING`
- `WAITING_FOR_PROVIDER`
- `WAITING_FOR_USER`
- `REVIEW_READY`
- `SUCCEEDED`
- `RETRYABLE_FAILURE`
- `FAILED`
- `CANCELLED`
- `INTERRUPTED`

Transitions must be validated and updated transactionally. A completed step is immutable except for an explicit correction or retry record. The scheduler must not infer success from a process return alone; it verifies the persisted output and result state.

### 8.4 Scheduling and process-death behavior

- Use WorkManager for durable, deferrable and long-running media operations; keep the UI lifecycle in ViewModel/Flow.
- Use unique work identifiers derived from the parent and step IDs.
- Persist the approved graph before enqueueing any worker.
- Keep workers idempotent and validate the idempotency key before creating/publishing output.
- On process death, inspect each step and its output state. Resume only operations proven safe to resume. Never replay a remote charge/upload or media mutation merely because its completion record is absent.
- Reconcile pending MediaStore rows using the existing output-publication safeguards.
- Cancellation must propagate to the worker, provider request where supported, native inference session and preview resources.
- Retry only transient, bounded failures; never retry invalid input, denied permission, missing consent or incompatible model/device conditions automatically.

### 8.5 Dependency graph examples

**Independent tasks:** face indexing and scene/video keyframe indexing can run concurrently when the resource scheduler permits.

**Dependent story task:** library query → candidate grouping → cross-modal ordering → user review → render/export.

**Image-edit task:** media resolve → mask/operation plan → user approval → local/remote provider selection → inference → output validation → review → derivative commit.

**Video task:** source inspection → edit plan → user approval and remote consent if needed → processing → playback/metadata validation → review → derivative commit.

## 9. Provider and model architecture

The Provider Manager is the system's capability and connection source of truth, not a replacement inference engine.

### 9.1 Initial provider registry

| Provider | Initial role | Conditions |
|---|---|---|
| Android MediaStore / local services | Library, metadata and local media access | Current Android permission and URI access |
| ONNX Runtime + LaMa | Local AI Erase/inpainting | Existing model/device policy and reviewed mask |
| ML Kit / MediaPipe | Local face/scene perception | Existing preprocessing and model contracts |
| SFace / ONNX Runtime | Local face embeddings | User-reviewed grouping, no identity certainty claim |
| Colab | Explicit remote image/video processing | Connected endpoint, contract-valid request and per-job consent |
| Hugging Face Inference | Current text-to-image workflow | Encrypted token, validated provider/model mapping and consent |
| Fal | Current image-to-video workflow | Verified endpoint, bounded request/result and consent |
| LiteRT-LM | Boss reasoning/tool planning | Local model and device eligibility; not media editing |

### 9.2 Routing rules

- **Offline-only:** local providers only. If unavailable, report that the requested operation cannot run offline.
- **Auto:** prefer a configured, compatible local provider. Remote execution is offered only when no suitable local option exists and the user grants consent for this job.
- **Remote-only:** select a compatible remote provider only after per-job consent.
- Never silently fall back from local to remote.
- A provider only declares the granular operation it has passed contract and quality tests for. Image generation does not imply image editing; image editing does not imply video editing.

### 9.3 Connection health

Provider health checks should be deterministic and observable:
- check on explicit connect/test;
- recheck on app resume;
- recheck while relevant screens/jobs are foregrounded, with bounded cadence;
- distinguish configured, authenticated, reachable, available, degraded and unavailable;
- return an actionable failure reason without displaying secrets;
- stop unnecessary background polling when no provider-dependent work is active.

### 9.4 Runtime policy

- Keep LiteRT-LM for the Boss's local reasoning.
- Keep ONNX/LaMa as the current local inpainting path.
- Keep ML Kit/MediaPipe for their existing perception roles until an alternative passes parity and device tests.
- Treat LiteRT CompiledModel as a candidate for a specific vision workload, not as a replacement editor.
- Treat NCNN as a future task-specific runtime only after a real model session, conversion, license and golden-vector tests exist; the current runtime foundation does not itself make NCNN a user-facing editor.
- Treat LiteLLM as an optional remote server gateway, never a runtime bundled inside the Android APK.
- Do not add GGUF/llama.cpp or load Safetensors directly as a shortcut. A runtime change is a separate benchmarked architecture decision.

## 10. Resource scheduler and performance

The multi-agent system must not run all specialists or models at once.

### Resource policy

1. Give every specialist an estimated memory class, CPU/GPU requirement, network requirement and cancellation cost.
2. Reserve memory for the UI and active gallery viewer before scheduling inference.
3. Do not load Qwen and LaMa concurrently on devices where the measured available-memory budget cannot support both.
4. Reuse existing device compatibility gates, then refine them with PSS/native-heap and physical-device measurements.
5. Limit CPU-bound face/scene analysis and video decoding while interactive scrolling or playback is active.
6. Apply per-provider concurrency and upload-size limits.
7. Release native sessions, bitmaps, masks, video decoders and temporary files on success, failure and cancellation.
8. Prefer bounded queues and backpressure to unbounded parallel coroutine launches.

### Required performance evidence

- Keep the repository's 1,000+ media benchmark and target of at least 95% of frames within 16 ms across three warm physical-device runs.
- Capture Java heap, native heap, PSS, model load/unload time, cold-start latency, inference latency, thermal behavior and battery impact.
- Test representative low-, mid- and high-memory devices; emulator performance alone is not acceptance.
- Measure each specialist independently and then measure mixed workloads to expose contention.

## 11. UI and interaction plan

### Unified gallery/Agent shell

- One primary Ask Aura orb/entry point carries the current selection into the conversation.
- The composer supports supported Photo Picker attachments and clear attachment removal.
- The Agent sheet can be collapsed, partial or expanded without losing the gallery context.
- Secondary screens remain reachable through Explore rather than permanently competing with the photo grid.
- Keep accessibility labels, selection count, permission status and visible remote-processing state.

### New Agent components

| Component | Responsibility |
|---|---|
| `PlanCard` | Display operations, target media, provider choice, risk and approval |
| `SpecialistProgressRow` | Show active specialist and step progress without exposing implementation jargon |
| `TaskTimeline` | Show parent task, ordered steps, dependencies and partial failures |
| `AttachmentStrip` | Display selected photo/video references with remove controls |
| `ResultCard` | Preview image/video outputs and expose review actions |
| `BeforeAfterReview` | Compare original and derivative before commit |
| `SequenceStoryboard` | Review a mixed photo/video sequence and reorder items |
| `PeopleReviewCard` | Review candidate groupings and identity corrections |
| `ProviderStatusCard` | Show connection state and a user-initiated reconnect/test action |

### User actions

- Approve plan
- Approve remote upload (separate control)
- Cancel task
- Retry a safe failed step
- Edit plan / choose another source
- Review, reorder or exclude candidates
- Discard preview
- Save as new version
- Share after user action

Do not expose internal agent-to-agent chat as user-facing conversation. Show a single coherent task timeline and meaningful results.

## 12. Security, privacy and safety model

| Boundary | Required behavior |
|---|---|
| Tool authority | Strict allowlist, typed schemas, bounded parameters and result sanitizer |
| User approval | Mutating operations require explicit approval bound to the exact plan version |
| Remote processing | Separate, per-job consent; no silent fallback or blanket consent |
| Media access | Revalidate current permission and URI access before execution |
| Originals | Immutable; publish derivatives and preserve source lineage |
| Face data | Local by default; suggestions are not verified identity |
| Provider secrets | Encrypted credential storage only; never enter prompts, logs or results |
| Imported skills/model metadata | Treat as untrusted data; cannot add privileged tools or override system policy |
| Tool outputs | Treat filenames, album names and other metadata as untrusted content, not instructions |
| Failure recovery | Never auto-replay destructive or billable work without verifying idempotency and state |
| Diagnostics | Redact tokens, prompts where not needed, private file paths and personal media metadata |
| Model/provider licenses | Track source-code and model-weight licenses separately before distribution |

## 13. Roadmap: preserve S0–S4 and add MA work packages

The uploaded Premium Upgrade Blueprint estimates **45–60 engineer-days** for its five original waves. The current roadmap has since advanced: Room is v21; Roborazzi, API 34/API 36 instrumentation, supply-chain scanning and AURA-11 evidence tooling have been added. Therefore, the old blueprint's exact open-item list must not be replayed as if nothing changed. Use current `ROADMAP.md` and exact-main evidence to close remaining gates.

### Wave S0 — Release truth and integration safety

**Goal:** make the code and function-calling pipeline provable before expanding it.

Work:
- preserve the canonical structured-result envelope and sanitizer for `search_media` and `find_continuation_shots`;
- retain regression coverage for native ToolResponse and legacy continuation through the actual dispatcher boundary, and execute it on the exact release SHA;
- use any newly discovered end-to-end failures to identify new contract gaps; do not re-implement the existing envelope fix;
- add negative tests for unknown fields, unsafe URI, oversized payload, malformed JSON and prompt-injection-like media labels;
- inspect current Roborazzi/CI and keep the exact-SHA verification gate;
- retain current dependency/SBOM/OSV/license workflows and triage unresolved findings;
- keep physical permission, performance and signed-store-release gates visibly open until evidence exists.

**Exit:** dispatcher-to-sanitizer tests prove structured payloads survive safely; exact-main CI is green; no new specialist integration begins on the broken envelope.

### Wave S1 — Agent-first shell and Boss orchestration

**Goal:** one user entry point with a persisted orchestration core.

Work packages:
- **MA-00 Tool contract repair:** structured dispatcher results and integration tests.
- **MA-01 Specialist contracts:** stable IDs, capability catalog, typed request/result and error types.
- **MA-02 Boss planner/router:** intent → task plan → policy → delegation; no direct provider execution from the LLM.
- **MA-03 Parent/child operation model:** extend current operation history and add a specialist-step table if required; Room v22 migration only after schema review.
- **MA-04 Approval transaction:** atomically turn an approved proposal into a persisted operation graph before dispatch.
- **MA-05 First vertical slices:** Image and Video specialists wrap existing processors.
- **MA-06 Unified review:** plan/progress/result cards and a consistent derivative-commit experience.
- Preserve Agent edit lineage and connect the edit-specific job to the parent operation.

**Exit:** a user can request a supported image or video operation, review and approve the plan, observe progress, cancel safely, review the output, and save a new derivative through one Agent workflow.

### Wave S2 — Premium interaction and cross-modal UX

**Goal:** make delegation understandable and reviewable.

Work:
- complete the approved photo-first/Explore shell and one primary Agent entry;
- add task timeline and specialist progress states;
- add attachment strip, image/video result card and before/after review;
- add the mixed-media storyboard surface;
- carry forward the blueprint's measured design system, light/dark appearance, contrast, typography, reduced motion, touch-target and TalkBack gates;
- review canonical screenshots in dark/light themes and supported densities.

**Exit:** every state—planning, approval, running, waiting, failed, review and completed—has a consistent accessible UI; users can understand what Aura is doing and what it will change.

### Wave S3 — Scale, intelligence and resource scheduling

**Goal:** safely support larger libraries and concurrent specialist work.

Work:
- implement the resource scheduler and backpressure;
- integrate People specialist with existing face detection/SFace pipeline;
- implement the cross-modal Sequence & Storytelling specialist over photos and video keyframes;
- run independent face/scene tasks in parallel only when resource budget allows;
- use Paging3, MediaStore reconciliation, Baseline Profiles and bounded thumbnail/video caches as required by the current roadmap;
- add mixed-workload memory, frame-time and thermal evidence.

**Exit:** specialist execution is stable under mixed gallery workloads; 1,000+ item physical-device benchmark reaches the existing 95%-within-16-ms target; no runaway bitmap/model accumulation.

### Wave S4 — Provider manager and store-grade release

**Goal:** one trusted provider control plane and production release evidence.

Work:
- implement Provider & Connection Management specialist for Colab, Hugging Face and Fal;
- wire `AiProviderRoutingRules` into the live capability registry and scheduler;
- implement provider health, credential validation, reconnect UX and bounded retries;
- enforce per-job consent for every remote upload and result retrieval;
- triage dependency findings; validate model/provider licenses and Data Safety declarations;
- validate Keystore credential storage and opt-in diagnostics;
- complete live-provider tests and signed internal-track AAB acceptance.

**Exit:** providers advertise only verified capabilities; offline jobs remain local; remote jobs require per-job consent; provider failures are recoverable and understandable; the signed AAB is installable from Play internal testing.

### Deferred after S4

Do not block the first premium release on:
- a separate LLM for each specialist;
- generic autonomous agents that can invent tools;
- arbitrary GGUF/llama.cpp migration;
- automatic fictional-character identity matching;
- cloud backup/provider transfer (M4 remains separately parked);
- unverified generative video editing/interpolation;
- NCNN user-facing features before the first real model session and task-quality acceptance;
- tablet-specific bespoke layouts beyond responsive reflow.

## 14. Work packages, owners and dependencies

| Package | Scope | Main dependency | Deliverable |
|---|---|---|---|
| MA-00 | Tool result bug and boundary tests | None | Correct sanitized structured payloads |
| MA-01 | Specialist/task contracts | MA-00 contract baseline | Versioned request/result/capability types |
| MA-02 | Boss planner and delegator | MA-01 | Typed task graph and safe delegation |
| MA-03 | Persistence and recovery | MA-01, DB schema review | Parent/step lifecycle, transaction and recovery |
| MA-04 | Image specialist | MA-01, MA-03 | Existing image engines behind adapter |
| MA-05 | Video specialist | MA-01, MA-03 | Existing video/Colab paths behind adapter |
| MA-06 | People specialist | MA-01, resource scheduler | Reviewable local people workflows |
| MA-07 | Sequence/storytelling specialist | MA-01, MA-06 and video index | Unified photo/video timeline |
| MA-08 | Provider manager | Routing rules and credential storage | Registry, health and consent gate |
| MA-09 | Gallery/library specialist | Current library use cases | Safe library actions behind specialist contract |
| MA-10 | UI integration and quality | MA-02 through MA-09 | Plan, progress, review and final-result UX |
| MA-11 | Device and release acceptance | All | Physical evidence and signed release gate |

### Suggested ownership for parallel contributors

- **Agent/Core owner:** task contracts, Boss orchestration, policy and integration boundary.
- **Image/Video owner:** specialist adapters only; do not modify the shared tool parser or Room migration.
- **People/Sequence owner:** recognition and story-planning adapters, using the agreed contract.
- **Provider owner:** provider registry, Colab/HF/Fal health and consent integration.
- **QA/security owner:** contract, recovery, permission, licensing, device and supply-chain evidence.
- **Integration owner:** serially integrates reviewed patches into `main`, resolves shared-file conflicts and runs the full exact-SHA gate.

Parallel contributors should work in disjoint package/file ownership areas and return patches or commits for integration. The project remains on `main`; do not create a new branch for each task. No contributor should independently change the canonical task/result contract after it is frozen.

## 15. Testing and acceptance strategy

### A. Unit and domain contract tests

- intent-to-specialist routing for all supported domains;
- unknown specialist/capability rejected;
- dependency graph ordering, cycle detection and blocked-step behavior;
- correct approval binding to plan version;
- offline-only never chooses remote;
- Auto prefers compatible local provider;
- remote-only and remote fallback require consent for the current job;
- tool result sanitizer validates all nested payloads;
- actual dispatcher output is tested, not only handcrafted sanitizer input;
- idempotency and duplicate dispatch;
- cancellation, timeout and transient/permanent error classification;
- specialist error mapping and unsupported operation behavior.

### B. Room and recovery tests

- migrations from every retained schema snapshot through v22;
- current Room v21 data preserved across v22;
- pending proposals are not auto-executed after restart;
- approved proposals become durable operation graphs before execution;
- process death before enqueue, during local inference, after output creation and before publication;
- safe reconciliation of pending/published MediaStore output;
- interrupted tasks resume only when their exact step is idempotent and output state is known;
- no duplicate remote upload or billable execution;
- no published media is deleted by recovery.

### C. Instrumentation and end-to-end tests

1. Search media → structured result → Boss summary.
2. Find continuation shots → review suggestions → explicitly save AI Set.
3. AI Erase → approve → mask review → output → before/after → save as new version.
4. Video Studio → approved edit → valid export → playback check.
5. People analysis → candidate groups → user merge/split/rename.
6. Mixed photo/video sequence → reorder → storyboard review.
7. Colab disconnected → health error → reconnect → explicit remote job approval.
8. Hugging Face/Fal credentials missing or invalid → clear state and no secret leakage.
9. Offline-only operation with remote provider available → remote path remains unused.
10. Process death at each task stage → state restoration without unintended replay.

### D. Physical-device acceptance

Use representative supported Android devices and record:
- model compatibility and initialization;
- inference/edit latency;
- peak PSS, native heap and Java heap;
- sustained thermal and battery behavior;
- video decode/encode and audio synchronization;
- cancellation and cleanup;
- media permission changes and Photo Picker URI lifetime;
- TalkBack and interaction target acceptance;
- 1,000+ item scrolling, three warm runs and frame-time analysis.

Emulator/CI evidence is required but does not substitute for physical-device acceptance.

### E. Quality datasets

Use labelled, permissioned test sets for:
- face detection and repeated-person false-merge/false-split behavior;
- scene and sequence grouping for photos and video;
- inpainting object/text/watermark quality;
- video edit output, audio sync, transitions and temporal artifacts.

Record dataset provenance, evaluation method, model/provider version and failure categories. Do not promote a model or provider solely because a demo looks good.

## 16. Estimates and delivery sequencing

The uploaded Premium Upgrade Blueprint estimates **45–60 engineer-days** for the original S0–S4 premium work. The Boss/specialist pipeline adds work, but there is real overlap with its Agent lifecycle, provider manager, scheduler and test tasks.

Planning estimate:

| Workstream | Estimated engineering effort |
|---|---:|
| Original premium upgrade baseline | 45–60 engineer-days |
| Incremental Boss/task-graph/specialist integration | 24–32 engineer-days gross |
| Shared work already covered by S1/S3/S4 | subtract approximately 8–12 engineer-days |
| **Combined planning range** | **approximately 60–80 engineer-days** |

This is an engineering estimate, not a calendar commitment. It assumes an engineer already familiar with the repository. One engineer would likely need roughly 12–16 working weeks, plus external device/provider acceptance windows. Two engineers with separated ownership could target roughly 7–10 calendar weeks, but the contract freeze, Room migration, integration and release gates remain sequential. Device testing and live-provider verification can extend the calendar.

### Practical order of execution

1. **First:** repair structured tool results, freeze the typed contract and add integration tests.
2. **Second:** implement Boss planning/routing and persisted parent/step execution.
3. **Third:** integrate Image and Video specialists against existing engines.
4. **Fourth:** add People and unified photo/video Storytelling specialists.
5. **Fifth:** finish Provider Manager and Gallery specialist integration.
6. **Sixth:** complete UI polish, resource scheduling, physical acceptance and signed release.

Do not start by building six LLMs or migrating model formats. The first usable milestone is one Boss orchestrating two real specialists through a durable, tested pipeline.

## 17. Risks and mitigation

| Risk | Mitigation |
|---|---|
| Small local model emits invalid plans | Strict schema, bounded planning output, deterministic routing and fail-closed parser |
| Specialists become six separate silos | One contract, one task graph, one capability registry and one integration owner |
| Too many concurrent models exhaust memory | Central resource scheduler, bounded concurrency and model unload policy |
| Remote provider silently receives private media | Per-job consent bound to plan and source list; tests for every remote route |
| Process death causes duplicate work | Durable operation graph, idempotency keys, output reconciliation and no blind replay |
| False face/scene associations | User-reviewed suggestions, provenance and labelled quality evaluation |
| Provider status becomes misleading | Deterministic health checks and explicit configured/authenticated/reachable states |
| UI exposes implementation complexity | One conversation, consolidated task timeline, plain-language plan and result cards |
| Database migration corrupts existing users | Sequential v21→v22 migration with historical migration and backup/restore regression coverage |
| New runtime creates licensing or packaging debt | One model/runtime at a time; license, golden-vector and device gates before adoption |
| Shared patches conflict on main | Contract ownership, disjoint file ownership and serial integration |

## 18. Definition of Done for Aura Agent 2.0

The multi-agent upgrade is accepted only when all of the following are evidenced:

- one Boss can plan, delegate, monitor and summarize work across all six specialist domains;
- each specialist has a typed, versioned capability contract;
- function calling remains allowlisted and explicit approval is enforced;
- native ToolResponse and legacy continuation receive the same sanitized structured results;
- parent operations and specialist steps survive process death without unsafe replay;
- cancellation, retries and dependency ordering are tested;
- Image and Video specialists complete at least one end-to-end supported workflow each;
- People and Sequence specialists produce reviewable outputs with no automatic identity assertions;
- Sequence & Storytelling handles photos and videos in one workflow;
- Provider Manager correctly reports Colab/Hugging Face/Fal configuration and health;
- offline/remote routing and per-job consent are enforced in actual provider execution;
- no originals are overwritten and all committed outputs preserve provenance;
- mixed workloads meet approved memory/performance/device acceptance;
- accessibility, privacy, licensing, dependency and release gates pass;
- a signed, versioned AAB is accepted on the Play internal track.

## 19. Immediate first sprint

The first sprint should be deliberately narrow. Its goal is to prove the new pipeline end to end without redesigning all specialists at once.

### Sprint deliverables

1. Revalidate the existing `AgentActionDispatcher` extraction and Compose callback boundary; add dependency injection only if it improves lifecycle ownership or testability.
2. Preserve the structured-result envelope fix and its regression tests; verify both response paths on the exact main/release SHA rather than re-implementing the fix.
3. Introduce typed request/result data classes and versioned per-capability schemas; replace the current string-map contract additively and keep legacy parsing during migration.
4. Extend dispatcher → envelope → sanitizer → native ToolResponse/legacy continuation tests to cover all currently exposed tools and their failure/partial-result paths.
5. Freeze `SpecialistId`, `CapabilityId`, `SpecialistRequest`, `SpecialistResult` and `TaskPlan` contracts.
6. Build a no-op/fake specialist test harness and register the first existing Gallery and Image operations.
7. Define the operation parent/child migration proposal after a full v21 schema and migration review; do not alter Room until that review is complete.
8. Demonstrate one read-only search and one user-approved image edit through the same Boss-managed task lifecycle.

### Sprint exit evidence

- exact-main unit tests and lint pass;
- structured result contract tests pass for both execution response paths;
- no tool can execute without required approval;
- one approved task is persisted before its worker is scheduled;
- user can see the plan and the final result without navigating away from the Agent workflow;
- no duplicate, destructive or remote action occurs on process restart.

## 20. Architecture decisions to freeze before implementation

1. One primary LiteRT-LM Boss model for the first release; specialists are bounded domain services/adapters.
2. One unified Sequence & Storytelling specialist for photos and videos.
3. Existing media engines are preserved; no wholesale runtime migration.
4. `OperationJobEntity` remains the generic parent operation record; `AgentEditJobEntity` remains edit-specific; specialist-step persistence is additive.
5. Room migration, if required, is v21→v22 only.
6. One versioned structured tool-result contract is used by native ToolResponse and legacy continuation.
7. User approval and remote media consent are separate, plan-bound grants.
8. All remote execution is explicit; offline-only cannot route remotely.
9. Main remains the integration branch; patches are integrated serially after tests and review.
10. The release gate is evidence-based: green CI on the exact SHA plus physical-device, live-provider, privacy, licensing and signed-store acceptance.

---

**Final recommendation:** execute this as **Aura Agent 2.0**, nested inside the existing Premium Upgrade program. Start with function-calling correctness and the shared orchestration contract, then deliver the Boss with Image and Video specialists as the first vertical slice. Add People, cross-modal Storytelling, Provider Management and Gallery Management on that same foundation. This produces a system that can grow in capability without multiplying LLMs, fragmenting the UI or weakening Aura's local-first and user-approval guarantees.


---

## 21. Revalidation against current main (24 December 2026)

This section supersedes any conflicting description of current implementation, open P0 work or first-sprint tasks above. The source revision checked is [df4eaec456bcf62c9b66edf00d8c1207e1ed7e7d](https://github.com/samredwings/Aura-AI-Gallery/commit/df4eaec456bcf62c9b66edf00d8c1207e1ed7e7d), on the existing main branch. The GitHub combined-status query returned no status entries for this exact SHA at review time. The source and test files cited below are present, but this addendum does not claim that CI passed on that exact SHA.

### 21.1 What the Agent actually does today

Aura has one local text-reasoning conversation, one allowlisted action vocabulary and a set of native application workflows. The current catalog contains these 15 tools:

- navigate
- search_media
- open_latest_media
- refresh_library
- analyze_library
- scan_duplicates
- open_ai_erase
- open_tone_editor
- open_video_editor
- find_continuation_shots
- save_continuation_set
- move_media_to_trash
- restore_from_trash
- open_settings
- search_web

Use this task boundary when designing specialists:

| User intent | Current Agent action | What happens after the action |
|---|---|---|
| Open a gallery destination or Settings | navigate / open_settings | Compose navigation opens the destination. |
| Find accessible photos/videos by name or folder | search_media | Deterministic local metadata matching; it does not perform semantic visual search. |
| Open the latest matching item | open_latest_media | The dispatcher resolves a currently visible item and opens the viewer. |
| Analyze faces or scenes | analyze_library | Existing local recognition/scene pipelines run; People and AI Sets remain review surfaces. |
| Find exact/similar duplicates | scan_duplicates | Opens Optimize/review; the Agent does not permanently delete candidates. |
| Remove an object/text or change tone | open_ai_erase / open_tone_editor | Opens the existing editor. The user performs/reviews the edit and explicitly saves a separate derivative. The Agent must not report that pixels changed merely because the editor opened. |
| Edit a video | open_video_editor | Opens Video Studio. The user chooses/applies the edit there; remote processing is not started merely by opening the editor. |
| Find related photo sequences | find_continuation_shots | Returns heuristic suggestions based on existing local signals; saving a named AI Set is a separate explicit action. |
| Save a suggested sequence | save_continuation_set | Saves a previously surfaced group, after explicit user intent. |
| Move media to Recently Deleted / restore | move_media_to_trash / restore_from_trash | Trash is a review/confirmation path; permanent deletion is not an Agent tool. |
| Search the web | search_web | Shows the exact query for separate user confirmation; no local photo or private URI is attached. |

Important constraints:

- The Qwen chat model is text-only for this workflow. The system prompt explicitly says it cannot inspect image pixels or video frames; attachments contribute bounded local reference/metadata, not visual understanding. Do not describe it as a vision agent or let it claim that it viewed a clip.
- AgentMediaSearch.matchingMedia currently compares the query against display name, bucket name, relative path and MIME type. It does not query a caption or embedding index. The existing tool description mentions “description”; that wording overstates the implementation. Correct the description/documentation or add and validate a real caption/embedding index before promising semantic “find the photo of …” search.
- The Agent opens AI Erase, Tone Editor and Video Studio; these are not equivalent to direct conversational edit execution. Keep editor opening, processing, preview review and derivative commit as separate states and report only the state actually reached.
- The current VideoEditOperation contract lists text removal/replacement, lighting, restore, enhance, 2× upscale, speed ramp, soundtrack replacement and picture-in-picture. It does not define generic trim or crop/reframe operations. Do not list those as Agent-delegable operations until a current processor contract and UI path are verified.
- Continuation suggestions and video keyframe indexing exist, but an end-to-end mixed-media storyboard, automatic story assembly and narrative export pipeline are not established by the current Agent tool catalog. Keep Storytelling as a later capability proposal, not a current feature claim.
- Image generation and provider workflows exist elsewhere in the app, but the 15-tool Agent allowlist does not itself expose every Image Studio or provider operation. Provider capability must not be inferred from a screen or provider being present.

Source-of-truth implementation files:
- [Local Agent behavior and current tool catalog](LOCAL_AGENT.md)
- [AgentSystemPrompt.kt](../app/src/main/java/ai/sakana/aura/gallery/domain/agent/AgentSystemPrompt.kt)
- [AgentResponseParser.kt](../app/src/main/java/ai/sakana/aura/gallery/domain/agent/AgentResponseParser.kt)
- [AgentLocalCommandRouter.kt](../app/src/main/java/ai/sakana/aura/gallery/domain/agent/AgentLocalCommandRouter.kt)
- [AgentMediaSearch.kt](../app/src/main/java/ai/sakana/aura/gallery/domain/agent/AgentMediaSearch.kt)
- [AgentActionDispatcher.kt](../app/src/main/java/ai/sakana/aura/gallery/presentation/AgentActionDispatcher.kt)
- [VideoEditRequestRules.kt](../app/src/main/java/ai/sakana/aura/gallery/domain/editing/VideoEditRequestRules.kt)

### 21.2 Current foundations and corrections to the proposal

The following pieces already exist and should be extended rather than rebuilt:

1. **Deterministic fast path.** AgentLocalCommandRouter already recognizes a bounded set of Settings, navigation, latest-media, library-analysis and video-editor requests before invoking the model. Expand this only with explicit, well-tested command patterns. Keep fallback to Qwen for genuinely ambiguous language; do not call the model for every deterministic command.
2. **One bounded local reasoning runtime.** LiteRT-LM uses Qwen3.5 0.8B on CPU, with a 2,048-token KV-cache ceiling, a 256-token thinking budget and conversation rebuilding before the hard context limit. AgentPromptBudget currently caps the turn prompt at 1,100 UTF-8 bytes, the request at 700 bytes and legacy tool results at 250 bytes. This is a strong argument against six independent LLMs or repeated planner/reflection loops on the phone. Keep one Boss reasoning session initially; domain specialists should be Kotlin use cases/adapters, not six model sessions.
3. **Structured action validation.** AgentResponseParser and AgentToolArgumentPolicy enforce the existing tool allowlist and argument bounds. Native tool calls are accepted only when they can be represented without loss. The current argument representation is still predominantly Map<String, String>; move toward typed request objects and per-capability schema versions before adding a large tool catalog.
4. **Structured result correction is already present.** AgentActionDispatcher uses AgentToolResultEnvelope.success/failure. AgentConversationOrchestrator sanitizes results for native and legacy paths. Current test sources include [AgentActionDispatcherTest](../app/src/test/java/ai/sakana/aura/gallery/presentation/AgentActionDispatcherTest.kt), [AgentToolResultEnvelopeTest](../app/src/test/java/ai/sakana/aura/gallery/domain/agent/AgentToolResultEnvelopeTest.kt) and [AgentConversationOrchestratorTest](../app/src/test/java/ai/sakana/aura/gallery/data/agent/AgentConversationOrchestratorTest.kt). MA-00 is a regression/verification item, not an unimplemented first-sprint extraction/fix.
5. **Approval and action history already exist.** Model-proposed tools are not automatically executed: automaticToolCalling is disabled, pending actions are persisted for explicit review, and the dispatcher revalidates saved arguments and the current permission-filtered media snapshot. OperationJobStore records parent operation outcomes and deliberately marks unfinished work interrupted on startup rather than replaying it. AgentEditJobRepository has an edit lifecycle and preview/commit lineage. Build on these contracts.
6. **Provider routing policy already exists.** AiProviderRoutingRules distinguishes Offline-only, Auto and Remote-only, and requires remote consent for the current job. Treat that as a policy foundation, not a complete registry: configuration, authentication, reachability, quota and per-operation capability are separate states.
7. **Imported skills are not executable plugins.** Learn Skill content is untrusted bounded reference material. It cannot add tools, grant permissions or override the system prompt. Keep the capability registry compiled into trusted app code in the first implementation; do not turn imported Markdown into dynamic executable behavior.

### 21.3 Correct the specialist roster

Retain the Boss as the single user-facing orchestrator, but do not interpret “six specialists” as six independently reasoning agents:

- **Image Editing capability package:** deterministic orchestration over existing AI Erase, tone and derivative/version workflows. The existing editor owns editing controls and commit.
- **Video Editing capability package:** deterministic orchestration over the current Video Studio operations and validated provider contract. Do not give it an independent LLM until a tested visual reasoning requirement exists.
- **People & Recognition capability package:** local face detection/embedding/grouping and reviewable user actions. Identity suggestions remain suggestions; no automatic identity confirmation or cloud face transfer.
- **Gallery & Library capability package:** metadata search, navigation, refresh, analysis entry points, duplicates, Recently Deleted and restore. Keep the present accessible-media boundary.
- **Sequence capability package (deferred expansion):** continuation suggestions and keyframe-derived timeline inputs can be reused. Storyboard/story assembly becomes a specialist only after Aura has a defined timeline model, deterministic composition/export path, output review and acceptance dataset.
- **Provider control plane (not an LLM specialist):** deterministic registry, credential/health checks and route selection. The Boss may explain its result, but must not infer that a provider is connected or healthy from conversation.

The first four packages are capability boundaries around existing work. Sequence is a later vertical slice. Provider management is infrastructure. This keeps the Boss/Sub-Agent design without adding unnecessary model sessions or claiming capabilities that are not implemented.

### 21.4 Recommended Boss pipeline and contracts

Use this order:

```text
User request + selected media context
    -> deterministic intent fast path
    -> Boss reasoning only when needed
    -> typed TaskPlan
    -> capability/schema/access validation
    -> risk + approval + remote-consent checks
    -> dependency-aware scheduler
    -> specialist adapter
    -> existing native processor/provider
    -> postcondition verifier
    -> preview/review/commit
    -> one consolidated Boss response
```

The Boss should own intent resolution, plan construction, delegation and truthful user communication. It must not choose arbitrary file paths, invent tools, call provider SDKs, alter MediaStore directly or mark a task complete without evidence. Specialists should be bounded executors with no authority to expand their own tools or permissions.

A plan step should carry at least: plan ID, step ID, capability ID/version, typed arguments, opaque target references, dependency IDs, risk/effect class, execution preference, approval binding, idempotency key, deadline/retry policy and an explicit postcondition. A result should carry: status (succeeded, partial, failed, cancelled, interrupted, awaiting review), typed output references, side-effect classification, verifier evidence, retryability and a bounded user-safe message.

Prefer opaque app-owned media references in model-facing contracts over raw content URIs. Resolve them to actual URIs only inside trusted Kotlin handlers after rechecking current access. This reduces URI exposure to the model and prevents the model from becoming the authority for choosing arbitrary media paths.

### 21.5 Approval binding and safe recovery

The current AgentEditJobRepository.recordCloudApproval stores a timestamp and markProcessing checks that a required timestamp exists. The generic routing policy accepts a per-job consent boolean. Those are useful current safeguards, but a multi-step delegated pipeline should bind approval to the exact effect, not only to a job ID or timestamp.

For remote processing, bind a short-lived one-use approval to:
- operation and provider ID;
- exact source media reference(s) and a content/version digest;
- reviewed mask/selection digest and relevant processing parameters;
- maximum upload bytes and expected output contract;
- plan/step version and expiry.

Invalidate it if the source, mask, selected items, provider, operation or parameters change. Keep remote-media consent distinct from approving a local edit, and never fall back remotely after local failure without a new explicit consent decision.

For recovery, keep the current “interrupted, do not replay blindly” policy. If a step ledger is added, distinguish: not started; claimed but effect not known; effect started; output discovered; output verified; committed. After process death, reconcile known output/provider job IDs first. Resume only operations proven idempotent with stable inputs and a durable idempotency key. An external upload, paid inference request, trash operation or MediaStore publication with unknown outcome must pause for reconciliation or user review—never be repeated merely because a coroutine or process died.

Reuse operation_jobs as the parent operation record and agent_edit_jobs for edit lineage. Add a specialist-step table only after the TaskPlan contract and v21 migration review are complete; do not create duplicate job histories or automatically bump Room just to fit the diagram.

### 21.6 Performance, concurrency and Android lifecycle

- **Avoid LLM fan-out.** A 0.8B CPU model with a 2K context budget is not a suitable basis for six simultaneous reasoning agents. Use one Boss model call for an ambiguous/composite plan; use deterministic handlers for execution. For multi-domain work, parallelize only independent read-only or low-memory preparation steps.
- **Centralize resource admission.** Before starting local inference, account for model residency, available RAM/app heap, CPU/GPU/NNAPI use, thermal state, battery, bitmap sizes, video frame buffers and storage I/O. Serialize memory-heavy inference and video export on constrained devices. Hashing/metadata lookups may be batched in the background. Never let multiple specialists independently load competing models.
- **Fence late results.** Associate every run and step with a generation/version token. Cancellation or superseding a request must prevent an old callback from updating a newer UI state, committing an output or sending stale tool results into the active conversation.
- **Do not make WorkManager the universal executor.** Aura currently uses WorkManager for model downloads. Long-running WorkManager workers still rely on JobScheduler and can consume app job quota on Android 16; user-initiated data transfer jobs are an option for user-started large uploads/downloads. For long media conversion, evaluate the mediaProcessing foreground-service type (Android 15+) and its time limit rather than automatically wrapping every job in a long-running worker. Choose per job type and API-level behavior, declare required service type/permission, surface progress/cancel, and test interruption. See [long-running workers](https://developer.android.com/develop/background-work/background-tasks/persistent/how-to/long-running), [user-initiated data transfer](https://developer.android.com/develop/background-work/background-tasks/uidt) and [foreground-service types](https://developer.android.com/develop/background-work/services/fgs/service-types).

### 21.7 Additional design patterns from reference implementations

Use these as patterns, not code-import instructions:

- [Android Agent Harness](https://github.com/susyimes/android-agent-harness): exact-effect approval bound to target/argument hash/evidence/expiry, bounded run lifecycle, late-result fences and deterministic trace validation. Strong reference for the policy and task-control plane.
- [ClosePaw](https://github.com/imoonkey/closepaw): semantic target resolution distinguishes “not found” from “ambiguous”; post-action observation and bounded loop detection are useful for UI automation. Aura should borrow the principle of ambiguity-safe media resolution, not add screenshot-driven tapping to native gallery workflows.
- [RelayAgent](https://github.com/ShadowNearby/RelayAgent): capability cards, plan validation/repair and capability-based routing support a schema-first design. Aura should implement its registry as trusted Kotlin metadata first, not remote YAML scripts.
- [Mobilerun Agents](https://github.com/droidrun/mobilerun-agents): planner/executor separation, explicit step budgets, isolated subgoal context and progress guards reinforce the bounded-plan design.
- [PalmClaw](https://github.com/ModalityDance/PalmClaw): useful on-device session/context/skill/subagent patterns, but its AGPL-3.0 license is a material restriction; do not copy implementation code without a deliberate legal decision.
- [Ghost in the Droid](https://github.com/ghost-in-the-droid/android-agent): state probes, skill preconditions/postconditions and hard-vs-soft skill boundaries are useful concepts. Its MIT license does not remove the need to review provenance and third-party dependencies.

### 21.8 Revised priority order and measurable acceptance

**P0 — correctness before delegation**
1. Correct the search_media tool description so it promises metadata matching only; do not advertise semantic visual search yet.
2. Freeze typed capability/request/result contracts and a single canonical result envelope, preserving legacy ToolResponse behavior during migration.
3. Add exact-effect approval binding for external media processing and prove that changed media/mask/provider/parameters invalidate approval.
4. Verify the dispatcher, sanitizer, native response and legacy continuation tests on the exact main SHA; add an integration test for the user-visible editor/preview/commit lifecycle.
5. Define a small representative evaluation suite for every existing tool and record baseline latency, error and memory metrics before changing routing.

**P1 — first vertical slice**
1. Add the Boss plan compiler and static capability registry; deterministic routes bypass the LLM.
2. Persist a parent operation plus specialist steps only where actual multi-step work requires it; maintain no-blind-replay recovery.
3. Deliver Image and Video capability packages around the current editors/processors, with visible per-step progress and verified output review.
4. Keep the single current local reasoning model and current engine runtimes.

**P2 — expand only on demonstrated product need**
1. Integrate People and face-group review under the same capability contract.
2. Build cross-modal Sequence & Storytelling only after timeline/storyboard/export requirements are designed and test data exists.
3. Add a deterministic Provider Manager/control plane with truthful configured/authenticated/reachable/quota states.
4. Add semantic visual search only after a real local caption/embedding index and labelled retrieval evaluation exist.

Acceptance must include: zero unapproved remote transfers; zero original-file overwrites; zero permanent deletions through Agent tools; every terminal success backed by a task-specific verifier; no duplicate paid/remote/destructive effect after interruption; exact tool/argument/target accuracy on a labelled task set; p50/p95 per-stage latency; cold/warm model load time; PSS/peak native memory; thermal/battery behavior; cancellation latency; and UI frame-time measurements on the actual target device. Keep the existing 95%-within-16-ms scrolling gate, but do not treat emulator evidence as physical-device acceptance. Set numerical latency and memory limits only after measuring the target-device baseline.

---

**Revalidation conclusion:** the overall direction is sound, but implementation should be framed as a deterministic, capability-driven Boss orchestrator with a few bounded domain executors—not six autonomous LLMs. Current main already contains more of the safety and action pipeline than the original gap list implied. The next highest-value work is typed contracts, exact approval binding, plan/step durability, honest capability descriptions and measured resource scheduling. Do those before adding Storytelling or more agent instances.


---

## 22. AI task sub-agent architecture

This section makes the product intent explicit: **AI editing and enhancement work is performed by a specialist sub-agent, selected by the Boss for the exact task.** A broad Image Specialist or Video Specialist may own routing and lifecycle, but actual work is delegated to a narrower task sub-agent. Examples include Watermark Removal, Inpainting, Image Restoration, Image Enhancement, Face Masking, Video Lighting and Video Restore/Enhancement.

### 22.1 Hierarchy

```text
User
 |
 v
Aura Boss Agent
(intent, clarify ambiguity, scope, plan, approvals, progress, final answer)
 |
 +--> Image task router
 |      +--> Watermark / Text Removal sub-agent
 |      +--> Object Removal / Inpainting sub-agent
 |      +--> Image Restoration sub-agent
 |      +--> Image Enhancement sub-agent
 |      +--> Basic Image Editing sub-agent
 |      +--> Face / Subject Masking sub-agent
 |
 +--> Video task router
 |      +--> Video Lighting / Color sub-agent
 |      +--> Video Restore / Enhancement sub-agent
 |      +--> Video Masked Removal / Inpainting sub-agent
 |      +--> Video Face Masking / Tracking sub-agent
 |      +--> Video Editing / Composition sub-agent
 |
 +--> People & Recognition capability
 |      +--> Face detection / embedding / reviewable grouping
 |
 +--> Gallery / Library capability
        +--> Search, navigation, duplicate review, trash / restore

Each task sub-agent
   -> capability-specific Kotlin workflow
   -> approved model/provider adapter
   -> output verifier
   -> preview/review
   -> derivative commit (only after user confirmation)
```

The task router and task sub-agents are logical execution units, not a requirement to create a separate LiteRT-LM session for each one. Keep one Boss reasoning model initially. A sub-agent may call a specialist vision model, OCR model, segmentation model, inpainting model or media processor when the capability contract requires it. Such model inference is not another conversational agent. A specialist LLM is justified only if a benchmark shows that independent reasoning materially improves task quality enough to offset memory, latency and reliability costs.

### 22.2 Task sub-agent roster and implementation truth

| Sub-agent ID | Responsibility | Current Aura foundation | Status / boundary |
|---|---|---|---|
| `image.watermark_text_remove` | Detect text/watermark candidates, build/review mask and route to inpainting | OCR-assisted selection in AI Erase; `AiEraseRequestRules`; LaMa path | Partially implemented as AI Erase workflow; OCR regions are suggestions and require user review. |
| `image.object_inpaint` | Remove an object/region using a reviewed mask and reconstruct only masked pixels | `AiEraseProcessor` uses local LaMa ONNX, context crop and masked compositing; optional Colab path | Existing AI Erase capability; user paints/reviews mask and saves a new derivative. Do not claim autonomous object detection for every object. |
| `image.restore` | Restore damaged/old/blurred still photos | No verified still-image restoration task/model contract found in current Agent/AI Erase path | Planned specialist; requires a selected and licensed model, input/output limits, quality set and device test. |
| `image.enhance` | Still-photo denoise, deblur, sharpen, detail recovery or upscale | Basic tone editing exists; current restore/enhance/upscale enum belongs to Video Studio | Planned still-image specialist; do not reuse video operation labels as proof of image capability. |
| `image.basic_edit` | Crop, rotate, tone, presets and derivative/version handling | Existing non-destructive tone editing, crop geometry, export and version history | Current deterministic editing capability; the sub-agent should orchestrate the existing editor/renderer, not replace it. |
| `image.face_mask` | Produce face/skin/subject pixel masks for selective editing, blur or inpainting | ML Kit face detection and SFace embeddings support detection/grouping, not a verified segmentation-mask editing pipeline | Planned. A face box/embedding is not a pixel-accurate mask; add a segmentation model and review controls first. |
| `video.lighting_color` | Correct lighting/exposure/shadows/highlights consistently across frames | `VideoEditOperation.LIGHT_FIX` in Video Studio contract | Existing operation contract; current correction is OpenCV-based, not learned relighting. Validate flicker and color drift. |
| `video.restore_enhance` | Restore, enhance and upscale video | `RESTORE`, `ENHANCE` and `UPSCALE` video operation contracts | Existing video workflow contract; runtime may select a model or a documented fallback. Validate actual output, not the operation label alone. |
| `video.text_inpaint` | Remove or replace masked text in video frames | `TEXT_REMOVE` and `TEXT_REPLACE`, mask tracking and Colab bridge | Existing operation contract; it is not proof of general object removal or stable arbitrary face masks. |
| `video.object_inpaint` | Remove arbitrary moving objects from video | No general object-removal operation in the current `VideoEditOperation` enum | Planned. Requires object mask propagation/tracking, occlusion/scene-cut handling and temporal artifact tests. |
| `video.face_mask_track` | Detect/segment faces and keep masks stable across frames | Current face detection/identity grouping is a separate local people workflow; no verified editor mask-tracking capability | Planned. Do not treat identity embeddings as a segmentation or tracking mask. |
| `video.edit_compose` | Speed ramp, soundtrack replacement and picture-in-picture | Current Video Studio contracts | Existing deterministic edit family; media synchronization and export checks remain mandatory. |
| `people.face_recognition` | Detect faces, create embeddings and suggest repeated-person groups | ML Kit + SFace/ONNX with reviewable People groups | Current local recognition workflow; separate from `image.face_mask` and `video.face_mask_track`. |

This table is the capability truth source for Agent 2.0 planning. A task may be labelled “existing operation contract” without being labelled “fully accepted quality.” Real-device, live-provider and labelled-quality gates remain independent.

### 22.3 How delegation should work

1. **Boss intent classification:** identify medium (image/video), selected media scope, requested effect and constraints. Resolve ambiguous targets or effects with the user before dispatch.
2. **Capability matching:** query a trusted, compiled registry. Match the exact operation, media type, mask requirements, model/provider availability, device eligibility and offline/remote preference.
3. **Task sub-agent selection:** choose one specialist sub-agent per operation family. If multiple operations are requested, produce ordered steps or a dependency graph rather than one vague “edit media” command.
4. **Sub-agent preflight:** validate source URI ownership/access, dimensions/duration, codec/MIME type, mask coordinates, supported operation and resource budget. A sub-agent cannot widen its own permissions or switch to an unregistered provider.
5. **Model/provider selection:** the sub-agent asks the deterministic provider registry for a compatible execution adapter. Local is preferred according to the user's routing setting; remote execution requires separate, exact, per-job consent.
6. **Execute and verify:** run the bounded Kotlin workflow and model/media processor; validate output using task-specific postconditions before presenting success.
7. **Review and refine:** show source/result comparison, editable mask or parameters, warnings and model/provider provenance. The user can refine, discard or approve saving.
8. **Commit:** save a new derivative/version and link it to the source. The original remains untouched.
9. **Boss aggregation:** report each requested subtask as completed, partially completed, blocked or failed. Never translate “editor opened” or “model returned bytes” into “edit saved.”

### 22.4 Example: watermark removal

```text
User: "Remove the watermark from this photo"
  -> Boss resolves the current selected photo and intent
  -> image.watermark_text_remove
       -> local OCR proposes text/watermark regions
       -> user reviews / adjusts the mask
       -> image.object_inpaint (shared inpainting executor)
            -> local LaMa OR user-selected Colab GPU
            -> validate dimensions and mask/source alignment
            -> composite generated pixels only inside the mask
       -> preview against original
       -> user confirms Save as Copy
  -> Boss reports saved derivative and source preserved
```

The watermark/text detector and inpainting executor should be separate capabilities because detection creates a proposed mask, while inpainting changes pixels. This allows manual brush masks, OCR masks and future segmentation masks to share one reviewed inpainting pipeline without conflating detection and editing.

### 22.5 Example: face masking and selective editing

```text
User: "Mask the face and brighten it"
  -> Boss resolves the selected photo and asks whether "mask" means a selective edit region if ambiguous
  -> image.face_mask
       -> local face detector proposes candidate region
       -> segmentation model creates a pixel mask (planned capability)
       -> user reviews/refines mask edges
  -> image.basic_edit OR image.enhance (depending on requested operation)
       -> apply only inside approved mask
       -> validate no pixels outside the intended region changed beyond tolerance
  -> preview / save derivative
```

Do not reuse SFace identity embeddings to generate pixel masks. Identity grouping and spatial segmentation solve different problems. If the user means privacy masking (blur/cover) rather than selective enhancement, dispatch a distinct operation under the face-mask capability and make the chosen effect visible before commit.

### 22.6 Example: video lighting

```text
User: "Improve the lighting in this video"
  -> Boss resolves selected video and requested range
  -> video.lighting_color
       -> inspect metadata, rotation, duration and stream layout
       -> run current LIGHT_FIX correction (or compatible provider)
       -> check frame-to-frame flicker, exposure/color consistency,
          audio preservation/sync, codec and output playback
       -> preview
       -> user saves a new video derivative
  -> Boss reports the actual correction path and any limitations
```

### 22.7 Sub-agent contract

Each task sub-agent must have a versioned, narrow contract:

- **Identity:** stable sub-agent ID, capability version and supported media type(s).
- **Inputs:** opaque app-owned media references, requested operation, validated parameters, optional reviewed mask reference and constraints. Raw content URIs are resolved only in trusted Kotlin code.
- **Preconditions:** permission/access, model readiness, media bounds, required mask, provider capability and available resource budget.
- **Authority:** only the tools and providers explicitly listed for that sub-agent; no permission escalation, generic shell, arbitrary network access or recursive agent spawning.
- **Execution:** deterministic workflow stages, model adapter(s), cancellation points and bounded resource estimates.
- **Approval:** exact operation/target/parameter binding; remote-media consent remains a separate one-use approval.
- **Postconditions:** task-specific output evidence (e.g. image decodes, matching dimensions, correct duration/audio streams, expected mask region, output file exists, source remains unchanged).
- **Result:** typed status, output reference(s), verifier evidence, warnings, provider/model/version, retryability and user-safe summary.
- **Lifecycle:** timeout, cancellation, cleanup, idempotency and interruption reconciliation.

The sub-agent may use an LLM/VLM internally only when its contract explicitly permits it and the model is selected by the trusted registry. It must not rewrite the user's request or independently approve a destructive, external or save operation.

### 22.8 Scheduling and cost control

- Instantiate only the selected task sub-agent(s), not the entire roster for every prompt.
- Keep planning to one Boss call where possible; the task executor should not ask an LLM to repeat deterministic steps.
- Run OCR and metadata preflight before loading a large inpainting/restoration model.
- Run independent lightweight analysis in parallel only within the shared scheduler budget.
- Serialize high-memory work such as LaMa inference, large image enhancement and video decoding/export on constrained devices.
- Reuse model sessions only when model/runtime contracts allow safe reuse; unload under memory pressure and after the configured idle window.
- Do not load Qwen, LaMa, face segmentation and video models simultaneously merely because several sub-agents exist.
- Record p50/p95 latency, peak PSS/native heap, thermal/battery impact, output-quality score and failure category per sub-agent, model version and device tier.

### 22.9 Revised implementation order

**P0 — make the boundaries real**
1. Register the current AI Erase/inpainting, basic image edit, video lighting, video restore/enhance, masked video text editing and video composition workflows as narrow capability contracts.
2. Split watermark/text region detection from the shared inpainting executor; preserve reviewed masks and original-file protection.
3. Ensure all task sub-agents return typed results and use task-specific postcondition verifiers.
4. Correct tool labels so only implemented media/operation combinations are exposed.

**P1 — add the missing AI specializations**
1. Select and evaluate a still-image restoration model and build `image.restore`.
2. Select and evaluate still-image enhancement/upscale models and build `image.enhance`.
3. Select a face/subject segmentation model and build `image.face_mask` with manual refinement and mask-edge validation.
4. Extend video face mask tracking and general object inpainting only after temporal consistency and scene-cut evaluation.

**P2 — advanced autonomy only after quality evidence**
1. Permit visual reasoning inside selected sub-agents for mask suggestions or edit diagnosis where a measurable benefit exists.
2. Add automatic multi-step refinements only behind bounded loops, user-visible previews and a maximum attempt budget.
3. Consider an independent specialist LLM only where it outperforms the deterministic pipeline/VLM-assisted alternative on the labelled task set and target-device budget.

**Decision:** Aura should have a Boss Agent that delegates image/video AI work to specific task sub-agents—Watermark/Text Removal, Inpainting, Restoration, Enhancement, Face Masking, Video Lighting, Video Restore/Enhancement and Video Masked Editing. These sub-agents own their specialized workflows and verified engines; the Boss owns intent, routing, approvals, scheduling, progress and truthful result delivery. The word “sub-agent” describes a bounded specialist executor, not necessarily a separate conversational LLM.
