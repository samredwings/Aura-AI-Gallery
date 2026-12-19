# Aura AI Gallery — Remaining Workflow Implementation Status

**Date:** 20 December 2026  
**Working branch:** `main`  
**Base revision:** `dbd18e1473a4d0e3bbba1a19741ef73f0cfecd46`

This document records the source changes made after the 18 December reliability repair plan and the 20 December implementation cross-check. Passing source tests or an APK build does not claim a full physical-device or paid-provider acceptance test.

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

- Run I2V end-to-end with a real Hugging Face token that has Inference Providers permissions and available provider credits. The provider mapping is live in the public Hub API, but no paid generation was initiated in this change set.
- Validate the full app interaction flows on the target realme RMX5303 (low-memory model lifecycle, keyboard/IME layout, long video exports, brush behavior, and real library permissions). Emulator verification is not a substitute for this.
- The broader proposed video-editor roadmap (picture-in-picture composition, face-following overlays, audio-track replacement/mixing and speed ramps) is not represented as complete by this implementation. The current Video Studio still focuses on range-based text reconstruction, lighting, restore, enhance and upscale.
- Additional photo-editor ideas such as stickers, full filter packs and advanced face-retouch controls also remain separate work; they are not exposed as implemented features.
