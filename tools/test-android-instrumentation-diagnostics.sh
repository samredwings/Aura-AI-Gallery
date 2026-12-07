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
mkdir -p "$PWD/app/build/outputs/androidTest-results/connected/debug"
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
  logcat) printf '12-07 03:00:00.000 E AndroidRuntime: FATAL EXCEPTION: main\n12-07 03:00:00.001 E AndroidRuntime: Process: ai.sakana.aura.gallery\n' ;;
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
grep -q 'MediaStoreTest.exportsDerivativeWithoutChangingOriginal' "$DIAGNOSTICS_DIR/summary.txt"
grep -q 'AssertionError: original row missing' "$DIAGNOSTICS_DIR/summary.txt"
grep -q '::error' "$TEMP_DIR/runner-output.txt"

printf 'PASS: instrumentation diagnostics capture, test-failure summary, GitHub annotation, and exit-code preservation\n'
