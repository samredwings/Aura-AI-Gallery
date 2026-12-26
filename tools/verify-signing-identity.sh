#!/usr/bin/env bash
set -euo pipefail

if [[ $# -ne 4 ]]; then
  echo "Usage: $0 <keystore> <store-type> <key-alias> <store-password>" >&2
  exit 2
fi

keystore_path="$1"
store_type="$2"
key_alias="$3"
store_password="$4"
expected_fingerprint="958ED07D7691B4048A96FBA6F3EA44B92FF29C68A8F61B780514A585484E57DA"

if [[ ! -s "$keystore_path" ]]; then
  echo "Signing keystore is missing or empty." >&2
  exit 1
fi
if [[ -z "$store_type" || -z "$key_alias" || -z "$store_password" ]]; then
  echo "Signing store type, alias, and password are required." >&2
  exit 1
fi
if ! command -v keytool >/dev/null 2>&1; then
  echo "keytool is required to verify the Aura signing identity." >&2
  exit 1
fi

if ! certificate_details="$(keytool -list -v \
  -keystore "$keystore_path" \
  -storetype "$store_type" \
  -alias "$key_alias" \
  -storepass "$store_password" 2>/dev/null)"; then
  echo "Could not inspect the configured signing keystore or alias." >&2
  exit 1
fi

actual_fingerprint="$(
  printf '%s\n' "$certificate_details" |
    awk 'toupper($1) == "SHA256:" { print $2; exit }' |
    tr -d '[:space:]:' |
    tr '[:lower:]' '[:upper:]'
)"
if [[ ! "$actual_fingerprint" =~ ^[0-9A-F]{64}$ ]]; then
  echo "The signing keystore did not expose a valid SHA-256 certificate fingerprint." >&2
  exit 1
fi

if [[ "$actual_fingerprint" != "$expected_fingerprint" ]]; then
  printf 'Signing certificate fingerprint mismatch. Expected %s; found %s.\n' \
    "$expected_fingerprint" "$actual_fingerprint" >&2
  exit 1
fi

printf 'Authorized Aura signing identity verified (SHA-256 %s).\n' "$actual_fingerprint"
