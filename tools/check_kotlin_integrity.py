#!/usr/bin/env python3
"""Detect common mid-write Kotlin truncation without parsing Kotlin semantics."""

from __future__ import annotations

import re
import sys
from pathlib import Path

OPEN_TO_CLOSE = {"{": "}", "(": ")", "[": "]"}
CLOSE_TO_OPEN = {value: key for key, value in OPEN_TO_CLOSE.items()}
INCOMPLETE_TAILS = (
    re.compile(r"(?:=|->|\.|\?\.)\s*$"),
    re.compile(r"\b(?:val|var)\s+[A-Za-z_]\w*\s*$"),
    re.compile(r"\b(?:return|throw|else)\s*$"),
    re.compile(r"\b(?:if|when|for|while|try|finally)\s*$"),
)


def mask_non_code(source: str, path: Path) -> tuple[str, list[str]]:
    """Replace comments and literals with spaces while preserving line breaks."""
    output = list(source)
    errors: list[str] = []
    stack: list[tuple[str, int, int]] = []
    state = "code"
    block_depth = 0
    line = 1
    column = 0
    index = 0

    def blank(start: int, end: int) -> None:
        for position in range(start, end):
            if output[position] not in "\r\n":
                output[position] = " "

    while index < len(source):
        char = source[index]
        next_two = source[index:index + 2]
        next_three = source[index:index + 3]

        if state == "code":
            if next_two == "//":
                state = "line_comment"
                blank(index, index + 2)
                index += 2
                column += 2
                continue
            if next_two == "/*":
                state = "block_comment"
                block_depth = 1
                blank(index, index + 2)
                index += 2
                column += 2
                continue
            if next_three == '"""':
                state = "raw_string"
                output[index] = "S"
                blank(index + 1, index + 3)
                index += 3
                column += 3
                continue
            if char == '"':
                state = "string"
                output[index] = "S"
                index += 1
                column += 1
                continue
            if char == "'":
                state = "char"
                output[index] = "C"
                index += 1
                column += 1
                continue
            if char in OPEN_TO_CLOSE:
                stack.append((char, line, column + 1))
            elif char in CLOSE_TO_OPEN:
                if not stack:
                    errors.append(f"{path}:{line}:{column + 1}: unexpected closing delimiter {char!r}")
                elif stack[-1][0] != CLOSE_TO_OPEN[char]:
                    expected = OPEN_TO_CLOSE[stack[-1][0]]
                    errors.append(
                        f"{path}:{line}:{column + 1}: mismatched delimiter {char!r}; expected {expected!r}"
                    )
                    stack.pop()
                else:
                    stack.pop()
        elif state == "line_comment":
            if char == "\n":
                state = "code"
            else:
                output[index] = " "
        elif state == "block_comment":
            if next_two == "/*":
                block_depth += 1
                blank(index, index + 2)
                index += 2
                column += 2
                continue
            if next_two == "*/":
                block_depth -= 1
                blank(index, index + 2)
                index += 2
                column += 2
                if block_depth == 0:
                    state = "code"
                continue
            if char not in "\r\n":
                output[index] = " "
        elif state == "raw_string":
            if next_three == '"""':
                blank(index, index + 3)
                index += 3
                column += 3
                state = "code"
                continue
            if char not in "\r\n":
                output[index] = " "
        elif state in ("string", "char"):
            if char == "\\":
                output[index] = " "
                if index + 1 < len(source):
                    if source[index + 1] not in "\r\n":
                        output[index + 1] = " "
                    index += 2
                    column += 2
                    continue
            elif (state == "string" and char == '"') or (state == "char" and char == "'"):
                output[index] = " "
                state = "code"
            elif char in "\r\n":
                errors.append(f"{path}:{line}:{column + 1}: unterminated {state} literal")
                state = "code"
            else:
                output[index] = " "

        if char == "\n":
            line += 1
            column = 0
        else:
            column += 1
        index += 1

    if state == "block_comment":
        errors.append(f"{path}: unterminated block comment")
    elif state in ("string", "char", "raw_string"):
        errors.append(f"{path}: unterminated {state.replace('_', ' ')} literal")

    for opening, open_line, open_column in stack:
        errors.append(
            f"{path}:{open_line}:{open_column}: unclosed delimiter {opening!r}; expected {OPEN_TO_CLOSE[opening]!r}"
        )

    return "".join(output), errors


def inspect_file(path: Path) -> list[str]:
    try:
        source = path.read_text(encoding="utf-8")
    except (OSError, UnicodeError) as error:
        return [f"{path}: unable to read Kotlin source: {error}"]

    masked, errors = mask_non_code(source, path)
    code_lines = [line.strip() for line in masked.splitlines() if line.strip()]
    while code_lines and re.fullmatch(r"[}\])]+;?", code_lines[-1]):
        code_lines.pop()
    if code_lines:
        tail = code_lines[-1]
        if any(pattern.search(tail) for pattern in INCOMPLETE_TAILS):
            errors.append(f"{path}: incomplete Kotlin expression/declaration at end of file: {tail!r}")
    return errors


def main() -> int:
    root = Path(sys.argv[1]).resolve() if len(sys.argv) > 1 else Path(__file__).resolve().parents[1]
    source_root = root / "app" / "src"
    if not source_root.is_dir():
        print(f"Kotlin source directory not found: {source_root}", file=sys.stderr)
        return 2

    files = sorted(source_root.rglob("*.kt"))
    if not files:
        print(f"No Kotlin source files found below {source_root}", file=sys.stderr)
        return 2

    errors = [problem for path in files for problem in inspect_file(path)]
    if errors:
        print("Kotlin source integrity check failed:", file=sys.stderr)
        for problem in errors:
            print(f" - {problem}", file=sys.stderr)
        return 1

    print(f"Kotlin source integrity check passed ({len(files)} files).")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
