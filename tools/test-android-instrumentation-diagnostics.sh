#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/.." && pwd)"
RUNNER="$ROOT_DIR/tools/run-android-instrumentation-with-diagnostics.sh"
TEMP_DIR="$(mktemp -d)"
trap 'rm -rf "$TEMP_DIR"' EXIT

PROJECT_DIR="$TEMP_DIR/project"
DIAGNOSTICS_DIR="$TEMP_DIR/diagnostics"
FAKE_BIN="$TEMP_DIR/bin"
mkdir -p "$PROJECT_DIR" "$FAKE_BIN"

cat > "$FAKE_BIN/gradle" <<'GRADLE'
#!/usr/bin/env bash
set -euo pipefail
mkdir -p "$PWD/app/build/outputs/androidTest-results/connected/debug/aura_api34(AVD) - 14"
cat > "$PWD/app/build/outputs/androidTest-results/connected/debug/aura_api34(AVD) - 14/utp.0.log" <<'UTP'
ErrorName: Test APK installation Error
ErrorCode: 2002
ErrorType: TEST
Message: Failed to install APK: [/tmp/app-debug.apk] on device emulator-5558.
WARNING: adb command [install-multiple] failed due to timeout.
Timed out waiting for 360000 ms
INFO: Execute ai.sakana.aura.gallery.data.local.AgentMessageDaoTest.persistsAttachmentUriJsonAlongsideTheChatMessage: PASSED
UTP
cat > "$PWD/app/build/outputs/androidTest-results/connected/debug/TEST-sandbox.xml" <<'XML'
<testsuite name="SandboxInstrumentation" tests="2" failures="1" errors="0" skipped="0">
  <testcase classname="ai.sakana.aura.gallery.MediaStoreTest" name="exportsDerivativeWithoutChangingOriginal">
    <failure message="Expected original row to remain visible">AssertionError: original row missing</failure>
  </testcase>
  <testcase classname="ai.sakana.aura.gallery.MediaStoreTest" name="restoresVersionAsNewCopy" />
</testsuite>
XML
printf 'Simulated instrumentation failure on API %s\n' "${AURA_TEST_API_LEVEL:-35}"
exit "${AURA_FAKE_GRADLE_STATUS:-7}"
GRADLE

cat > "$FAKE_BIN/adb" <<'ADB'
#!/usr/bin/env bash
set -euo pipefail
case "${1:-}" in
  devices) printf 'List of devices attached\nemulator-5554 device\n' ;;
  logcat) printf '12-07 03:00:00.000 E ActivityManager: ANR in com.android.networkstack.process\n12-07 03:00:00.001 E AndroidRuntime: *** FATAL EXCEPTION IN SYSTEM PROCESS: main\n12-07 03:00:00.002 E ConnectivityModuleConnector: Lost network stack.\n12-07 03:00:00.003 E ActivityManager: cmd: Can\047t find service: activity\n12-07 03:00:00.004 E AndroidRuntime: FATAL EXCEPTION: main\n12-07 03:00:00.005 E AndroidRuntime: Process: ai.sakana.aura.gallery\n' ;;
  shell) printf '35\n' ;;
  *) exit 0 ;;
esac
ADB
chmod +x "$FAKE_BIN/gradle" "$FAKE_BIN/adb"

set +e
AURA_ANDROID_PROJECT_DIR="$PROJECT_DIR" \
AURA_ANDROID_DIAGNOSTICS_DIR="$DIAGNOSTICS_DIR" \
AURA_GRADLE_BIN="$FAKE_BIN/gradle" \
AURA_ADB_BIN="$FAKE_BIN/adb" \
AURA_TEST_API_LEVEL=34 \
AURA_FAKE_GRADLE_STATUS=7 \
bash "$RUNNER" > "$TEMP_DIR/runner-output.txt" 2>&1
actual_status=$?
set -e

if [[ "$actual_status" -ne 7 ]]; then
  cat "$TEMP_DIR/runner-output.txt" >&2
  printf 'FAIL: diagnostic runner must preserve Gradle exit code 7, got %s\n' "$actual_status" >&2
  exit 1
fi

for artifact in gradle-instrumentation.log adb-devices.txt adb-logcat.txt summary.txt androidTest-results/connected/debug/TEST-sandbox.xml; do
  if [[ ! -s "$DIAGNOSTICS_DIR/$artifact" ]]; then
    printf 'FAIL: missing diagnostic artifact %s\n' "$artifact" >&2
    cat "$TEMP_DIR/runner-output.txt" >&2
    exit 1
  fi
done

grep -q 'Simulated instrumentation failure on API 34' "$DIAGNOSTICS_DIR/gradle-instrumentation.log"
grep -q 'Process: ai.sakana.aura.gallery' "$DIAGNOSTICS_DIR/adb-logcat.txt"
grep -q 'ANR in com.android.networkstack.process' "$DIAGNOSTICS_DIR/summary.txt"
grep -q 'Lost network stack' "$DIAGNOSTICS_DIR/summary.txt"
grep -q 'MediaStoreTest.exportsDerivativeWithoutChangingOriginal' "$DIAGNOSTICS_DIR/summary.txt"
grep -q 'AssertionError: original row missing' "$DIAGNOSTICS_DIR/summary.txt"
grep -q 'Test APK installation Error' "$DIAGNOSTICS_DIR/summary.txt"
grep -q 'Timed out waiting for 360000 ms' "$DIAGNOSTICS_DIR/summary.txt"
if grep -q 'ChatMessage: PASSED' "$DIAGNOSTICS_DIR/summary.txt"; then
  echo 'FAIL: passing UTP test was classified as an infrastructure error' >&2
  exit 1
fi
grep -q '::error' "$TEMP_DIR/runner-output.txt"

printf 'PASS: instrumentation diagnostics capture, test-failure summary, GitHub annotation, and exit-code preservation\n'
