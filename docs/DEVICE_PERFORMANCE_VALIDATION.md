# M1 physical-device performance validation

This acceptance task is still open. GitHub Actions verifies compilation, unit tests, lint, APK assembly, Room migrations and debug APK publication. The API 35 emulator is useful for functional instrumentation; emulator/SwiftShader results do not establish real-device scrolling performance.

## Acceptance target

The M1 target is at least 95% of sampled Library-grid frames completed within 16 ms while scrolling at least 1,000 real device media items. Also record cold start, MediaStore refresh duration and peak heap. The API matrix must include Android API 33, 34 and 36; API 35 emulator coverage does not replace these checks.

## Current build artifact

The latest verified source revision is [`a835d16876286d91709f24572d802f2d96a52533`](https://github.com/samredwings/Aura-AI-Gallery/commit/a835d16876286d91709f24572d802f2d96a52533). [Android verification run #406](https://github.com/samredwings/Aura-AI-Gallery/actions/runs/48819649716) passed on this exact commit, including compile/tests/lint, debug and minified-release APK assembly, Room schema/migration checks and API 34/36 instrumentation. It uploaded universal and ARM64-only debug APK artifacts as ZIPs with 14-day retention. The CI success does not close physical-device performance or interactive API 33/34/36 permission acceptance.

Download the desired APK ZIP from run #406's **Artifacts** section, extract the APK, and follow the benchmark steps below. Do not use a stale artifact from an earlier run when recording acceptance evidence.

## Prerequisites

- A representative Android phone with USB debugging enabled and the screen unlocked.
- Android Platform Tools (adb) installed and available on PATH.
- A debug APK downloaded from the latest completed main-branch Actions run.
- At least 1,000 indexed media items on the test device.
- Full media access granted for the scale test. Limited Photo Picker selection does not test a full-library scan.
- Library filter set to All media during the benchmark.

## Run

From the repository root, connect one device and run:

    bash tools/benchmark-gallery-scroll.sh /path/to/app-debug.apk

The script installs the APK without clearing app data, opens Aura, pauses for permission/library setup, performs a 20-down/20-up warm-up (excluded from scoring), then captures three independent measured passes of 100 downward and 100 upward grid swipes each. It preserves cold-start/scan diagnostics from the launch log, clears warm-up frame samples, and appends a pass marker plus that pass's frame metrics to the saved log.

Each frame sample records the active grid item count. The analyzer ignores unmarked/warm-up samples, requires frame metrics in all three measured passes, fails if any sample is missing its media count, rejects a minimum observed grid count below 1,000, and requires at least 95% of all measured frames to complete within 16 ms.

For multiple connected devices, select one explicitly:

    ANDROID_SERIAL=DEVICE_SERIAL bash tools/benchmark-gallery-scroll.sh /path/to/app-debug.apk

Optional environment settings:

- AURA_BENCHMARK_SWIPES=100 — swipes per direction, per measured pass.
- AURA_BENCHMARK_PASSES=3 — independent measured passes; values below three are rejected.
- AURA_BENCHMARK_WARMUP_SWIPES=20 — warm-up swipes per direction, excluded from scoring.
- AURA_BENCHMARK_MIN_MEDIA_ITEMS=1000 — minimum active grid size.
- AURA_BENCHMARK_SWIPE_DURATION_MS=450 — gesture duration.
- AURA_BENCHMARK_WAIT_SECONDS=12 — initial launch wait.
- AURA_BENCHMARK_LOG=/path/to/result.log — log destination.
- AURA_SKIP_INSTALL=1 — benchmark the already-installed build.

## Evidence to retain

For every device/API combination, keep the full log and record:

- Manufacturer and device model.
- Android release and API level.
- Library item count and media mix.
- APK commit/run and build variant.
- Cold-start time and MediaStore refresh duration.
- Total frame sample count and percentage within 16 ms.
- Peak heap and any crash, dropped-frame or thermal symptoms.

The benchmark enforces one warm-up pass followed by at least three independently marked measured passes. Do not combine debug and release results. The acceptance gate remains open until the 95% target is met on representative physical hardware and interactive permission behavior is verified on API 33, 34 and 36. Local-model RAM/app-heap/ABI eligibility is a separate gate; see [model device compatibility](MODEL_DEVICE_COMPATIBILITY.md).

## Latest repeat — 13 December 2026 (emulator only)

The latest 1,001-item API 35 x86_64 emulator measurement is recorded in [the 13 December benchmark report](performance/scrolling-1000-items-2026-12-13.md). It failed the 95% within-16-ms gate (0.00% across 2,146 sampled frames), cold start was 6,962 ms and the initial MediaStore scan was 5,846 ms. Peak Java heap was 16.03 MiB. This is not physical-device acceptance; the earlier Perfetto investigation identified emulator software-rendered buffer swapping as a major confounder.

The scan's `item_count_after=0` value in that captured run was a stale `StateFlow` snapshot, not an empty database. The follow-up code reads the available/non-Trash count directly from Room and adds DAO regression coverage. Re-run the benchmark after that change before using scan item-count telemetry again.

## Existing measurement record — emulator only

Recorded API 35 / SwiftShader measurements:

| Measure | Target | Observed | Interpretation |
|---|---:|---:|---|
| Cold start to first visible gallery content | Under 2 s | 2,025 ms in an earlier run; about 1,910 ms in one later observation | Initial run missed; later result needs repeatability |
| MediaStore load for 1,001 images | Under 5 s | 1,063 ms | Within target for that emulator observation |
| Incremental refresh for 10 new items | Under 500 ms | Not isolated | Not measured |
| Scroll frames within 16 ms | At least 95% | 54.4% janky frames; 46 ms median in optimized run, about 55% / 46 ms baseline | Did not meet target; software-rendered emulator only |
| Heap after scan | Under 128 MB | 14.1 MB used heap | Within target for that observation |
| Peak heap while scrolling | Under 256 MB | 9.56 MB peak used heap | Within target for that observation |

A prior Choreographer interval metric reported 0.0% within 16 ms; it measured vsync callback cadence rather than actual render duration and is superseded. The current benchmark uses Android FrameMetrics.TOTAL_DURATION and the ADB analyzer.

## Automated Android API compatibility matrix

The android-api-matrix GitHub Actions job runs the complete connected instrumentation suite on API 34 and 36 emulators after the primary API 35 verification job, one emulator at a time. A repository-wide Actions concurrency group also prevents separate workflow runs from competing for emulator capacity. The initial API 33 emulator attempt did not reach Gradle tests: the emulator repeatedly failed to report boot completion and its ADB/settings service exited with a broken pipe. API 33 permission-policy resolution remains covered by the main pure MediaPermissionPolicyTest unit suite (along with legacy API 32 and selected-media API 34+ cases). Do not interpret that unit coverage as interactive API 33 permission acceptance.

This automated matrix is compatibility regression coverage, not a substitute for interactive permission acceptance. The open device acceptance still requires verifying the actual permission prompt, partial-photo picker, denial/repeated-denial settings route, revocation and re-grant behavior on representative API 33/34/36 devices. Record those results below when performed.

## Version-restore instrumentation record

On 6 December 2026, the complete 34-test connected instrumentation suite passed on an Android 15 / API 35 Pixel 9 emulator. This includes MediaEditorExporterMediaStoreTest and MediaVersionRestorerMediaStoreTest. The restore test verified that the restored row is published (IS_PENDING=0), contains bytes identical to the selected prior derivative, leaves both the original and prior derivative byte-identical, and adds a RESTORE_VERSION row to Room history. The debug APK also installed and launched without a fatal app exception. Physical-device and user-driven viewer acceptance remain open.

## EXIF orientation export record

The API 35 MediaStore instrumentation suite also runs MediaEditorExporterExifOrientationTest. It creates an asymmetric JPEG with EXIF orientation 6 (90° clockwise), applies an additional 90° editor rotation, and verifies the exported pixels equal the composed 180° result, retain the expected 120×80 geometry, and carry ORIENTATION_NORMAL. The test passed on the Android 15 / API 35 Pixel 9 emulator. Unit tests separately cover all eight EXIF orientation transforms. AI Erase, scene recognition and dHash use an ownership-transferring helper that recycles the raw decoded bitmap after creating the oriented copy, including when transform creation throws; normal orientation preserves caller ownership. API 35 instrumentation verifies both the transform output and the ownership-transfer contract. This does not replace testing mirrored/rotated source images and optional edit metadata across a varied physical-device corpus. The same shared transform is also used by AI Erase image loading, scene recognition and perceptual duplicate thumbnails. PerceptualHashExifOrientationTest verifies that an EXIF-rotated image and the same content with physically rotated pixels produce the same dHash; it passed on the API 35 Pixel 9 emulator. The full connected suite now passes 36/36. ExifOrientationTransformMediaTest checks actual bitmap dimensions and exact six-color pixel ordering for all eight EXIF orientation states on API 35; all cases passed. The full connected suite now passes 37/37.

## Permission coverage record

Android 15 / API 35 Pixel 9 emulator smoke testing covered full access, partial selection, denial, repeated-denial routing to app settings, full revocation, re-grant and album navigation. API 33, 34 and 36 runtime acceptance remains open. Keep permission results separate from physical performance results.

## Analysis hang regression notes

- Initial library analysis samples at most three evenly spaced frames per eligible video; it does not extract one frame per second.
- Videos above 500 MB or ten minutes are skipped and counted separately from inference failures, avoiding repeated worker retries for expected exclusions.
- Room / WorkManager progress is persisted every five processed library items and at completion, rather than on every item.
- On a physical device, profile a mixed library with large photos, short clips, 5–10 minute clips and excluded long/large videos. Record peak Java/native heap, thermal state, time per media item and whether scrolling remains responsive while analysis runs.
