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
    output="$(awk -v minimum_media_items=1000 -v minimum_passes=3 -f "$ANALYZER" "$TEMP_DIR/$name.log" 2>&1)"
    actual_status=$?
    set -e

    if [[ "$actual_status" -ne "$expected_status" ]]; then
        printf 'FAIL: %s expected exit %s, got %s\n%s\n' "$name" "$expected_status" "$actual_status" "$output" >&2
        exit 1
    fi
}

expect_status "passing-three-warmed-passes" 0 "$(cat <<'LOG'
AURA_BENCHMARK_PASS pass=1
11-30 I Aura: PERF metric=scroll_jank media_items=1000 frame_count=100 within_16ms=96
11-30 I Aura: PERF metric=scroll_jank media_items=1200 frame_count=100 within_16ms=98
AURA_BENCHMARK_PASS pass=2
11-30 I Aura: PERF metric=scroll_jank media_items=1000 frame_count=100 within_16ms=97
AURA_BENCHMARK_PASS pass=3
11-30 I Aura: PERF metric=scroll_jank media_items=1000 frame_count=100 within_16ms=96
LOG
)"

expect_status "below-library-threshold" 4 "$(cat <<'LOG'
AURA_BENCHMARK_PASS pass=1
11-30 I Aura: PERF metric=scroll_jank media_items=999 frame_count=100 within_16ms=100
LOG
)"
expect_status "missing-media-count" 3 "$(cat <<'LOG'
AURA_BENCHMARK_PASS pass=1
11-30 I Aura: PERF metric=scroll_jank frame_count=100 within_16ms=100
LOG
)"
expect_status "no-scroll-samples" 2 "AURA_BENCHMARK_PASS pass=1
11-30 I Aura: PERF metric=heap_usage used_bytes=1000000"
expect_status "jank-over-threshold" 1 "$(cat <<'LOG'
AURA_BENCHMARK_PASS pass=1
11-30 I Aura: PERF metric=scroll_jank media_items=1000 frame_count=100 within_16ms=94
AURA_BENCHMARK_PASS pass=2
11-30 I Aura: PERF metric=scroll_jank media_items=1000 frame_count=100 within_16ms=94
AURA_BENCHMARK_PASS pass=3
11-30 I Aura: PERF metric=scroll_jank media_items=1000 frame_count=100 within_16ms=94
LOG
)"
expect_status "too-few-measurement-passes" 5 "$(cat <<'LOG'
AURA_BENCHMARK_PASS pass=1
11-30 I Aura: PERF metric=scroll_jank media_items=1000 frame_count=100 within_16ms=99
AURA_BENCHMARK_PASS pass=2
11-30 I Aura: PERF metric=scroll_jank media_items=1000 frame_count=100 within_16ms=99
LOG
)"
expect_status "pass-without-scroll-samples" 6 "$(cat <<'LOG'
AURA_BENCHMARK_PASS pass=1
11-30 I Aura: PERF metric=scroll_jank media_items=1000 frame_count=100 within_16ms=99
AURA_BENCHMARK_PASS pass=2
11-30 I Aura: PERF metric=heap_usage used_bytes=1000000
AURA_BENCHMARK_PASS pass=3
11-30 I Aura: PERF metric=scroll_jank media_items=1000 frame_count=100 within_16ms=99
LOG
)"

# Exercise runner validation without requiring a connected Android device.
mkdir -p "$TEMP_DIR/fake-bin"
printf '#!/usr/bin/env sh\nexit 0\n' > "$TEMP_DIR/fake-bin/adb"
chmod +x "$TEMP_DIR/fake-bin/adb"
: > "$TEMP_DIR/fake.apk"

expect_runner_error() {
    local name="$1"
    local variable="$2"
    local value="$3"
    local expected_message="$4"
    local output
    local actual_status
    set +e
    output="$(env PATH="$TEMP_DIR/fake-bin:$PATH" AURA_BENCHMARK_SWIPES=10 "$variable=$value" \
        bash "$SCRIPT_DIR/benchmark-gallery-scroll.sh" "$TEMP_DIR/fake.apk" 2>&1)"
    actual_status=$?
    set -e
    if [[ "$actual_status" -ne 2 ]] || [[ "$output" != *"$expected_message"* ]]; then
        printf 'FAIL: %s expected exit 2 containing %s, got %s\n%s\n' \
            "$name" "$expected_message" "$actual_status" "$output" >&2
        exit 1
    fi
}

expect_runner_error "rejects-fewer-than-three-passes" AURA_BENCHMARK_PASSES 2 "At least three measured passes are required."
expect_runner_error "rejects-zero-warmup-swipes" AURA_BENCHMARK_WARMUP_SWIPES 0 "AURA_BENCHMARK_WARMUP_SWIPES must be greater than zero."

printf 'PASS: gallery benchmark fixtures (9 cases)\n'
