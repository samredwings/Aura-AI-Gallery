#!/usr/bin/env python3
"""Summarize per-pass Android dumpsys gfxinfo framestats as frame-time percentiles.

The raw framestats files are retained. This parser calculates an estimate using
FrameCompleted - IntendedVsync from the CSV table, excluding malformed and
non-positive rows. Pair these results with the app's FrameMetrics aggregate log;
use a Perfetto trace to investigate anomalies or disagreements.
"""
from __future__ import annotations

import argparse
import csv
import json
import math
import sys
from datetime import datetime, timezone
from pathlib import Path


def percentile(values: list[float], percent: float) -> float:
    if not values:
        raise ValueError("cannot calculate percentile of an empty sample")
    ordered = sorted(values)
    # Nearest-rank definition: ceil(p*n)-1, with p in [0,1].
    index = max(0, min(len(ordered) - 1, math.ceil(percent * len(ordered)) - 1))
    return ordered[index]


def read_frame_times(path: Path) -> list[float]:
    text = path.read_text(encoding="utf-8", errors="replace")
    lines = [line.strip() for line in text.splitlines() if line.strip()]
    header_index = next((i for i, line in enumerate(lines)
                         if line.startswith("Flags,") and "IntendedVsync" in line and "FrameCompleted" in line), None)
    if header_index is None:
        raise ValueError(f"{path}: no gfxinfo framestats CSV header found")
    reader = csv.DictReader(lines[header_index:])
    times = []
    for row in reader:
        try:
            start = int(row["IntendedVsync"])
            end = int(row["FrameCompleted"])
        except (KeyError, TypeError, ValueError):
            continue
        if start <= 0 or end <= start:
            continue
        times.append((end - start) / 1_000_000.0)
    if not times:
        raise ValueError(f"{path}: no valid positive frame intervals found")
    return times


def summarize(path: Path, times: list[float]) -> dict:
    within_16 = sum(1 for value in times if value <= 16.0)
    return {
        "source_file": str(path),
        "frames": len(times),
        "gfxinfo_within_16ms_pct": round(within_16 * 100.0 / len(times), 2),
        "gfxinfo_jank_pct": round((len(times) - within_16) * 100.0 / len(times), 2),
        "p50_ms": round(percentile(times, 0.50), 3),
        "p90_ms": round(percentile(times, 0.90), 3),
        "p95_ms": round(percentile(times, 0.95), 3),
        "p99_ms": round(percentile(times, 0.99), 3),
        "min_ms": round(min(times), 3),
        "max_ms": round(max(times), 3),
    }


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("files", nargs="+", help="one raw gfxinfo framestats dump per measured pass")
    parser.add_argument("--out", required=True)
    args = parser.parse_args(argv)
    try:
        if len(args.files) < 3:
            raise ValueError("at least three separate physical-device trial dumps are required")
        passes = []
        for name in args.files:
            path = Path(name)
            passes.append(summarize(path, read_frame_times(path)))
        output = {
            "schema": 1,
            "generated_utc": datetime.now(timezone.utc).isoformat(timespec="seconds").replace("+00:00", "Z"),
            "method": "FrameCompleted - IntendedVsync (ms), nearest-rank percentiles",
            "passes": passes,
        }
        out = Path(args.out)
        out.parent.mkdir(parents=True, exist_ok=True)
        out.write_text(json.dumps(output, indent=2, sort_keys=True) + "\n", encoding="utf-8")
        print(f"wrote {out} passes={len(passes)} frames={sum(p['frames'] for p in passes)}")
        return 0
    except (OSError, ValueError, KeyError) as exc:
        print(f"gfxinfo analysis failed: {exc}", file=sys.stderr)
        return 2


if __name__ == "__main__":
    raise SystemExit(main())
