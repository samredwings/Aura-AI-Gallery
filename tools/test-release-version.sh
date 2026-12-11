#!/usr/bin/env bash
set -euo pipefail

root="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$root"

assert_version() {
  local ref="$1"
  local run_number="$2"
  local expected="$3"
  local output
  output="$(GITHUB_REF_NAME="$ref" GITHUB_RUN_NUMBER="$run_number" ./gradlew --no-daemon -q :app:printResolvedVersion)"
  grep -Fxq "AURA_VERSION_NAME=$expected" <<<"$output" || {
    printf 'Expected version name %s for ref %s, got:\n%s\n' "$expected" "$ref" "$output" >&2
    return 1
  }
}

assert_version "v1.2.3" "42" "1.2.3"
assert_version "refs/heads/main" "42" "0.1.0-42"

if GITHUB_REF_NAME="v1.invalid" GITHUB_RUN_NUMBER="42" ./gradlew --no-daemon -q :app:printResolvedVersion >/dev/null 2>&1; then
  echo "Malformed version tags must fail the build." >&2
  exit 1
fi

echo "Release version policy checks passed."
