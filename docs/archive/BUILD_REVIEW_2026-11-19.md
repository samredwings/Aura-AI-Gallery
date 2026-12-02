# Android Build Review — 19 November 2026

> Historical snapshot review only. This report records the implementation and verification state of the 19 November branch snapshot; it is not a current source audit, release status or backlog. Later work on main materially expanded the app. Use ../../README.md, ../../ROADMAP.md and ../PROJECT_PLAN.md for current status.

## Scope of the original review

- Repository: samredwings/Aura-AI-Gallery
- Historical branch: android/rebuild-m1 (not a live remote branch)
- Reviewed source revision: fa11d469a462fc298256764686169923ec861ebd
- Android package: ai.sakana.aura.gallery

## Verification on the reviewed snapshot

| Check | Result |
|---|---|
| ./gradlew --no-daemon clean :app:check :app:testDebugUnitTest :app:assembleDebug :app:assembleRelease --stacktrace | PASS; 38.9 seconds; 130 actionable tasks |
| ./gradlew --no-daemon :app:testDebugUnitTest --rerun-tasks | PASS; 9 tests, 0 failures, 0 errors, 0 skipped |
| Android Lint | PASS; 0 errors, 19 warnings |
| Debug APK | Built; 19 MB; package ai.sakana.aura.gallery; version 0.1.0; min SDK 26; target SDK 36 |
| Release APK | Built; 1.9 MB; unsigned |

The sandbox build used Temurin JDK 21. The committed GitHub workflow was intended to target JDK 17, so the local build alone did not verify the CI toolchain.

## CI failure and correction on that snapshot

The preceding GitHub Actions run failed before Gradle was invoked. The Android SDK setup action's default package list included the obsolete SDK package tools alongside platform-tools. The SDK manager reported that it could not find tools and exited with code 1.

The workflow was corrected to request platform-tools explicitly. That change was intended to avoid the obsolete default package and allow Gradle verification to run.

## Functional findings on 19 November

The reviewed source snapshot had these limitations at that time:

- The MediaStore source queried MediaStore.Images only; video indexing was not implemented in that snapshot.
- The People destination was a placeholder; face-identity embeddings, person clustering and scene/AI Set grouping were not yet implemented in that snapshot.
- The editor exposed local preview adjustments, but export/save was not implemented in that snapshot.
- Optimize displayed indexed-photo/storage information; exact or perceptual duplicate scans were not implemented in that snapshot.
- Cloud backup and background upload were not implemented in that snapshot.

These findings remain valid as a historical description of the reviewed revision. They must not be repeated as descriptions of current main.

## Later implementation on main

Subsequent commits added substantial functionality. At the 1 December 2026 documentation reconciliation, current main included:

- MediaStore photo and video support, Photo Picker import and permission-aware media visibility.
- Local scene embeddings, sampled video-frame features, AI Set suggestions and user-managed AI Sets.
- ML Kit face detection, aligned SFace embeddings, repeated-person suggestions and user actions to save, rename, merge, split and remove People groups.
- SHA-256 exact duplicate detection, perceptual-hash similarity candidates, duplicate review and recoverable Trash actions.
- Room-backed edit history and non-destructive tone export to a separate MediaStore derivative.
- Aura Local Agent with Qwen3 0.6B, an allowlisted action parser, local skill guidance, continuation suggestions and recoverable trash/restore actions.
- AI Erase with brush masks, on-device OCR region suggestions and local LaMa inpainting saved as a new media version.
- Room schema version 11, an authentic v7 migration baseline, and CI checks for current schema exports and schema drift.

Implementation is not equivalent to acceptance. Recognition quality, AI Erase quality on diverse real photos, full export/revert, API 33/34/36 permission acceptance, physical-device performance and the full security review remain open. Cloud backup remains parked.

## Current build and validation references

- Current project status and milestone gates: ../../README.md and ../../ROADMAP.md.
- Architecture, schema and build baseline: ../PROJECT_PLAN.md.
- Physical-device benchmark procedure: docs/DEVICE_PERFORMANCE_VALIDATION.md.
- Latest verified GitHub Actions verification as of the 1 December documentation refresh: [run #259](https://github.com/samredwings/Aura-AI-Gallery/actions/runs/46505240376). It passed all configured steps, including API 35 migration instrumentation, and published `aura-gallery-debug-apk-259`.

Do not use this 19 November review to determine whether a current feature is implemented or whether a current build has passed.
