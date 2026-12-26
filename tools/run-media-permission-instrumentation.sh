#!/usr/bin/env bash
set -euo pipefail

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

permissions=(
  "android.permission.READ_MEDIA_IMAGES"
  "android.permission.READ_MEDIA_VIDEO"
)
if (( API_LEVEL >= 34 )); then
  permissions+=("android.permission.READ_MEDIA_VISUAL_USER_SELECTED")
fi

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
    "$ADB_BIN" shell pm revoke "$APP_PACKAGE" "$permission" >/dev/null 2>&1 || true
  done
}

trap revoke_all_media_permissions EXIT
revoke_all_media_permissions

grant_permission() {
  "$ADB_BIN" shell pm grant "$APP_PACKAGE" "$1"
}

revoke_permission() {
  "$ADB_BIN" shell pm revoke "$APP_PACKAGE" "$1" >/dev/null 2>&1 || true
}

run_case() {
  local label="$1"
  local expected_access="$2"
  local expected_granted="$3"
  local expected_visible="$4"
  local expected_full="$5"

  printf '\n== Android API %s media permission state: %s ==\n' "$API_LEVEL" "$label"
  "$ADB_BIN" shell am instrument -w -r \
    -e class "$TEST_CLASS#$TEST_METHOD" \
    -e expectedAccess "$expected_access" \
    -e expectedGrantedPermissions "$expected_granted" \
    -e expectedVisibleTypes "$expected_visible" \
    -e expectedFullyGrantedTypes "$expected_full" \
    "$instrumentation_line"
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