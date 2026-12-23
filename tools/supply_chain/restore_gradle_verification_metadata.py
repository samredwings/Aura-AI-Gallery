#!/usr/bin/env python3
"""Restore the checked-in, compressed Gradle dependency-verification metadata."""
from __future__ import annotations

import argparse
import gzip
import hashlib
import os
import tempfile
from pathlib import Path

ARCHIVE_SHA256 = "f73eecc2fa0b348114821897eef2accf02661c7d59d4612551e7b1e4c864beac"
METADATA_SHA256 = "bddc8f036fa5e1702b2298f8359b486f27b6046204aa055027321c3436dfce8b"
METADATA_SIZE = 422_461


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
