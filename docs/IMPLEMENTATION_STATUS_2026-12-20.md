# Aura AI Gallery — Remaining Workflow Implementation Status

**Date:** 20 December 2026
**Working branch:** `main`
**Code checkpoint reconciled:** `73fd446e8c47b9b662bbeb96d7aec14435b26fce`

This document records the source changes made after the 18 December reliability repair plan and the 20 December implementation cross-check. Passing source tests or an APK build does not claim a full physical-device or paid-provider acceptance test.

## 20 December cross-audit remediation

- **ONNX Runtime JNI/R8:** added keep rules for JNI-resolved wrapper classes. The release contract rejects renamed classes and checks required descriptors in minified APK DEX.
- **ONNX Runtime telemetry:** removes `ai.onnxruntime.TelemetryInitializer` from the merged manifest and sets `ORT_DISABLE_TELEMETRY=1` before ORT initialization. A device network capture remains required.
- **Local Agent native tools:** approval preserves the pending native conversation until ToolResponse is sent. Dismissal closes the unresolved session and rebuilds from persisted chat history. Approval-threshold and reset regression tests were added.
- **AI Erase lifecycle:** navigating away clears review bitmap and pending-review metadata. Late cancellation handlers no longer restore an obsolete cancellation error.
- **MediaStore/operation state:** API 26–28 policy requests READ and WRITE storage access for legacy writes; OperationJobStore no longer performs synchronous SharedPreferences commit/check on the caller.
- **Colab media contracts:** PiP ffprobe requests include stream tags and display-matrix rotation; FFmpeg 8 test fixture creates real rotation metadata. Video multipart cap is 192 MiB for a 120 MiB base video plus optional 60 MiB overlay/audio. Inpainting runs on a padded mask crop and composites only reviewed pixels; response is lossless PNG, with explicit 413 when output exceeds 40 MiB.
- **Release CI:** explicit NDK/CMake pinning, FFmpeg/Pillow contract test execution, ONNX minified APK/manifest check, and private 14-day R8 mapping artifact.
- **Memory diagnostics:** device memory class/low-RAM profile, Java heap, native heap and process PSS are logged in app-owned diagnostics.

## Verification status for code checkpoint

Android verification run [#674](https://github.com/samredwings/Aura-AI-Gallery/actions/runs/50616139941) was queued for code checkpoint `73fd446e8c47b9b662bbeb96d7aec14435b26fce` when this document was reconciled. The earlier run for `693804c177b482d416cb7f3b0396a41edd166d97` passed the Colab contract stage and passed Android compile, unit tests, lint, Roborazzi and universal debug APK verification; its minified release step was still running at that time. Do not mark the current checkpoint fully green until its own run completes.

## Implemented in this change set

- **Video Studio mask coordinates:** mask rasters are generated at encoded source-frame dimensions, not the scaled preview dimensions. Preview stroke points are mapped back through the display-matrix rotation. Source frame limits are checked against the Colab endpoint before submission. The Colab 413/422 errors now include the relevant size/duration/mask constraints.
- **Video rotation regression:** an Android instrumentation fixture uses a color-coded rotated MP4. The API 35 probe confirms encoded dimensions `640×360`, reported rotation `270°`, and a returned preview frame `720×1280`; its color-quadrant assertions validate the inverse preview-to-source mapping.
- **AI Erase review:** generated output is held for review before any MediaStore write. The user can compare with the original, discard/refine, or explicitly save. Brush/detect/engine controls are disabled while processing and while the result is pending review.
- **Freeform photo crop:** draggable crop corners operate within the fitted image frame. Selection geometry is normalized, validated, mapped to source pixels after orientation/rotation and included in edit-version metadata.
- **Shared operation history:** Agent turns/actions, AI Erase, Video Studio and image generation write bounded durable job history. Unfinished work is recorded as interrupted after process restart and is never replayed.
- **Duplicate review:** successful gallery refreshes schedule unique background exact/perceptual hashing while charging. Review now allows multiple copies to be kept per group, and thumbnail load failures show a retry state.
- **Image-to-video:** Image Studio includes a separate I2V mode. It requires an explicitly selected source photo and confirmation before upload, discovers the current Fal provider mapping from the Hugging Face Hub, uses the authenticated Fal queue, tracks status, streams the MP4 to cache (not a large in-memory byte array), validates the MP4 header, saves a new video in Movies/Aura AI Generated, and records the edit lineage. EXIF orientation is applied before source-image preparation.

## Verification recorded

- Clean baseline: `testDebugUnitTest` and `lintDebug` passed before edits.
- Final feature unit suite and lint: passed during implementation.
- Colab video tracking contract test: passed.
- Colab security contract tests: 10 passed.
- Kotlin integrity checks: passed.
- `git diff --check`: passed.
- API 35 Android instrumentation on the rotated-video fixture: passed after confirming the platform-reported rotation/frame orientation.
- Final post-streaming `testDebugUnitTest`, `lintDebug`, `assembleDebug` and `assembleRelease`: passed.
- The release artifact is the project's unsigned release APK; signing remains governed by `docs/RELEASE_SIGNING.md`.

## Still requires external / target-device validation

- Run text-to-image and image-to-video end-to-end with a real Hugging Face token that has Inference Providers permissions and available provider credits. The queue/provider URL flow has not been exercised against a paid live request in this change set.
- Validate the full app interaction flows on the target realme RMX5303 (low-memory model lifecycle, keyboard/IME layout, long video exports, brush behavior, and real library permissions). Emulator verification is not a substitute for this.
- Face-following overlays, multi-track audio mixing, captions, transitions and arbitrary timeline composition are not part of the current Video Studio. Supported operations are text removal/replacement, lighting, restore/enhance/upscale, selected-range speed ramp, full-video soundtrack replacement and picture-in-picture overlay.
- Additional photo-editor ideas such as stickers, full filter packs and advanced face-retouch controls also remain separate work; they are not exposed as implemented features.
