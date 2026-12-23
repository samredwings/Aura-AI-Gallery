#!/usr/bin/env python3
"""Reject new hard-coded user-facing Compose strings in changed production Kotlin lines."""
from __future__ import annotations

import re
import subprocess
import sys

PATTERNS = (
    re.compile(r"\b(?:Text|TextButton|Button|OutlinedButton)\s*\(\s*(?:text\s*=\s*)?[\"']"),
    re.compile(r"\bcontentDescription\s*=\s*[\"']"),
    re.compile(r"\bplaceholder\s*=\s*[\"']"),
    re.compile(r"\bhint\s*=\s*[\"']"),
)


def unlocalized_added_lines(diff: str) -> list[str]:
    violations: list[str] = []
    current_file = ""
    for line in diff.splitlines():
        if line.startswith("+++ b/"):
            current_file = line[6:]
        elif line.startswith("+") and not line.startswith("+++"):
            if current_file.startswith("app/src/main/java/") and any(pattern.search(line[1:]) for pattern in PATTERNS):
                violations.append(f"{current_file}: {line[1:].strip()}")
    return violations


def main() -> int:
    if len(sys.argv) != 3:
        print("Usage: check-compose-string-resources.py BASE_SHA HEAD_SHA", file=sys.stderr)
        return 2
    base, head = sys.argv[1:3]
    if not base or set(base) == {"0"} or not head or set(head) == {"0"}:
        print(
            "Error: Valid BASE_SHA and HEAD_SHA are required for added-string diff check.",
            file=sys.stderr,
        )
        return 2
    result = subprocess.run(
        ["git", "diff", "--unified=0", base, head, "--", "app/src/main/java"],
        check=True,
        capture_output=True,
        text=True,
    )
    violations = unlocalized_added_lines(result.stdout)
    if violations:
        print("New hard-coded Compose UI strings must use stringResource(R.string.*):", file=sys.stderr)
        print("\n".join(violations), file=sys.stderr)
        return 1
    print("No newly added hard-coded Compose UI strings detected.")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
