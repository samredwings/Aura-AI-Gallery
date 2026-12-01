#!/usr/bin/env bash
set -euo pipefail
SCRIPT_DIR="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"
ROOT="${1:-${SCRIPT_DIR}/..}"
python3 "${SCRIPT_DIR}/check_kotlin_integrity.py" "${ROOT}"
