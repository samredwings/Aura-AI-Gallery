#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"
ANALYZER="$SCRIPT_DIR/analyze-gallery-scroll.awk"
TEMP_DIR="$(mktemp -d)"
trap 'rm -rf "$TEMP_DIR"' EXIT

expect_status() {
    local name="$1"
    local expected_status="$2"
    local contents="$3"
    local output
    local actual_status

    printf '%s\n' "$contents" > "$TEMP_DIR/$name.log"
    set +e
    output="$(awk -v minimum_media_items=1000 -f "$ANALYZER" "$TEMP_DIR/$name.log" 2>&1)"
    actual_status=$?
    set -e

    if [[ "$actual_status" -ne "$expected_status" ]]; then
        printf 'FAIL: %s expected exit %s, got %s\n%s\n' "$name" "$expected_status" "$actual_status" "$output" >&2
        exit 1
    fi
}

expect_status "passing-large-library" 0 "$(cat <<'LOG'
11-30 I Aura: PERF metric=scroll_jank media_items=1000 frame_count=100 within_16ms=96
11-30 I Aura: PERF metric=scroll_jank media_items=1200 frame_count=100 within_16ms=98
LOG
)"

expect_status "below-library-threshold" 4 "11-30 I Aura: PERF metric=scroll_jank media_items=999 frame_count=100 within_16ms=100"
expect_status "missing-media-count" 3 "11-30 I Aura: PERF metric=scroll_jank frame_count=100 within_16ms=100"
expect_status "no-scroll-samples" 2 "11-30 I Aura: PERF metric=heap_usage used_bytes=1000000"
expect_status "jank-over-threshold" 1 "11-30 I Aura: PERF metric=scroll_jank media_items=1000 frame_count=100 within_16ms=94"

printf 'PASS: gallery scroll log analyzer fixtures (5 cases)\n'
