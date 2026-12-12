# 1,001-item Library scroll benchmark — 13 December 2026

**Result: failed the M1 frame-time target.** This is an emulator-only diagnostic run, not physical-device acceptance.

## Build and device

- Source used for the measured app: [`2e3e2d070fecf27564ef16f6a1ca57682c636a15`](https://github.com/samredwings/Aura-AI-Gallery/commit/2e3e2d070fecf27564ef16f6a1ca57682c636a15).
- Build: local universal debug APK, built from the above source before the refresh-count telemetry correction described below.
- Runtime: Android 15 / API 35 x86_64 Google emulator (`emu64xa`), 1080×2424 at 420 dpi, 60 Hz; reported RAM approximately 2.59 GB.
- Corpus: 1,000 disposable 320×240 JPEGs in `Pictures/AuraBench1000/`, plus one pre-existing item. The active grid reported 1,001 items throughout the measured scroll samples.
- Gesture sequence: 100 downward and 100 upward swipes using the repository benchmark script, 450 ms swipe duration, with the benchmark's normal settle pauses. The only temporary script change bypassed its interactive Enter prompt; sampling, gestures, thresholds and analyzer were unchanged.
- Samples: 48 frame-metric intervals; 2,146 frames in total.

## Results

| Measure | Acceptance target | Observed | Result |
|---|---:|---:|---|
| Active grid size | At least 1,000 | 1,001 | Pass |
| Frames completed within 16 ms | At least 95% | 0 / 2,146 (0.00%) | **Fail** |
| Frames within Android frame deadline | Diagnostic only | 898 / 2,146 (41.85%) | Poor |
| Cold start to first visible gallery content | Under 2,000 ms | 6,962 ms | **Fail** |
| Initial MediaStore scan duration | Under 5,000 ms | 5,846 ms | **Fail** |
| Peak measured Java heap while scrolling | Under 256 MiB | 16,808,384 bytes (16.03 MiB) | Pass |
| Incremental refresh with a controlled number of new items | Under 500 ms | Not isolated | Not measured |

No `FATAL EXCEPTION` marker appeared in the captured benchmark log. This one run is not a warm-up plus three measured passes and must not be used as a physical-device acceptance record.

## Measurement correction

The initial scan log from this run reported `item_count_after=0` even though later frame samples reported 1,001 active grid items. The scan logger read `mediaItems.value` immediately after the Room transaction; its `StateFlow` collector had not yet received the updated Room query result. This made the count a stale UI snapshot, not a reliable database count.

The follow-up implementation adds `MediaItemDao.countAvailableNotTrashed()` and reads the count directly from Room before and after refresh. `MediaItemDaoTest.availableMediaCountExcludesUnavailableAndTrashedRows` verifies that unavailable and trashed rows are excluded. A new run is required to capture a correct `item_count_after` and to reassess scan timing after this instrumentation-only correction.

## Interpretation and next evidence

- The run does **not** meet the 95% within-16-ms target. Do not mark M1 complete.
- Earlier API 35 Perfetto work attributed much of the emulator's cost to its software-rendered Skia/OpenGL buffer-swap path. This repeat is consistent with poor emulator frame timing, but does not identify the cause on a physical phone. Do not make speculative LazyGrid/Coil changes from this result alone.
- Run the documented benchmark on representative physical ARM64 hardware after a warm-up, with at least three measured passes. Capture a Perfetto trace if frame timing remains poor. Keep device/API, media mix, source SHA, build variant, cold start, Room refresh count/time, frame counts, heap and thermal state with the evidence.
- API 33/34/36 interactive permission acceptance remains a separate open gate.

## Artifact sizing check

A release AAB built from the same local source tree was 224,435,750 bytes. BundleTool 1.18.1 estimated device-specific APK delivery sizes of 64,191,712 bytes for the API 35 x86_64 emulator and 59,036,826 bytes for a representative arm64-v8a device spec. The corresponding universal release APK was approximately 273 MiB because it contains three ABI copies of native AI runtimes. These are local BundleTool estimates, not Play Console delivery measurements or signed-release evidence.

## Cleanup

The exact `Pictures/AuraBench1000/` MediaStore selection was deleted after measurement, and a follow-up query returned zero rows. The temporary seeder test and non-interactive benchmark wrapper were removed from the working tree; neither is part of the application source.
