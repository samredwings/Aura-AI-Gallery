#!/usr/bin/env bash
set -euo pipefail

PACKAGE_ID="ai.sakana.aura.gallery"
ACTIVITY_NAME="ai.sakana.aura.gallery.MainActivity"
DEFAULT_APK="app/build/outputs/apk/debug/app-debug.apk"
APK_PATH="${1:-$DEFAULT_APK}"
SWIPES_PER_DIRECTION="${AURA_BENCHMARK_SWIPES:-100}"
MIN_LIBRARY_ITEMS="${AURA_BENCHMARK_MIN_MEDIA_ITEMS:-1000}"
SWIPE_DURATION_MS="${AURA_BENCHMARK_SWIPE_DURATION_MS:-450}"
WAIT_AFTER_LAUNCH_SECONDS="${AURA_BENCHMARK_WAIT_SECONDS:-12}"
LOG_FILE="${AURA_BENCHMARK_LOG:-${TMPDIR:-/tmp}/aura-gallery-scroll-$(date +%Y%m%d-%H%M%S)-$$.log}"

fail() {
    printf 'ERROR: %s\n' "$*" >&2
    exit 2
}

command -v adb >/dev/null 2>&1 || fail "adb was not found. Install Android Platform Tools and add adb to PATH."
[[ -f "$APK_PATH" ]] || fail "APK not found at '$APK_PATH'. Pass the downloaded debug APK path as the first argument."
[[ "$SWIPES_PER_DIRECTION" =~ ^[0-9]+$ ]] || fail "AURA_BENCHMARK_SWIPES must be a positive integer."
(( SWIPES_PER_DIRECTION > 0 )) || fail "AURA_BENCHMARK_SWIPES must be greater than zero."
[[ "$MIN_LIBRARY_ITEMS" =~ ^[0-9]+$ ]] || fail "AURA_BENCHMARK_MIN_MEDIA_ITEMS must be a positive integer."
(( MIN_LIBRARY_ITEMS > 0 )) || fail "AURA_BENCHMARK_MIN_MEDIA_ITEMS must be greater than zero."
[[ "$SWIPE_DURATION_MS" =~ ^[0-9]+$ ]] || fail "AURA_BENCHMARK_SWIPE_DURATION_MS must be an integer."
(( SWIPE_DURATION_MS >= 150 )) || fail "Swipe duration must be at least 150 ms."
[[ "$WAIT_AFTER_LAUNCH_SECONDS" =~ ^[0-9]+$ ]] || fail "AURA_BENCHMARK_WAIT_SECONDS must be an integer."

# Require one unambiguous device unless ANDROID_SERIAL explicitly selects one.
if [[ -z "${ANDROID_SERIAL:-}" ]]; then
    connected_devices="$(adb devices | awk 'NR > 1 && $2 == "device" { print $1 }')"
    device_count="$(printf '%s\n' "$connected_devices" | awk 'NF { count++ } END { print count + 0 }')"
    (( device_count == 1 )) || fail "Found $device_count ready devices. Connect exactly one device or set ANDROID_SERIAL."
    ANDROID_SERIAL="$(printf '%s\n' "$connected_devices" | awk 'NF { print; exit }')"
fi

ADB=(adb -s "$ANDROID_SERIAL")
DEVICE_STATE="$("${ADB[@]}" get-state 2>/dev/null | tr -d '\r')"
[[ "$DEVICE_STATE" == "device" ]] || fail "Device '$ANDROID_SERIAL' is not ready (state: $DEVICE_STATE). Unlock it and approve USB debugging."

if [[ "${AURA_SKIP_INSTALL:-0}" != "1" ]]; then
    printf 'Installing %s on %s...\n' "$APK_PATH" "$ANDROID_SERIAL"
    "${ADB[@]}" install -r "$APK_PATH"
fi
"${ADB[@]}" shell pm path "$PACKAGE_ID" >/dev/null 2>&1 || fail "Aura is not installed on '$ANDROID_SERIAL'."

MANUFACTURER="$("${ADB[@]}" shell getprop ro.product.manufacturer | tr -d '\r')"
MODEL="$("${ADB[@]}" shell getprop ro.product.model | tr -d '\r')"
ANDROID_VERSION="$("${ADB[@]}" shell getprop ro.build.version.release | tr -d '\r')"
API_LEVEL="$("${ADB[@]}" shell getprop ro.build.version.sdk | tr -d '\r')"
IS_EMULATOR="$("${ADB[@]}" shell getprop ro.kernel.qemu | tr -d '\r')"

read -r SCREEN_WIDTH SCREEN_HEIGHT <<< "$("${ADB[@]}" shell wm size | sed -nE 's/.*: ([0-9]+)x([0-9]+).*/\1 \2/p' | tail -n 1)"
[[ "${SCREEN_WIDTH:-}" =~ ^[0-9]+$ && "${SCREEN_HEIGHT:-}" =~ ^[0-9]+$ ]] || fail "Could not read device display dimensions."
(( SCREEN_WIDTH > 0 && SCREEN_HEIGHT > 0 )) || fail "Device reported invalid display dimensions."

X=$((SCREEN_WIDTH / 2))
START_Y=$((SCREEN_HEIGHT * 82 / 100))
END_Y=$((SCREEN_HEIGHT * 22 / 100))

printf '\nDevice: %s %s | Android %s (API %s) | %sx%s | serial %s\n' \
    "$MANUFACTURER" "$MODEL" "$ANDROID_VERSION" "$API_LEVEL" \
    "$SCREEN_WIDTH" "$SCREEN_HEIGHT" "$ANDROID_SERIAL"
if [[ "$IS_EMULATOR" == "1" ]]; then
    printf 'WARNING: This is an emulator. Record this result as emulator-only, not physical-device acceptance.\n'
fi

"${ADB[@]}" shell am force-stop "$PACKAGE_ID"
"${ADB[@]}" logcat -c
"${ADB[@]}" shell am start -n "$PACKAGE_ID/$ACTIVITY_NAME" >/dev/null
sleep "$WAIT_AFTER_LAUNCH_SECONDS"

cat <<PROMPT

Aura has been launched. On the phone:
  1. Grant full photo and video access when Android asks (not limited/selected-only access).
  2. Set the Library filter to "All media", then wait for the full grid to finish loading.
  3. The app will report the actual number of items in each scroll sample; the benchmark enforces a minimum of ${MIN_LIBRARY_ITEMS}.

The benchmark will perform ${SWIPES_PER_DIRECTION} downward swipes and then the same number upward.
It reads the app's PERF metric=scroll_jank log entries and checks the 95% within-16-ms target.
PROMPT
read -r -p "Press Enter when the Library grid is ready, or Ctrl-C to cancel: " </dev/tty

printf '\nRunning %s down + %s up swipes...\n' "$SWIPES_PER_DIRECTION" "$SWIPES_PER_DIRECTION"
for direction in down up; do
    for (( swipe = 1; swipe <= SWIPES_PER_DIRECTION; swipe++ )); do
        if [[ "$direction" == "down" ]]; then
            "${ADB[@]}" shell input swipe "$X" "$START_Y" "$X" "$END_Y" "$SWIPE_DURATION_MS"
        else
            "${ADB[@]}" shell input swipe "$X" "$END_Y" "$X" "$START_Y" "$SWIPE_DURATION_MS"
        fi
        sleep 0.20
    done
done
sleep 2
"${ADB[@]}" logcat -d -v time > "$LOG_FILE"

printf '\nPerformance log entries:\n'
grep -F 'PERF metric=' "$LOG_FILE" || true
printf '\nFull log saved to: %s\n' "$LOG_FILE"

awk '
    /PERF metric=scroll_jank/ {
        frames = 0
        within_16ms = 0
        media_items = 0
        for (i = 1; i <= NF; i++) {
            split($i, field, "=")
            if (field[1] == "frame_count") frames = field[2] + 0
            if (field[1] == "within_16ms") within_16ms = field[2] + 0
            if (field[1] == "media_items") media_items = field[2] + 0
        }
        if (frames > 0) {
            samples++
            total_frames += frames
            total_within_16ms += within_16ms
            if (media_items <= 0) missing_media_count = 1
            else if (minimum_observed_items == 0 || media_items < minimum_observed_items) minimum_observed_items = media_items
        }
    }
    END {
        if (samples == 0 || total_frames == 0) {
            print "FAIL: no scroll frame metrics were recorded. Check that the Library grid was visible and scrollable."
            exit 2
        }
        if (missing_media_count || minimum_observed_items == 0) {
            print "FAIL: scroll metrics did not include a valid media_items count. Update/reinstall the instrumented Aura build."
            exit 3
        }
        printf "Samples: %d | Minimum grid items: %d | Required: %d\n", samples, minimum_observed_items, minimum_media_items
        if (minimum_observed_items < minimum_media_items) {
            print "FAIL: the active Library grid is below the required media count. Select All media or add more indexed items."
            exit 4
        }
        percent = total_within_16ms * 100.0 / total_frames
        printf "Frames: %d | Within 16 ms: %d (%.1f%%)\n", total_frames, total_within_16ms, percent
        if (percent < 95.0) {
            print "FAIL: M1 target is at least 95% of sampled frames within 16 ms."
            exit 1
        }
        print "PASS: M1 scroll-frame target met for this run. Repeat on the required device/API matrix before closing M1."
    }
' -v minimum_media_items="$MIN_LIBRARY_ITEMS" "$LOG_FILE"
