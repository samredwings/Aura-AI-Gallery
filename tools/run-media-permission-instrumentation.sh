#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"
PROJECT_DIR="${AURA_ANDROID_PROJECT_DIR:-$(cd -- "$SCRIPT_DIR/.." && pwd)}"
UNIVERSAL_DEBUG_APK="$PROJECT_DIR/app/build/outputs/apk/universal-debug/app-universal-debug.apk"
STANDARD_DEBUG_APK="$PROJECT_DIR/app/build/outputs/apk/debug/app-debug.apk"
if [[ -n "${AURA_APP_DEBUG_APK:-}" ]]; then
  APP_DEBUG_APK="$AURA_APP_DEBUG_APK"
elif [[ -s "$UNIVERSAL_DEBUG_APK" ]]; then
  APP_DEBUG_APK="$UNIVERSAL_DEBUG_APK"
else
  APP_DEBUG_APK="$STANDARD_DEBUG_APK"
fi
ANDROID_TEST_APK="${AURA_ANDROID_TEST_APK:-}"

ADB_BIN="${AURA_ADB_BIN:-adb}"
APP_PACKAGE="${AURA_APP_PACKAGE:-ai.sakana.aura.gallery}"
TEST_CLASS="ai.sakana.aura.gallery.platform.MediaPermissionRuntimeInstrumentationTest"
TEST_METHOD="hostConfiguredGrantStateMatchesPolicy"
API_LEVEL="${AURA_TEST_API_LEVEL:-}"

if [[ ! "$APP_PACKAGE" =~ ^[A-Za-z][A-Za-z0-9_.]*$ ]]; then
  echo "Invalid Android application package name." >&2
  exit 2
fi

if [[ -z "$API_LEVEL" ]]; then
  API_LEVEL="$("$ADB_BIN" shell getprop ro.build.version.sdk | tr -d '\r')"
fi
if [[ ! "$API_LEVEL" =~ ^[0-9]+$ ]] || (( API_LEVEL < 33 )); then
  echo "Media permission instrumentation requires Android API 33 or newer; got: ${API_LEVEL:-unknown}" >&2
  exit 2
fi

# Resolve the active Android user to a concrete ID. The shell default may be
# USER_CURRENT (-2), which some emulator images reject for instrumentation.
ANDROID_USER_ID="${AURA_ANDROID_USER_ID:-}"
if [[ -z "$ANDROID_USER_ID" ]]; then
  ANDROID_USER_ID="$("$ADB_BIN" shell am get-current-user | tr -d '\r')"
fi
if [[ ! "$ANDROID_USER_ID" =~ ^[0-9]+$ ]]; then
  echo "Could not resolve the active Android user ID: ${ANDROID_USER_ID:-unknown}" >&2
  exit 2
fi

permissions=(
  "android.permission.READ_MEDIA_IMAGES"
  "android.permission.READ_MEDIA_VIDEO"
)
if (( API_LEVEL >= 34 )); then
  permissions+=("android.permission.READ_MEDIA_VISUAL_USER_SELECTED")
fi

if [[ ! -s "$APP_DEBUG_APK" ]]; then
  echo "Debug APK is missing or empty: $APP_DEBUG_APK" >&2
  exit 1
fi

if [[ -z "$ANDROID_TEST_APK" ]]; then
  ANDROID_TEST_APK="$(find "$PROJECT_DIR/app/build/outputs/apk/androidTest" -type f -name '*.apk' -size +0c -print -quit 2>/dev/null || true)"
fi
if [[ -z "$ANDROID_TEST_APK" || ! -s "$ANDROID_TEST_APK" ]]; then
  echo "Android instrumentation test APK is missing under $PROJECT_DIR/app/build/outputs/apk/androidTest." >&2
  exit 1
fi

unzip -t "$APP_DEBUG_APK" >/dev/null
unzip -t "$ANDROID_TEST_APK" >/dev/null

# The Android Gradle Plugin uninstalls both packages after connectedDebugAndroidTest.
# Reinstall the already-built app and test APKs so the host can launch fresh
# read-only instrumentation processes for each permission state.
"$ADB_BIN" install -r "$APP_DEBUG_APK"
"$ADB_BIN" install -r -t "$ANDROID_TEST_APK"

instrumentation_line="$("$ADB_BIN" shell pm list instrumentation | tr -d '\r' | awk -v target="(target=$APP_PACKAGE)" 'index($0, target) { sub(/^instrumentation:/, ""); print $1; exit }')"
if [[ -z "$instrumentation_line" || "$instrumentation_line" != */* ]]; then
  echo "Could not discover the installed Android test runner targeting $APP_PACKAGE." >&2
  "$ADB_BIN" shell pm list instrumentation >&2 || true
  exit 1
fi

revoke_all_media_permissions() {
  local permission
  for permission in "${permissions[@]}"; do
    # Revocation can return non-zero when a permission is already denied. The
    # following instrumentation assertion checks the actual PackageManager state.
    "$ADB_BIN" shell pm revoke --user "$ANDROID_USER_ID" "$APP_PACKAGE" "$permission" >/dev/null 2>&1 || true
  done
}

trap revoke_all_media_permissions EXIT
revoke_all_media_permissions

grant_permission() {
  "$ADB_BIN" shell pm grant --user "$ANDROID_USER_ID" "$APP_PACKAGE" "$1"
}

revoke_permission() {
  "$ADB_BIN" shell pm revoke --user "$ANDROID_USER_ID" "$APP_PACKAGE" "$1" >/dev/null 2>&1 || true
}

run_case() {
  local label="$1"
  local expected_access="$2"
  local expected_granted="$3"
  local expected_visible="$4"
  local expected_full="$5"

  printf '\n== Android API %s media permission state: %s ==\n' "$API_LEVEL" "$label"

  # Do not send empty -e values: adb shell can drop empty argv entries and
  # shift the instrumentation component into the preceding extra's value.
  local -a instrument_command=(
    shell am instrument --user "$ANDROID_USER_ID" -w -r
    -e class "$TEST_CLASS#$TEST_METHOD"
    -e expectedAccess "$expected_access"
  )
  [[ -n "$expected_granted" ]] && instrument_command+=(-e expectedGrantedPermissions "$expected_granted")
  [[ -n "$expected_visible" ]] && instrument_command+=(-e expectedVisibleTypes "$expected_visible")
  [[ -n "$expected_full" ]] && instrument_command+=(-e expectedFullyGrantedTypes "$expected_full")
  instrument_command+=("$instrumentation_line")

  local output
  if output="$("$ADB_BIN" "${instrument_command[@]}" 2>&1)"; then
    :
  else
    printf '%s\n' "$output" >&2
    echo "Instrumentation command failed for permission state: $label" >&2
    return 1
  fi
  output="$(printf '%s\n' "$output" | tr -d '\r')"
  printf '%s\n' "$output"

  # adb can return exit code 0 even when ActivityManager rejects the command.
  # Require an actual successful JUnit result and reject explicit test failures.
  if grep -Eq '^INSTRUMENTATION_STATUS_CODE: -[0-9]+' <<< "$output"; then
    echo "Instrumentation reported a failing test for permission state: $label" >&2
    return 1
  fi
  if ! grep -Fxq 'INSTRUMENTATION_STATUS_CODE: 0' <<< "$output" ||
    ! grep -Fxq 'INSTRUMENTATION_CODE: -1' <<< "$output" ||
    ! grep -Fxq 'OK (1 test)' <<< "$output"; then
    echo "Instrumentation did not complete one passing JUnit test for permission state: $label" >&2
    return 1
  fi
}

run_case "denied" "DENIED" "" "" ""
grant_permission "android.permission.READ_MEDIA_IMAGES"
run_case "images-only" "PARTIAL" "READ_MEDIA_IMAGES" "IMAGE" "IMAGE"
grant_permission "android.permission.READ_MEDIA_VIDEO"
run_case "images-and-video" "FULL" "READ_MEDIA_IMAGES,READ_MEDIA_VIDEO" "IMAGE,VIDEO" "IMAGE,VIDEO"
revoke_permission "android.permission.READ_MEDIA_IMAGES"
run_case "video-only" "PARTIAL" "READ_MEDIA_VIDEO" "VIDEO" "VIDEO"
revoke_permission "android.permission.READ_MEDIA_VIDEO"
run_case "denied-after-revocation" "DENIED" "" "" ""

if (( API_LEVEL >= 34 )); then
  grant_permission "android.permission.READ_MEDIA_VISUAL_USER_SELECTED"
  run_case "selected-visual-media-only" "PARTIAL" "READ_MEDIA_VISUAL_USER_SELECTED" "IMAGE,VIDEO" ""
fi

# Confirm the target package is left with no media grants before the emulator is reused.
revoke_all_media_permissions
run_case "final-cleanup-denied" "DENIED" "" "" ""

echo "PASS: host-driven media permission states verified on Android API $API_LEVEL."