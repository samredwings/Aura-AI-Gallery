#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"
PROJECT_DIR="${AURA_ANDROID_PROJECT_DIR:-$(cd -- "$SCRIPT_DIR/.." && pwd)}"
DIAGNOSTICS_DIR="${AURA_ANDROID_DIAGNOSTICS_DIR:-$PROJECT_DIR/app/build/ci-instrumentation-diagnostics}"
GRADLE_BIN="${AURA_GRADLE_BIN:-$PROJECT_DIR/gradlew}"
ADB_BIN="${AURA_ADB_BIN:-adb}"
API_LEVEL="${AURA_TEST_API_LEVEL:-unknown}"

mkdir -p "$DIAGNOSTICS_DIR"
GRADLE_LOG="$DIAGNOSTICS_DIR/gradle-instrumentation.log"

printf 'Running Android instrumentation on API %s\n' "$API_LEVEL"
printf 'Capturing diagnostics in %s\n' "$DIAGNOSTICS_DIR"

set +e
(
  cd "$PROJECT_DIR" || exit
  "$GRADLE_BIN" --no-daemon --stacktrace :app:connectedDebugAndroidTest
) 2>&1 | tee "$GRADLE_LOG"
gradle_status=${PIPESTATUS[0]}
set -e

# Permission transitions run from this host-side controller, after each Gradle
# instrumentation process has exited. Never revoke the target app's permissions
# from inside its own instrumentation process.
permission_status=0
final_status="$gradle_status"
if [[ "$gradle_status" -eq 0 ]]; then
  set +e
  AURA_ANDROID_PROJECT_DIR="$PROJECT_DIR" \
  AURA_ANDROID_DIAGNOSTICS_DIR="$DIAGNOSTICS_DIR" \
  AURA_ADB_BIN="$ADB_BIN" \
  AURA_TEST_API_LEVEL="$API_LEVEL" \
    bash "$SCRIPT_DIR/run-media-permission-instrumentation.sh" 2>&1 | tee "$DIAGNOSTICS_DIR/media-permission-instrumentation.log"
  permission_status=${PIPESTATUS[0]}
  set -e
  if [[ "$permission_status" -ne 0 ]]; then
    final_status="$permission_status"
  fi
fi

# Capture emulator evidence before android-emulator-runner shuts the device down.
if command -v "$ADB_BIN" >/dev/null 2>&1; then
  "$ADB_BIN" devices -l > "$DIAGNOSTICS_DIR/adb-devices.txt" 2>&1 || true
  "$ADB_BIN" logcat -d -v threadtime -t 10000 > "$DIAGNOSTICS_DIR/adb-logcat.txt" 2>&1 || true
  "$ADB_BIN" shell getprop ro.build.version.sdk > "$DIAGNOSTICS_DIR/android-api-level.txt" 2>&1 || true
else
  printf 'adb executable not found: %s\n' "$ADB_BIN" > "$DIAGNOSTICS_DIR/adb-unavailable.txt"
fi

# Keep the full XML and HTML test reports, not only the console tail.
if [[ -d "$PROJECT_DIR/app/build/outputs/androidTest-results" ]]; then
  mkdir -p "$DIAGNOSTICS_DIR/androidTest-results"
  cp -R "$PROJECT_DIR/app/build/outputs/androidTest-results/." "$DIAGNOSTICS_DIR/androidTest-results/"
fi
if [[ -d "$PROJECT_DIR/app/build/reports/androidTests" ]]; then
  mkdir -p "$DIAGNOSTICS_DIR/androidTest-reports"
  cp -R "$PROJECT_DIR/app/build/reports/androidTests/." "$DIAGNOSTICS_DIR/androidTest-reports/"
fi
if [[ -d "$PROJECT_DIR/app/build/outputs/connected_android_test_additional_output" ]]; then
  mkdir -p "$DIAGNOSTICS_DIR/connected-android-test-additional-output"
  cp -R "$PROJECT_DIR/app/build/outputs/connected_android_test_additional_output/." "$DIAGNOSTICS_DIR/connected-android-test-additional-output/"
fi

python3 - "$DIAGNOSTICS_DIR" "$API_LEVEL" "$gradle_status" "$permission_status" <<'PY'
from pathlib import Path
import re
import sys
import xml.etree.ElementTree as ET

root = Path(sys.argv[1])
api_level = sys.argv[2]
gradle_status = int(sys.argv[3])
permission_status = int(sys.argv[4])
xml_files = sorted((root / "androidTest-results").glob("**/TEST-*.xml"))
totals = {"tests": 0, "failures": 0, "errors": 0, "skipped": 0}
failed_cases = []
utp_diagnostics = []
logcat_diagnostics = []

logcat_path = root / "adb-logcat.txt"
if logcat_path.exists():
    for line in logcat_path.read_text(encoding="utf-8", errors="replace").splitlines():
        if any(marker in line for marker in (
            "ANR in com.android.networkstack.process",
            "ANR in system_server",
            "FATAL EXCEPTION IN SYSTEM PROCESS",
            "Lost network stack.",
            "Can't find service: activity",
            "Can't find service: package",
        )):
            logcat_diagnostics.append(line.strip())

for utp_log in sorted((root / "androidTest-results").glob("**/utp*.log")):
    try:
        utp_lines = utp_log.read_text(encoding="utf-8", errors="replace").splitlines()
    except OSError as error:
        utp_diagnostics.append(f"{utp_log.name}: could not read UTP log: {error}")
        continue
    for line in utp_lines:
        # Match UTP error-field tokens, not substrings in passing test names
        # such as AgentMessageDaoTest...ChatMessage: PASSED.
        has_error_field = re.search(
            r"(?<![A-Za-z0-9_])(?:ErrorName|ErrorCode|ErrorType|Message):", line
        ) is not None
        if has_error_field or any(marker in line for marker in (
            "Failed to install APK:", "failed due to timeout", "Timed out waiting",
            "INSTALL_FAILED_", "not enough space", "device offline",
        )):
            utp_diagnostics.append(f"{utp_log.name}: {line.strip()}")

for report in xml_files:
    try:
        suite = ET.parse(report).getroot()
    except (ET.ParseError, OSError) as error:
        failed_cases.append((report.name, f"Could not parse instrumentation XML: {error}"))
        continue
    for key in totals:
        totals[key] += int(suite.attrib.get(key, 0))
    for case in suite.iter("testcase"):
        problem = case.find("failure")
        kind = "failure"
        if problem is None:
            problem = case.find("error")
            kind = "error"
        if problem is not None:
            detail = problem.attrib.get("message", "").strip()
            body = (problem.text or "").strip()
            text = " — ".join(part for part in (detail, body) if part)
            failed_cases.append((f"{case.attrib.get('classname', 'unknown')}.{case.attrib.get('name', 'unknown')} ({kind})", text or "No failure detail was recorded."))

lines = [
    f"Android instrumentation diagnostics — API {api_level}",
    f"Gradle exit code: {gradle_status}",
    f"Host permission-controller exit code: {permission_status}",
    f"XML reports: {len(xml_files)}",
    "Test totals: " + ", ".join(f"{key}={value}" for key, value in totals.items()),
]
if failed_cases:
    lines.append("Failed test cases:")
    for name, detail in failed_cases:
        lines.append(f"- {name}: {detail[:1200]}")
if utp_diagnostics:
    lines.append("Android Test Orchestrator (UTP) diagnostics:")
    lines.extend(f"- {detail[:1200]}" for detail in utp_diagnostics[:40])
if logcat_diagnostics:
    lines.append("Android system/emulator logcat diagnostics:")
    lines.extend(f"- {detail[:1200]}" for detail in logcat_diagnostics[:40])
if not xml_files:
    lines.append("No instrumentation XML was produced. The Gradle log and emulator logcat are preserved in this folder.")
elif permission_status:
    lines.append("Host-driven media permission instrumentation failed; inspect media-permission-instrumentation.log.")
elif gradle_status:
    lines.append("Gradle failed despite no XML test failure being recorded; inspect the captured Gradle and emulator logs.")

summary = "\n".join(lines) + "\n"
(root / "summary.txt").write_text(summary, encoding="utf-8")
print(summary, end="")


def command_escape(value: str) -> str:
    return value.replace("%", "%25").replace("\r", "%0D").replace("\n", "%0A").replace(":", "%3A").replace(",", "%2C")

if failed_cases:
    for name, detail in failed_cases[:20]:
        message = f"API {api_level}: {name}: {detail[:1200]}"
        print(f"::error title=Android instrumentation failure::{command_escape(message)}")
if utp_diagnostics:
    message = f"API {api_level}: " + " | ".join(utp_diagnostics[:12])
    print(f"::error title=Android Test Orchestrator infrastructure failure::{command_escape(message[:3000])}")
if permission_status:
    log_path = root / "media-permission-instrumentation.log"
    tail = "\n".join(log_path.read_text(encoding="utf-8", errors="replace").splitlines()[-35:]) if log_path.exists() else "No host permission-controller log was captured."
    message = f"API {api_level}; exit {permission_status}; {tail[:3000]}"
    print(f"::error title=Android media permission instrumentation failed::{command_escape(message)}")
elif logcat_diagnostics:
    message = f"API {api_level}: " + " | ".join(logcat_diagnostics[:12])
    print(f"::error title=Android emulator system-service failure::{command_escape(message[:3000])}")
elif gradle_status and not failed_cases and not utp_diagnostics:
    log_path = root / "gradle-instrumentation.log"
    tail = "\n".join(log_path.read_text(encoding="utf-8", errors="replace").splitlines()[-35:]) if log_path.exists() else "No Gradle log was captured."
    print(f"::error title=Android instrumentation command failed:: {command_escape(f'API {api_level}; exit {gradle_status}; {tail[:3000]}')}")
PY

if [[ -n "${GITHUB_STEP_SUMMARY:-}" && -s "$DIAGNOSTICS_DIR/summary.txt" ]]; then
  {
    printf '\n## Android API %s instrumentation diagnostics\n\n' "$API_LEVEL"
    cat "$DIAGNOSTICS_DIR/summary.txt"
  } >> "$GITHUB_STEP_SUMMARY"
fi

exit "$final_status"
