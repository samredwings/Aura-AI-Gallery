# M1 physical-device performance validation

This check is still required. CI verifies compilation, tests, Room migrations and APK publication; the GitHub-hosted API 35 emulator does not establish real-device scroll performance.

## Acceptance target

The M1 roadmap target is **at least 95% of sampled Library-grid frames completed within 16 ms** while scrolling a library of 1,000 or more real device photos/videos. Also record cold start, MediaStore refresh time and peak heap. A result from an emulator using SwiftShader must be labelled emulator-only.

## Prerequisites

- A representative Android phone with USB debugging enabled and the screen unlocked.
- Android Platform Tools (adb) installed and available on PATH.
- Latest verified artifact: [Android verification run #255](https://github.com/samredwings/Aura-AI-Gallery/actions/runs/46466096625), artifact `aura-gallery-debug-apk-255` (152,009,849 bytes; expires 14 December 2026).
- At least 1,000 indexed media items on the test device. Grant full photo/video access when prompted; limited Photo Picker selection is not a full-library scale test. Keep the Library filter on **All media** during the benchmark.

## Run

From the repository root, connect one device and run:

    bash tools/benchmark-gallery-scroll.sh /path/to/app-debug.apk

The script installs the APK without clearing app data, opens Aura, pauses for permission/library setup, performs 100 downward and 100 upward grid swipes, saves the complete log to the system temporary directory and passes it to the separately tested AWK analyzer (`tools/analyze-gallery-scroll.awk`). Each sample carries the active grid item count, so the script fails when any recorded sample lacks a count or the minimum observed grid count is below 1,000. It also exits non-zero when no frame samples are found or fewer than 95% of frames are within 16 ms.

For multiple connected devices, select one explicitly:

    ANDROID_SERIAL=DEVICE_SERIAL bash tools/benchmark-gallery-scroll.sh /path/to/app-debug.apk

Optional environment settings:

- AURA_BENCHMARK_SWIPES=100 sets swipes per direction.
- AURA_BENCHMARK_MIN_MEDIA_ITEMS=1000 sets the minimum active grid size required for acceptance.
- AURA_BENCHMARK_SWIPE_DURATION_MS=450 sets gesture duration.
- AURA_BENCHMARK_WAIT_SECONDS=12 sets the initial launch wait.
- AURA_BENCHMARK_LOG=/path/to/result.log sets the log destination.
- AURA_SKIP_INSTALL=1 benchmarks the already-installed build.

## Evidence to retain

For every device/API combination, keep the full log and record manufacturer/model, Android release/API level, library item count, build variant, cold-start time, MediaStore refresh duration, frame count, within-16-ms percentage and peak heap. Run at least three passes after the first warm-up pass. Do not average debug and release results together. The M1 gate stays open until the required target is met on representative hardware and the permission matrix (API 33, 34 and 36) is verified.
