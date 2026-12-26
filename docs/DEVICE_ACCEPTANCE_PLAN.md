# Device and product acceptance plan (AURA-11)

**Status as of 24 December 2026:** AURA-11 protocol and evidence tooling are merged on main at `279c326cc26be91660c98c2781c697b60b45fc00`; evidence-validator, device-snapshot and gfxinfo analyzer tests passed in supply-chain run #9, and Android instrumentation passed in run #719. No physical-device, paid-provider, live Colab, network-capture, accessibility, second-device backup/restore or signed-release acceptance has been performed. The historical API 35 emulator benchmark remains unchanged and failed its target: `docs/performance/scrolling-1000-items-2026-12-13.md` records 0/2,146 frames within 16 ms. It is not physical-device evidence.

Labels used below: **Implemented** means a script/schema exists; **CI-executed** means its test was run in CI; **Manual/external** means a human operator, physical phone, account or provider session is required. A generated report is not proof that a device test ran.

## PERF-01 — Gallery scrolling with at least 1,000 items

### Acceptance protocol (physical ARM64 device)

1. Select a representative supported device and record manufacturer/model, Android API, RAM, display size/density, refresh rate, app commit SHA, build variant and APK SHA-256. Use the unsigned release APK for performance acceptance; do not include signing material.
2. Prepare at least 1,000 local media items (include images and videos). Keep the corpus disposable and avoid personal media. Confirm Aura's Library filter is **All media** and the visible count is at least 1,000.
3. Start cool: thermal status must be `NONE` before each trial. Record battery, ambient conditions if known and refresh rate. Do not compare results collected while thermally throttled.
4. Capture a start snapshot:

   ```bash
   SHA="<40-character-app-commit-sha>"
   APK="app/build/outputs/apk/release/app-release-unsigned.apk"
   mkdir -p build/acceptance
   python3 tools/acceptance/capture_device_snapshot.py \
     --app-sha "$SHA" --build-variant release-unsigned \
     --stage start --output-dir build/acceptance
   ```

5. Perform **three independent physical-device trials**. Each invocation of `benchmark-gallery-scroll.sh` performs its own warm-up (default 20 down + 20 up swipes) followed by three measured passes (default 100 down + 100 up swipes per pass). The script rejects fewer than three measured passes and enforces the 1,000-item minimum. Capture one raw Android `gfxinfo framestats` dump for the complete trial:

   ```bash
   PKG=ai.sakana.aura.gallery
   for trial in 1 2 3; do
     adb shell dumpsys gfxinfo "$PKG" reset
     AURA_BENCHMARK_LOG="build/acceptance/perf-trial-${trial}.log" \
       bash tools/benchmark-gallery-scroll.sh "$APK"
     adb shell dumpsys gfxinfo "$PKG" framestats \
       > "build/acceptance/gfxinfo-trial-${trial}.txt"
     python3 tools/acceptance/capture_device_snapshot.py \
       --app-sha "$SHA" --build-variant release-unsigned \
       --stage "trial-${trial}" --output-dir build/acceptance
     # Cool the device back to thermal status NONE before the next trial.
   done
   adb shell dumpsys gfxinfo "$PKG" framestats \
     > build/acceptance/gfxinfo-final.txt
   python3 tools/acceptance/capture_device_snapshot.py \
     --app-sha "$SHA" --build-variant release-unsigned \
     --stage end --output-dir build/acceptance
   ```

   `benchmark-gallery-scroll.sh` pauses for operator confirmation after launch. Grant full media access and wait until the complete Library grid has loaded before pressing Enter. Do not change the corpus or filter between trials.

6. Calculate per-trial frame-time distribution from the three raw dumps. Preserve all raw logs:

   ```bash
   python3 tools/acceptance/analyze_gfxinfo_framestats.py \
     build/acceptance/gfxinfo-trial-1.txt \
     build/acceptance/gfxinfo-trial-2.txt \
     build/acceptance/gfxinfo-trial-3.txt \
     --out build/acceptance/gfxinfo-summary.json
   ```

   The analyzer uses nearest-rank percentiles over `FrameCompleted - IntendedVsync` (milliseconds) from Android's `dumpsys gfxinfo framestats` CSV. It emits p50/p90/p95/p99, min/max, frame count and `gfxinfo_within_16ms_pct` / `gfxinfo_jank_pct` for each trial. These names deliberately distinguish gfxinfo's frame interval from Aura's `FrameMetrics.TOTAL_DURATION` aggregate used for the product's 95% gate; record both, and use the FrameMetrics value for the pass/fail decision. For unexplained regressions or disagreement between the two measures, capture a Perfetto trace rather than guessing at the cause.

7. For each trial, copy the corresponding Aura `PERF metric=scroll_jank` aggregate values from `perf-trial-N.log`, the matching percentile row from `gfxinfo-summary.json`, and Java heap/native heap/total PSS from `perf-01-trial-N.json` into the evidence JSON. Use the `trial-N` snapshots, not one aggregate memory sample for all three runs. Record UTC start/end timestamps and start/end thermal states. The three measured passes inside each trial are already marked `AURA_BENCHMARK_PASS` in the raw log.
8. Validate the completed evidence:

   ```bash
   python3 tools/acceptance/validate_evidence.py evidence/perf-01.json
   ```

### Pass criteria

- Physical device only; at least 1,000 indexed Library items for every measured sample.
- Three independent warmed trials; each trial contains all three internal measurement passes.
- At least 95% of Aura `FrameMetrics` samples complete within 16 ms in every trial.
- Record gfxinfo p50/p90/p95/p99 and jank percentage for every trial; percentile order must be monotonic.
- Start thermal status is `NONE`; end status is `NONE` or `LIGHT`. Any unknown status is not a pass.
- Record Java heap, native heap and total PSS for each trial, plus raw start/end `dumpsys meminfo`, thermal and display output.
- On 90/120 Hz devices, record refresh rate and retain the 16 ms product target as well as the Android frame deadline metric. Do not silently replace the 16 ms gate with a refresh-rate-relative threshold.

## MEM-01..04 — Low-memory and reclaim behavior (manual)

Use devices from the supported-device matrix and record the actual RAM; do not invent a minimum RAM budget.

- **MEM-01 model lifecycle:** load and unload the local Agent model ten times. Capture PSS/native heap before, during and after; investigate sustained growth rather than treating one noisy sample as a leak.
- **MEM-02 long export under pressure:** export a long video while applying controlled memory pressure. On Android API 33, `am send-trim-memory` can be used with the running PID and a supported trim level. On API 34 and later, do not rely on `TRIM_MEMORY_RUNNING_MODERATE`, `RUNNING_LOW` or `RUNNING_CRITICAL` callbacks: Android documents that apps are not notified of these running trim levels from API 34. Use a repeatable OS-level low-memory/reclaim scenario on API 34/36, capture memory/thermal state, and confirm the export either completes or fails cleanly without leaving an app-created pending MediaStore row.
- **MEM-03 process recreation:** terminate the process during upload/processing and immediately after MediaStore insertion/publication boundaries; relaunch and verify the persisted job is interrupted/recoverable without replaying a non-idempotent operation. Never delete source/user media as part of test cleanup.
- **MEM-04 return to gallery:** background Aura for ten minutes with the model loaded; return and verify the gallery, scroll position and selection recover without unbounded memory growth.

Example for a trim signal on API 33 (use PID, not package name):

```bash
PKG=ai.sakana.aura.gallery
PID="$(adb shell pidof -s "$PKG" | tr -d '\r')"
test -n "$PID"
adb shell am send-trim-memory "$PID" RUNNING_LOW
```

This is a test stimulus, not a substitute for testing real OS reclaim. Record exact API/device and whether the OS actually delivered a callback.

## PERM-01..05 — Media permissions (manual, API 33, 34 and 36)

Fresh install on API 33, 34 and 36. Test full image/video access; partial/selected-photo access on API 34+; revocation in system Settings while Aura is open; resume/refresh after revocation; denial without prompt loops; MediaStore write/trash approval accept and deny; process death then resume. Expected: only granted media is visible, revoked media disappears after refresh, no crash, and no permission escalation or repeated prompt loop.

Automated grant-state coverage: `tools/run-media-permission-instrumentation.sh` performs `adb shell pm grant/revoke` from the CI host, between separate `am instrument` invocations. The instrumentation process is read-only: `MediaPermissionRuntimeInstrumentationTest` inspects `PackageManager.checkSelfPermission`, compares the observed grant set with the host-provided expectation, and verifies Aura's denied/partial/full policy. API 33 runs denied, image-only, full image+video, video-only, and revoked states; API 34+ also runs selected-visual-media-only and confirms it remains partial. The controller restores all media permissions to denied on exit. The primary API 35 emulator job and API 33/34/36 matrix use the diagnostics wrapper, and upload logcat plus XML/HTML reports with `if: always()`. This does **not** automate the system permission dialog, selected-photo picker allow-list, Settings revocation/resume, or MediaStore approval UI; those remain manual PERM-01..05 acceptance.

The automated Android emulator instrumentation matrix covers API 33, 34 and 36. Emulator success is CI evidence only; it does not replace PERF-01/MEM-01..04 testing on a representative physical device.

## AGENT-01..04 — Local Agent (manual)

On a device that meets the documented local-model eligibility gate: verify Qwen model download/integrity, real inference, native tool proposal, explicit approval UI, `ToolResponse` round trip, denial and restart behavior. Denial must leave media untouched. Killing Aura with a pending approval must present it again or safely expire it; the action must never auto-execute after restart. No generated-code execution is allowed.

## HF-01..03 — Hugging Face provider (manual, paid/live)

Using a throwaway token held only in process memory, perform text-to-image and image-to-video. Record provider/model/task, HTTP status and redirect sequence, latency, response bytes, application size limits, cancellation result and temp-file cleanup. HTTPS-to-HTTP redirects must be rejected. Do not put a token, request Authorization header, private media or raw provider response containing personal information into evidence.

## COLAB-01 and NET-01 — External gates

- **COLAB-01:** perform a live Colab GPU image-edit and video job using a real session and bridge. Verify endpoint/host allowlists and cancellation/cleanup. This is not a CI fixture.
- **NET-01:** capture outbound traffic during on-device ONNX recognition (for example with a controlled Wi-Fi gateway/VPN capture). Verify that user media and embeddings are not uploaded; distinguish declared model downloads from inference-time traffic. Keep captures sanitized.

## A11Y-01, INSTALL-01, BACKUP-01 and SIGN-01

- **A11Y-01:** TalkBack traversal of Library, Viewer, Editor, Agent and Settings; 200% font scale; labels, focus order, touch targets, contrast and error/consent descriptions.
- **INSTALL-01:** fresh install, update over the previous build with the same signing certificate, data/Room migration preservation, rollback/reinstall constraints and uninstall cleanup.
- **BACKUP-01:** encrypted backup, restore on a second device, wrong passphrase/tamper failure and rollback. Existing live database and original MediaStore files must remain unchanged after a failed restore.
- **SIGN-01:** signed release only. Verify APK and AAB signatures and certificate fingerprint against the authorized release owner’s expected fingerprint. Keep keystore, credentials and R8 mapping private. Unsigned CI APK success is not signed-release acceptance.

## Evidence and gate matrix

Copy `evidence/EVIDENCE_TEMPLATE.json`, create one evidence JSON per gate, attach the raw logs/dumps listed above, remove personal media and credentials, and run:

```bash
python3 tools/acceptance/validate_evidence.py evidence/*.json
```

A passed PERF-01 record must contain exactly three physical-device trials, at least 1,000 items and 95% within-16-ms in each trial, frame percentiles, Java/native/PSS metrics, UTC timestamps and thermal status. `UNKNOWN` is not accepted as a pass.

| Gate | State as of this handoff |
|---|---|
| Protocol, evidence schema/validator, device snapshot and gfxinfo analyzer | implemented; unit-tested locally |
| Physical PERF-01, MEM-01..04, PERM-01..05, AGENT-01..04 | not run; physical device/operator required |
| HF-01..03 | external; paid provider and throwaway token required; not run |
| COLAB-01, NET-01 | external; not run |
| A11Y-01, INSTALL-01, BACKUP-01 | not run; device/operator required |
| SIGN-01 | external; authorized release key owner required; not run |

## Android primary references (checked 23 December 2026)

- [Android 13 media permission behavior](https://developer.android.com/about/versions/13/behavior-changes-13): use `READ_MEDIA_IMAGES` and `READ_MEDIA_VIDEO` from API 33.
- [Android 14 partial photo/video access](https://developer.android.com/about/versions/14/changes/partial-photo-video-access): selected photo/video access and `READ_MEDIA_VISUAL_USER_SELECTED` on API 34+.
- [ComponentCallbacks2](https://developer.android.com/reference/android/content/ComponentCallbacks2): `RUNNING_CRITICAL` and other running trim levels are not delivered to apps from API 34; don't use them as the API34/36 acceptance stimulus.
- [PowerManager thermal status](https://developer.android.com/reference/android/os/PowerManager): `getCurrentThermalStatus()` and the thermal state enum are available from API 29. `NONE` means the device is not under thermal throttling; `LIGHT` is light throttling.
- [Android dumpsys](https://developer.android.com/tools/dumpsys): `adb shell dumpsys gfxinfo <package> framestats` provides detailed frame timing data.
- [FrameMetrics](https://developer.android.com/reference/android/view/FrameMetrics): `TOTAL_DURATION` is total frame render/issue duration; `DEADLINE` (API31+) is the time available to produce a frame. The two measurements should not be conflated with `gfxinfo`'s vsync-to-completion interval.
