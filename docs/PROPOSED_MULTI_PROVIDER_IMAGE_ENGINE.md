# Proposed Future Feature: Multi-Provider AI Image Engine

**Status:** Proposal only — deferred to a later implementation stage  
**Decision status:** Not yet audited, approved, or scheduled  
**Scope:** Future online and offline image generation/editing provider architecture  
**Priority:** Do not interrupt the active implementation roadmap for this proposal

> This document records a product direction discussed for Aura AI Gallery. It is not an implementation specification, delivery commitment, or statement that these integrations currently work. The proposal must be audited against the then-current Android architecture, provider APIs, security requirements, costs, and device constraints before implementation.

## 1. Product intent

Aura AI Gallery may eventually provide a unified AI image workspace with multiple selectable execution providers:

- **Google Colab** — retain and complete the existing Colab bridge for user-configured notebook pipelines and GPU-backed image operations.
- **Hugging Face Spaces** — connect to selected Gradio/API-enabled Spaces for community or custom image workflows.
- **Hugging Face Inference Providers** — optionally call supported hosted models through a more standardized inference interface.
- **LocalDream** — use the LocalDream Android app and the model already loaded there for offline generation and supported image-to-image/inpainting operations.

The intended user experience is one Aura editor and one gallery workflow, with provider/model choice exposed when appropriate. Provider integrations should be modular so a provider can be added, disabled, replaced, or removed without redesigning the editor.

## 2. Explicit non-goals for the current roadmap

This proposal is deferred. It must not:

- Displace the current ROADMAP.md milestones or block existing acceptance work.
- Introduce a second bundled diffusion runtime or download a duplicate diffusion model into Aura for the LocalDream path.
- Replace, regress, or silently change the existing Colab bridge.
- Assume every Hugging Face Space supports generation, editing, inpainting, object removal, or any other particular task.
- Assume a public Space is always online, free, fast, licensed for the intended use, or stable.
- Expose the Android device, LocalDream backend, or gallery to the public internet.
- Upload private images to a cloud provider without an explicit user action and clear provider disclosure.
- Treat a model card, Space README, or API description as proof of runtime behavior; integration must validate the actual API contract.

## 3. Proposed provider architecture

A future implementation could introduce a provider-neutral image job layer between the Aura editor/agent and provider-specific adapters.

### 3.1 Conceptual flow

1. User chooses an operation, image, optional mask, prompt, and provider preference.
2. Aura validates the operation and the selected provider's advertised capabilities.
3. A shared job manager creates a job with a stable ID and lifecycle state.
4. The selected adapter translates the common job into that provider's API format.
5. The adapter submits the job and tracks progress using the provider's supported mechanism.
6. The adapter retrieves the result and validates MIME type, dimensions, size, and decodeability.
7. Aura imports the result as a new derivative, preserving the original and recording operation metadata.
8. The user reviews, accepts, retries, or discards the derivative.

### 3.2 Proposed logical components

- **ImageProvider:** common contract for capability discovery, validation, submission, status, result retrieval, cancellation where supported, and health checks.
- **ColabProvider:** adapter for the existing Colab transport and configured notebook service.
- **HuggingFaceSpaceProvider:** adapter for API-enabled Spaces, including Gradio API discovery and queued calls where supported.
- **HuggingFaceInferenceProvider:** adapter for supported Hugging Face Inference Providers tasks.
- **LocalDreamProvider:** adapter for the LocalDream app's local backend and its currently loaded model.
- **ImageJobManager:** job IDs, lifecycle, retries, cancellation, progress, timeout, and recovery.
- **ImageResultImporter:** safe result validation, temporary-file cleanup, derivative creation, and gallery refresh.
- **ProviderRegistry:** provider configuration, enabled state, credentials references, capabilities, and health.
- **OperationCapabilityCatalog:** maps operations to capabilities actually declared and verified by each provider.

Names are illustrative and may change after codebase audit.

## 4. Provider plans

### 4.1 Google Colab

**Intended role:** Existing online GPU bridge and configurable custom pipelines.

Future work should first inspect and preserve the current Colab API contract. The active roadmap currently records that the Android multipart transport and health/error handling exist, but the editor's selected-image/reviewed-mask flow is not yet wired to invoke the transport. That current roadmap item remains the priority; this proposal does not mark it complete.

Potential operations depend on the configured notebook pipeline, and should be declared by that pipeline rather than assumed by Aura.

### 4.2 Hugging Face Spaces

**Intended role:** Connect to user-selected Spaces, especially Spaces exposing a Gradio API.

Potential future UX:

- Add a Space using its canonical Hugging Face URL or owner/space-name.
- Inspect API metadata and available endpoints.
- Discover input/output schemas and whether the Space uses queued execution.
- Map compatible endpoints to Aura operations.
- Save favorites and user-defined labels.
- Show whether a Space is reachable, sleeping, queued, authentication-gated, or unavailable.
- Allow users to test an endpoint before saving it as a provider.

Important constraints:

- A Space's API can change or disappear; re-discover and validate it.
- Some Spaces require authentication, paid hardware, or user acceptance of terms.
- Some Spaces expose a web UI but no suitable callable API.
- Input/output components may not map cleanly to Aura's common image/mask/prompt job.
- Do not scrape or automate a Space's UI as a substitute for a supported API unless a separate design and terms review explicitly approves it.
- Do not claim a task is supported until the endpoint schema and a real test establish compatibility.

### 4.3 Hugging Face Inference Providers

**Intended role:** Optional standardized access to hosted models supported by the Inference Providers catalog.

Before implementation, audit current task coverage, model availability, provider routing, pricing, quotas, authentication, image payload format, output format, and regional/service limitations. Availability and supported tasks may change.

This adapter should remain distinct from the Spaces adapter: they are different integration surfaces and should not be forced into one brittle API implementation.

### 4.4 LocalDream

**Intended role:** Offline image generation and supported editing using the installed LocalDream app and its already-loaded model.

Future implementation should:

- Detect whether LocalDream is installed and whether its backend is reachable.
- Detect whether a model is loaded using documented/verified interfaces.
- Use only documented endpoints and verified request/response schemas.
- Start with loopback communication on the same device; do not expose the backend to LAN or public networks.
- Treat LocalDream as the owner of its diffusion runtime and model files.
- Report unsupported operations honestly.
- Handle LocalDream not running, no model loaded, backend busy, out-of-memory, timeout, and malformed output states.
- Test CPU first on lower-powered/non-Snapdragon devices; do not assume NPU or GPU acceleration is available or stable.

The exact API endpoints, model-discovery method, job-progress mechanism, cancellation behavior, and Android networking permissions must be verified against the LocalDream version selected for implementation.

## 5. Proposed operation catalog

Aura may eventually expose the following operation categories, but availability must be capability-driven per provider:

| Operation | Input concept | Provider capability required |
|---|---|---|
| Text-to-image | Prompt and generation settings | text_to_image |
| Image-to-image | Source image, prompt, strength | image_to_image |
| Inpainting | Source image, mask, prompt | inpainting |
| Object removal | Source image and mask/selection | object_removal or a verified inpainting workflow |
| Background removal | Source image | background_removal |
| Upscaling | Source image and scale/settings | upscaling |
| Other custom workflow | Provider-specific inputs | Explicitly declared custom capability |

Do not infer object removal from generic text-to-image support. Do not infer inpainting from image upload support alone. Mask semantics, alpha handling, image dimensions, and denoise/strength controls must be checked.

## 6. Provider selection and chat commands

Potential user-facing modes:

- **Auto** — select an available provider that supports the requested operation, using user preferences and transparent fallback rules.
- **Online** — restrict execution to configured online providers.
- **Offline** — restrict execution to LocalDream/local capabilities; do not silently upload.
- **Choose provider** — explicitly select Colab, a saved Hugging Face Space, an Inference Provider model, or LocalDream.

Illustrative future chat commands:

- /online
- /offline
- /auto
- /provider colab
- /provider huggingface
- /provider localdream

These are examples only. Final command grammar should follow the current local agent's strict tool allowlist and deterministic command routing.

### Fallback policy

- Never silently move a user's image from offline processing to a cloud provider.
- If an explicitly selected provider fails, report the failure and offer alternatives.
- In Auto mode, a cloud fallback requires an explicit setting or per-job consent when it would upload an image.
- Explain why a provider was selected and which operation it supports.
- Preserve the original job settings when retrying on another provider, but revalidate provider-specific constraints.

## 7. Result return path: secure retrieval, not an inbound phone tunnel

The phrase “tunnel back to the gallery” should be implemented as secure result delivery, not as a public tunnel into the Android phone.

Preferred conceptual flow:

1. Aura sends a job to the chosen online provider over authenticated HTTPS.
2. The provider or a controlled bridge returns a job identifier.
3. Aura polls or subscribes using the provider's documented status mechanism.
4. Aura retrieves the completed result over authenticated HTTPS.
5. Aura validates and imports the result into the local gallery.
6. Temporary remote files are deleted or expire according to the provider's documented retention policy.

Where a provider cannot return a result directly, a small controlled relay may be considered later. Such a relay would need authentication, short-lived job-scoped access, upload/download limits, expiry, abuse protection, and an explicit privacy/retention policy.

Do not open an inbound port on the phone or expose LocalDream's loopback backend to the internet.

## 8. Shared job contract (concept only)

A future common job record may include:

- jobId
- providerId
- modelId or Space identifier
- operation
- sourceMediaId / source URI reference
- optional mask reference
- prompt and negative prompt where supported
- provider-neutral settings plus validated provider-specific settings
- lifecycle state: queued, submitting, running, retrieving, succeeded, failed, cancelled
- progress when supported
- timestamps and duration
- error category and safe diagnostic message
- result temporary URI and imported media/version reference
- consent and network mode used for the job

Do not persist raw access tokens, signed URLs, or sensitive provider secrets in ordinary job records or logs.

## 9. Privacy, security, and licensing requirements

Before any online provider is enabled:

- Show the selected provider and clearly disclose that the image/mask will leave the device.
- Require explicit user action before cloud upload; respect offline mode as a hard boundary.
- Store Hugging Face and other provider credentials using an appropriate Android secure storage mechanism.
- Never embed personal access tokens in source code, assets, APK defaults, logs, crash reports, or exported project files.
- Apply HTTPS and certificate validation for remote services.
- Validate response sizes, MIME types, image dimensions, redirects, and downloaded content.
- Use bounded timeouts, concurrency, retries, and temporary storage.
- Avoid logging prompts or private image metadata unless needed and consented to.
- Review provider terms, model licenses, Space licenses, attribution requirements, commercial-use restrictions, and data retention before surfacing a model.
- Provide a provider disconnect/revoke path and clear cached credentials/references safely.

## 10. Gallery, derivatives, and version history

All providers should use the same non-destructive result path:

- Never overwrite the source image.
- Save each accepted result as a separate derivative.
- Preserve a relationship to the source and prior version.
- Record provider, model/Space, operation, prompt/settings where appropriate, timestamp, and job ID.
- Distinguish generated images from edits of existing media.
- Keep temporary masks and provider downloads out of the permanent gallery unless the user chooses to save them.
- Refresh the Room-backed gallery index after publishing a derivative.
- Support review, discard, retry, and restore without destructive source mutation.

The exact Room schema changes must be designed only after inspecting the current schema and migration policy.

## 11. Device and performance considerations

The initial target device discussed for offline validation is a Realme C71 with 6 GB physical RAM and a UNISOC T7250 platform. This is a planning constraint, not proof of LocalDream compatibility or acceptable performance.

Future validation should:

- Measure actual available memory, model load time, generation time, peak memory, thermal behavior, battery use, and crash rate.
- Start with a lightweight supported model and conservative settings.
- Run one diffusion job at a time.
- Avoid concurrent local LLM inference and diffusion until measured safe.
- Pause or throttle background gallery analysis during heavy image jobs.
- Treat dynamic RAM expansion as distinct from physical RAM.
- Test CPU and GPU paths separately; do not assume a vendor accelerator works.
- Keep all performance numbers labelled as measured results or targets, never mix them.

## 12. Failure handling and observability

The future provider layer should normalize common errors while retaining safe provider diagnostics:

- provider unreachable or sleeping
- authentication expired/invalid
- quota, billing, or rate limit
- unsupported endpoint or input schema
- queue timeout or job timeout
- model unavailable
- invalid/missing output
- oversized response
- storage full
- cancellation
- device memory pressure or LocalDream backend failure

Retries must be bounded and idempotent where possible. Do not automatically resubmit expensive generation jobs after an ambiguous timeout without checking whether the original job is still running.

## 13. Proposed future delivery stages

These stages are suggestions only and are not added to the active roadmap:

1. **Audit** — inspect the then-current Colab bridge, local agent tool contract, editor flow, Room derivative/version model, security and networking.
2. **Provider contract** — define capability discovery, common job lifecycle, error mapping, consent and result import.
3. **Complete existing Colab path** — connect the already-implemented transport to editor selection/reviewed mask and derivative/version flow, with regression tests.
4. **Hugging Face Spaces proof of concept** — connect one user-selected API-enabled Space, inspect schema, run one supported operation end-to-end.
5. **Inference Providers proof of concept** — evaluate one supported hosted image task separately from Spaces.
6. **LocalDream proof of concept** — verify installation, backend health, loaded-model state, one generation and one inpainting flow on real devices.
7. **Unified provider UI and agent routing** — implement Auto/Online/Offline/manual provider selection and explicit consent rules.
8. **Hardening and acceptance** — test auth, quota, provider downtime, cancellation, retries, storage, privacy, version preservation, device memory and thermal behavior.

## 14. Acceptance gates for a future implementation

Do not mark the feature complete until evidence demonstrates:

- At least one real operation works end-to-end for each enabled provider.
- Each operation is shown only when the selected provider supports it.
- Offline mode performs no network upload.
- Online mode clearly discloses image transfer and uses secure authenticated requests.
- A provider failure does not corrupt the source or lose the gallery state.
- Results are validated and saved as separate derivatives with traceable metadata.
- Provider credentials are not exposed in source, logs, or ordinary preferences.
- Queued jobs, retries, cancellation, process death, and temporary-file cleanup are tested.
- Real-device memory, thermal, and latency results are recorded for LocalDream.
- Documentation and the active roadmap are updated only after the design is audited and implementation is actually delivered.

## 15. Audit checklist before promotion into the active roadmap

- [ ] Confirm the current Colab bridge contract and live endpoint behavior.
- [ ] Confirm current Hugging Face Spaces API/Gradio client behavior and authentication model.
- [ ] Confirm current Inference Providers task/model coverage, pricing, and terms.
- [ ] Confirm LocalDream version, API schema, model discovery, and Android network behavior.
- [ ] Inspect existing image editing, AI Erase, derivative/version history, Room schema, and agent tools.
- [ ] Review Android secure credential storage and cloud-upload consent UX.
- [ ] Review licenses, data handling, and retention for every selected model/provider.
- [ ] Prototype each provider independently before committing to a unified UX.
- [ ] Update ROADMAP.md only after scope, dependencies, acceptance criteria, and priority are agreed.

---

**Reminder:** This is a deferred proposal. The active implementation source of truth remains the repository's ROADMAP.md; current milestone work takes precedence.
