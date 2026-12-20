# Android AI Runtime Architecture: LiteRT, NCNN and LiteLLM

**Status:** Architecture decision and implementation plan  
**Target:** Android-first Aura AI Gallery  
**Audited against:** `main` at `b7347f4cf8982d587af8911fa50cd697de788114` (20 December 2026)

## Decision summary

Aura should use a **capability-driven, hybrid Android AI architecture**:

1. Keep **LiteRT-LM** for local conversational reasoning and tool planning. It is not the image/video editing runtime.
2. Evaluate **LiteRT CompiledModel** for Android vision/perception models where supported models and delegates provide a measurable advantage. Reuse the existing MediaPipe/TFLite-based scene path until a migration passes parity and device benchmarks.
3. Keep **NCNN** as the existing native CPU/Vulkan inference candidate for models converted and validated specifically for NCNN. Its Android runtime/JNI foundation is already present; its model catalog is currently empty and it must not be described as a working editor until a real model session and end-to-end operation are implemented.
4. Keep **ONNX Runtime + LaMa** as the current local inpainting implementation. Do not replace it merely to standardize runtimes.
5. Treat **LiteLLM** as an optional server-side AI gateway for supported cloud provider APIs. It is not an on-device runtime, model, diffusion engine, video editor, or media-processing pipeline.
6. Keep the existing **Colab bridge** as a separate explicit remote execution adapter until provider-neutral jobs are implemented and tested.

No runtime is selected solely by its brand. Each operation is routed only to a provider/model combination whose input contract, output contract, licensing, device requirements and quality have been verified.

## What LiteRT and LiteRT-LM mean in this repository

The project declares `com.google.ai.edge.litertlm:litertlm-android:0.20.1` and uses it for the local Qwen3.5 0.8B chat model. LiteRT-LM is the language-model runtime used by Aura Agent. The native tool-call session is preserved across user approval so the approved result can be returned through the native ToolResponse API; dismissal closes the unresolved session and rebuilds the conversation from persisted history.

Google's current LiteRT Android documentation distinguishes the modern `CompiledModel` API from the backwards-compatible `Interpreter` API. CompiledModel is the recommended API for supported perception/vision models and can target CPU/GPU, with NPU availability depending on deployment/runtime. The Google Play services delivery option may reduce the app's bundled runtime size, but introduces Play services availability and version considerations. Standalone LiteRT is the alternative where the app needs its own runtime and accelerator packaging.

**Integration rule:** do not add a second generic LiteRT dependency until the exact API artifact/version, minSdk, delegate availability, model format, ABI behavior and license are verified against Aura's Gradle/NDK toolchain. Build a small benchmark/prototype first. Existing MediaPipe model assets and their preprocessing must not silently change.

Potential LiteRT workloads:
- image classification, embedding and segmentation models in supported LiteRT formats;
- frame-by-frame vision inference for video analysis;
- supported image enhancement models after conversion and numerical/output parity validation.

LiteRT is an inference runtime, not an automatic image editor. Text-guided inpainting, object removal, super-resolution and video editing still require suitable task-specific models, preprocessing/postprocessing, temporal consistency, job orchestration and safe export.

## ONNX Runtime release and privacy safeguards

ONNX Runtime remains the local LaMa/SFace runtime. Its JNI bridge resolves Java wrapper classes by their original binary names, so R8 keep rules preserve the required wrappers. The release contract inspects minified APK DEX descriptors and fails if wrappers are renamed or missing. The app removes `ai.onnxruntime.TelemetryInitializer` from the merged manifest and sets `ORT_DISABLE_TELEMETRY=1` before ONNX Runtime initialization. These source/artifact checks do not replace a device minified-session smoke test or outbound network capture; both remain release-acceptance items.

## NCNN's role

NCNN is already integrated in the Android build as a pinned upstream Android Vulkan package. Aura has:
- a checksum-verified Gradle download/extraction task;
- ABI-specific CMake package integration;
- a JNI probe for runtime version, CPU count and Vulkan device availability;
- lazy runtime lifecycle and bounded inference permits;
- per-model execution requirements and CPU/Vulkan planning;
- a model installer/downloader with checksum and license gates.

However, `NcnnModelCatalog` is intentionally empty, and the current JNI surface only probes runtime capabilities. There is no general `ncnn::Net` create/run/release session exposed to Kotlin. Therefore, **NCNN inference is not yet available as a user-facing editing feature**.

Next NCNN work must add a typed model-session boundary and one task-specific model at a time. Do not load arbitrary ONNX files directly: NCNN requires a compatible converted model pair (`.param` and `.bin`), verified operators, documented preprocessing/tensor contracts and golden test vectors. Keep native pointers inside C++; expose opaque session IDs only. Release sessions and Vulkan resources on cancellation, failure and lifecycle exit.

## LiteLLM's role and limits

LiteLLM (BerriAI) is an open-source Python SDK and self-hosted AI Gateway. It provides a unified API across supported model providers, routing/fallbacks, retries and operational controls. Its repository advertises endpoints including chat, embeddings, image generation and image editing, but endpoint support is provider/model-specific. The gateway forwards/normalizes requests; it does not supply the underlying diffusion or video-editing model.

For Aura:
- LiteLLM belongs behind a remote HTTPS service, not inside the Android APK.
- Android must call a narrow Aura-owned backend contract; do not expose a LiteLLM master key or provider API keys in the APK.
- Use a per-user scoped credential or short-lived token, server-side provider secrets, rate limits, quotas, request-size limits and audit-safe metadata.
- Image uploads must be explicit per job, disclosed as remote processing, bounded, and never triggered by an offline request.
- Image-edit support must be checked against the selected provider's actual model/API schema.
- Video editing is not implied by image-edit or chat support. It requires a provider-specific video endpoint/workflow, upload/size/duration limits, asynchronous job lifecycle, progress/status, cancellation, result retrieval and temporal-quality validation. If the provider does not expose a verified video-edit capability, Aura must report it as unsupported.
- LiteLLM is optional. The gallery, local agent, local editing and model management must continue to work when the gateway is not configured or unreachable.

## Target Android architecture

```text
Compose UI / Aura Agent
        |
Domain use cases + typed edit/video job contracts
        |
Capability catalog + provider registry
        |
        +-- Local LiteRT adapter (supported perception models)
        |
        +-- Local NCNN adapter (validated converted models)
        |
        +-- Local ONNX adapter (current LaMa path)
        |
        +-- Remote Colab adapter (existing explicit bridge)
        |
        +-- Aura HTTPS backend -> LiteLLM -> verified cloud provider/model
        |
Result validation -> existing MediaStore derivative/export -> Room version history
```

The provider-neutral contract should express operation type, source URI or bounded staged input, optional mask, prompt/settings, provider preference, consent state, cancellation and job ID. It must not expose provider SDK types to Compose or the domain layer.

Suggested capability identifiers:
- `image_inpainting`
- `object_removal`
- `background_removal`
- `image_upscaling`
- `image_enhancement`
- `image_generation`
- `image_to_image`
- `video_inpainting`
- `video_object_removal`
- `video_enhancement`
- `video_upscaling`

A provider declares a capability only after its request and result contracts have been tested. Similar names are not interchangeable.

## Implementation waves

### Wave A — Repository baseline and architecture guardrails
- Preserve MediaStore, Room, current editor/export and local model managers.
- Add explicit local/offline/remote execution policy and consent state.
- Keep model metadata separate by runtime; do not overload `AgentModelCatalog`.
- Record provider capability, runtime/version, model revision, operation, prompt metadata and result lineage without logging source media or secrets.

### Wave B — Runtime contract and conformance tests
- Define typed image/video job and result contracts.
- Test capability matching, offline-only routing, remote-consent enforcement, unsupported operation rejection, cancellation and bounded payload validation.
- Add deterministic fake providers for domain tests.
- Preserve non-destructive export and version history for every accepted result.

### Wave C — LiteRT vision proof
- Prototype one small, permissively licensed image segmentation or embedding model using the documented CompiledModel API.
- Compare against the existing MediaPipe/ONNX baseline on supported Android devices.
- Measure output parity/quality, CPU/GPU behavior, cold start, peak memory, thermal behavior, battery and APK/runtime size.
- Adopt only if it improves a defined feature and passes device acceptance. Do not migrate the existing scene model by assumption.

### Wave D — NCNN first real inference feature
- Implement opaque native session handles and typed JNI error mapping.
- Select one small, task-specific model with reviewed code/weight licenses and a pinned upstream revision.
- Convert and validate the model for NCNN; document tensor layouts, color order, normalization, output decoding and golden vectors.
- Integrate through a domain use case and existing derivative pipeline.
- Test CPU first, then Vulkan with real capability probing and CPU fallback before output publication.

### Wave E — Remote provider gateway
- Define Aura-owned backend endpoints and server-side LiteLLM deployment.
- Store provider credentials only on the server; use short-lived app credentials.
- Add provider-specific capability discovery and live contract tests for image edit.
- Add video only after a provider's actual video-edit API and asynchronous lifecycle are verified.
- Require explicit per-job consent before media leaves the device; never silently fall back from local to remote.

### Wave F — Quality, device and release acceptance
- Label representative images/videos and measure task quality, temporal flicker, mask drift, identity/character consistency and artifact rate.
- Test low/mid/high memory Android devices and multiple GPU/SoC vendors.
- Run JVM tests, Android instrumentation, lint, build and release checks.
- Record physical-device results separately from emulator/CI results.

## Security, privacy and licensing gates

- No API keys, LiteLLM master keys, tunnel tokens or provider secrets in source, APK resources, logs or ordinary preferences.
- Remote media processing is opt-in and visible at the point of action.
- Validate MIME type, dimensions, duration, frame count, decoded size and response byte limits before import.
- Write outputs as new MediaStore derivatives; never overwrite the original.
- Treat model cards and upstream README claims as unverified until exact artifacts, licenses and runtime contracts are inspected.
- Track source-code license and model-weight license separately. Do not redistribute weights until both rights and notices are approved.
- Do not download large model collections wholesale. Download only the selected, pinned model artifacts.

## Acceptance status at this audit

This is an architecture decision, not a claim that all listed waves are complete. At the audited main checkpoint:
- LiteRT-LM local chat exists.
- NCNN runtime packaging/probing and execution policy exist, but its catalog is empty and it has no inference session API.
- LaMa local inpainting and Colab image/video paths exist.
- A LiteRT CompiledModel vision adapter and LiteLLM-backed Aura service are not implemented by this document.
- A general provider-neutral image/video job system remains future implementation work.

## References

- [Google LiteRT for Android](https://developers.google.com/edge/litert/android)
- [Android: use LiteRT](https://developer.android.com/ai/custom)
- [LiteRT getting started](https://developers.google.com/edge/litert/get_started)
- [BerriAI LiteLLM documentation](https://docs.litellm.ai/docs/)
- [BerriAI LiteLLM repository](https://github.com/BerriAI/litellm)
- [Aura NCNN upgrade blueprint](NCNN_UPGRADE_BLUEPRINT.md)
- [Aura model/device compatibility](MODEL_DEVICE_COMPATIBILITY.md)
- [Aura multi-provider image engine proposal](PROPOSED_MULTI_PROVIDER_IMAGE_ENGINE.md)


### Wave B implementation checkpoint — provider routing policy

The first Android-independent routing slice is implemented in `domain/provider/AiProviderRoutingRules`. It uses granular image/video operation identifiers, explicit local/remote provider kinds, configured-state checks and request-scoped remote consent. Offline-only mode never chooses a remote provider; Auto prefers a configured local provider; remote fallback and remote-only execution require consent for the current job. The pure policy has focused JVM tests for these cases. This is a routing foundation, not yet a provider job manager or an editor integration.
