#!/usr/bin/env python3
"""Restore the checked-in, compressed Gradle dependency-verification metadata."""
from __future__ import annotations

import argparse
import gzip
import hashlib
import os
import tempfile
from pathlib import Path

ARCHIVE_SHA256 = "5db9bc7cb2f34d65e5523d4ae73de62ae10df20ba08e388bbbb321ad9fe3bf73"
METADATA_SHA256 = "10f9ea16221ac953ecbeba89eaf6959b20dc0b40ab764d3826fa0ea9e18d1ba5"
METADATA_SIZE = 417_197


def sha256_file(path: Path) -> str:
    digest = hashlib.sha256()
    with path.open("rb") as source:
        for block in iter(lambda: source.read(1024 * 1024), b""):
            digest.update(block)
    return digest.hexdigest()


def restore(archive: Path, output: Path) -> None:
    archive_hash = sha256_file(archive)
    if archive_hash != ARCHIVE_SHA256:
        raise ValueError(f"Verification metadata archive SHA-256 mismatch: {archive_hash}")

    output.parent.mkdir(parents=True, exist_ok=True)
    descriptor, temporary_name = tempfile.mkstemp(
        prefix=output.name + ".", suffix=".tmp", dir=output.parent
    )
    os.close(descriptor)
    temporary = Path(temporary_name)
    try:
        with gzip.open(archive, "rb") as source, temporary.open("wb") as destination:
            for block in iter(lambda: source.read(1024 * 1024), b""):
                destination.write(block)
        actual_size = temporary.stat().st_size
        if actual_size != METADATA_SIZE:
            raise ValueError(f"Verification metadata size mismatch: {actual_size}")
        metadata_hash = sha256_file(temporary)
        if metadata_hash != METADATA_SHA256:
            raise ValueError(f"Verification metadata SHA-256 mismatch: {metadata_hash}")
        os.replace(temporary, output)
    finally:
        temporary.unlink(missing_ok=True)


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument(
        "--archive", type=Path,
        default=Path("gradle/verification-metadata.xml.gz"),
    )
    parser.add_argument(
        "--output", type=Path,
        default=Path("gradle/verification-metadata.xml"),
    )
    args = parser.parse_args()
    try:
        restore(args.archive, args.output)
    except (OSError, ValueError) as error:
        parser.exit(1, f"ERROR: {error}\n")
    print(f"Restored and verified {args.output} ({METADATA_SIZE} bytes, SHA-256 {METADATA_SHA256}).")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
