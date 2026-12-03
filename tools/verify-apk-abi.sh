#!/usr/bin/env bash
set -euo pipefail

if [[ $# -ne 2 ]]; then
  echo "Usage: $0 <apk-path> <expected-abi>" >&2
  exit 2
fi

apk=$1
expected_abi=$2

if [[ ! -s "$apk" ]]; then
  echo "APK is missing or empty: $apk" >&2
  exit 1
fi

command -v unzip >/dev/null || { echo "unzip is required" >&2; exit 1; }

mapfile -t actual_abis < <(
  unzip -Z1 "$apk" |
    awk -F/ '$1 == "lib" && NF >= 3 { print $2 }' |
    sort -u
)

if [[ ${#actual_abis[@]} -eq 0 ]]; then
  echo "No native libraries were found in $apk" >&2
  exit 1
fi

if [[ ${#actual_abis[@]} -ne 1 || "${actual_abis[0]}" != "$expected_abi" ]]; then
  printf 'Unexpected native ABIs in %s. Expected only %s, found: %s\n' \
    "$apk" "$expected_abi" "${actual_abis[*]}" >&2
  exit 1
fi

unzip -t "$apk" >/dev/null

find_android_tool() {
  local tool=$1
  if command -v "$tool" >/dev/null 2>&1; then
    command -v "$tool"
    return
  fi
  for sdk in "${ANDROID_HOME:-}" "${ANDROID_SDK_ROOT:-}"; do
    [[ -n "$sdk" && -d "$sdk/build-tools" ]] || continue
    local candidate
    candidate=$(find "$sdk/build-tools" -type f -name "$tool" -print 2>/dev/null | sort -V | tail -n 1)
    [[ -n "$candidate" ]] && { printf '%s\n' "$candidate"; return; }
  done
  echo "Android SDK tool not found: $tool" >&2
  return 1
}

apksigner=$(find_android_tool apksigner)
zipalign=$(find_android_tool zipalign)
"$apksigner" verify --verbose "$apk" >/dev/null
"$zipalign" -c -v 4 "$apk" >/dev/null

printf 'APK validation passed: %s (ABI: %s)\n' "$apk" "$expected_abi"
