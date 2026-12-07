# Gallery scroll investigation — 2026-12-07

## Scope and environment

- Revision tested: current `main` at `b1e72c3` (workspace was clean before this report).
- Android 15 / API 35 Pixel 9 virtual device, 2.4 GB RAM.
- Display override reports 60 Hz / 16.67 ms presentation deadline; virtual display is 338 × 760 logical pixels and the app surface is 1080 × 2424.
- MediaStore seeded with 1,000 disposable 320 × 240 synthetic JPEGs.
- Repeated paired upward/downward ADB swipes. `dumpsys gfxinfo` and the app's `PerformanceMetrics` telemetry were used. This is a virtual-device result, not physical-device acceptance.

## Measurements

| Run | Grid tile image path | Frames | Janky frames | Jank % | 50th | 90th | 95th | 99th |
|---|---|---:|---:|---:|---:|---:|---:|---:|
| Initial baseline | Coil `AsyncImage` | 390 | 182 | 46.67% | 44 ms | 57 ms | 57 ms | 65 ms |
| Placeholder control (temporary, reverted) | Solid tile placeholder, no image request | 462 | 132 | 28.57% | 31 ms | 53 ms | 57 ms | 73 ms |
| Matched baseline repeat | Coil `AsyncImage` | 532 | 262 | 49.25% | 46 ms | 61 ms | 65 ms | 73 ms |
| Fixed Coil request 256×256 (temporary, reverted) | Coil with explicit 256 px request | 527 | 249 | 47.25% | 46 ms | 57 ms | 61 ms | 69 ms |

Initial gallery instrumentation also recorded:

- Cold start to first gallery content: 1,782 ms (1,000 items)
- Heap after first content: approximately 20.17 MB
- MediaStore refresh: 1,035 ms
- Scroll peak heap sample: approximately 17.49 MB (separate scroll telemetry run)

## Interpretation

1. The gallery has a real, severe virtual-device frame pacing problem under this scripted 1k-item scroll: matched baseline repeat measured 49.25% janky frames and 65 ms p95.
2. The placeholder control's lower jank rate suggests image loading/painting contributes to the observed cost, but run-to-run frame counts and virtual GPU behavior mean it is only a diagnostic signal, not proof of a single bottleneck.
3. Explicitly requesting 256×256 from Coil changed jank by only 2 percentage points (49.25% to 47.25%), with the median unchanged at 46 ms. That is not a defensible optimization; the experiment was reverted.
4. No behavior/code optimization is retained. Guessing at cache size, list structure, or image loader configuration without a trace would risk regressions and would not meet the measured-before/after standard.
5. The sandbox's `gfxinfo` reports slow issue-draw-command counts closely matching janky frames; UI-thread-slow counts are also substantial. Virtual GPU timing values from `gfxinfo` are not reliable in this container. A representative physical device and a Perfetto/Android Studio system trace are needed to separate Compose issue/draw work, image decode/upload, and emulator renderer overhead.

## Reproduction outline

1. Build/install debug APK and grant media access.
2. Seed 1,000 images in `Pictures/AuraBench1000` and ensure MediaStore indexes them.
3. Launch the gallery, wait 8 seconds for first content and warmup.
4. Reset `adb shell dumpsys gfxinfo ai.sakana.aura.gallery`.
5. Execute eight paired `adb shell input swipe` upward/downward sequences with 300 ms pauses.
6. Capture `adb shell dumpsys gfxinfo ai.sakana.aura.gallery` and compare jank, frame percentiles, UI-thread slow count, and slow issue-draw count.
7. Keep test device resolution, refresh rate, fixture sizes, and swipe script identical for comparisons.

## Decision

**No performance patch accepted yet.** Next required evidence: Perfetto/Android Studio trace on a representative physical device (preferably 60 Hz and 120 Hz), then isolate UI-thread issue/draw and image decode/upload before trying one narrowly scoped fix. Re-run the same benchmark and all app tests after any implementation change.


## Perfetto trace follow-up (same 1k-item emulator, 2026-12-07)

A successful 18-second Perfetto trace was captured with ftrace graphics/view/scheduler/frequency categories, SurfaceFlinger frame timeline and GPU memory data sources. Trace file was 33.5 MB. Trace Processor attributed the app PID and RenderThread slices:

- Main app thread: 0.94 s scheduled CPU time across trace; 582 `traversal` / `draw-VRI[MainActivity]` slices with about 12.18 s cumulative duration (overlapping frame spans, not CPU time); `postAndWait` cumulative 12.02 s.
- RenderThread: 9.68 s scheduled CPU time; 549 `eglSwapBuffersWithDamageKHR` slices, 11.47 s cumulative; 549 `rcCreateSyncKHR encode` slices, 8.18 s cumulative; `dequeueBuffer`/flush also appear frequently.
- GPU completion thread has 1.30 s cumulative `waitForever` slices.
- Frame timeline tables contain 1,122 actual and 1,121 expected slices.
- Subsequent `gfxinfo` sample: 2,460 frames, 1,169 janky (47.52%), median 44 ms, p90 57 ms, p95 61 ms, p99 69 ms; 596 slow UI-thread frames, 1,169 slow issue-draw-command frames, and only 3 slow bitmap uploads.

### Updated diagnosis

The trace strongly points to the emulator's graphics/GL submission and buffer-swap backpressure as a major confounder: long RenderThread EGL swap/encoder slices, main-thread `postAndWait`, and the virtual renderer reports `Pipeline=Skia (OpenGL)` / `ro.hardware.egl=emulation`. It does **not** establish that the same jank occurs on physical Android hardware, nor does it exonerate Compose/image loading. The very low slow-bitmap-upload count argues against bitmap upload being the dominant measured category in this run.

**Engineering decision remains no production optimization based solely on emulator numbers.** Collect a matched Perfetto trace on a physical 60 Hz device and profile Compose main-thread work there. If physical trace shows expensive lazy-grid composition/layout or main-thread draw, optimize those measured spans; if RenderThread/driver stalls dominate there too, then evaluate image texture count/size and tile rendering with controlled A/Bs. The prior 256px Coil request trial was negligible and reverted.
