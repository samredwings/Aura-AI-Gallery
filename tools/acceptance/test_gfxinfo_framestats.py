#!/usr/bin/env python3
import tempfile
import unittest
from pathlib import Path

from analyze_gfxinfo_framestats import percentile, read_frame_times, summarize


HEADER = "Flags,IntendedVsync,FrameTimelineVsyncId,InputEventId,HandleInputStart,AnimationStart,PerformTraversalsStart,DrawStart,FrameDeadline,FrameStartTime,FrameInterval,FrameCompleted"


def row(start, end, flags=0):
    # Only the fields consumed by the parser need values; DictReader tolerates
    # empty values in the remaining columns.
    values = [str(flags), str(start)] + [""] * 9 + [str(end)]
    return ",".join(values)


class GfxInfoFrameStatsTests(unittest.TestCase):
    def test_reads_android_framestats_and_excludes_invalid_rows(self):
        content = "Profile data in ms:\n" + HEADER + "\n" + "\n".join([
            row(1_000_000_000, 1_008_000_000),
            row(1_016_000_000, 1_032_000_000),
            row(1_048_000_000, 1_060_000_000),
            row(1_064_000_000, 0),
            row(1_080_000_000, 1_080_000_000),
        ])
        with tempfile.TemporaryDirectory() as temp_dir:
            path = Path(temp_dir) / "trial-1.txt"
            path.write_text(content, encoding="utf-8")
            self.assertEqual(read_frame_times(path), [8.0, 16.0, 12.0])

    def test_percentile_uses_nearest_rank(self):
        self.assertEqual(percentile([9.0, 1.0, 5.0, 2.0], 0.50), 2.0)
        self.assertEqual(percentile([9.0, 1.0, 5.0, 2.0], 0.95), 9.0)

    def test_summary_reports_distribution_and_jank(self):
        result = summarize(Path("trial.txt"), [8.0, 12.0, 16.0, 20.0])
        self.assertEqual(result["frames"], 4)
        self.assertEqual(result["gfxinfo_within_16ms_pct"], 75.0)
        self.assertEqual(result["gfxinfo_jank_pct"], 25.0)
        self.assertEqual(result["p50_ms"], 12.0)
        self.assertEqual(result["p95_ms"], 20.0)

    def test_rejects_missing_framestats_header(self):
        with tempfile.TemporaryDirectory() as temp_dir:
            path = Path(temp_dir) / "bad.txt"
            path.write_text("no stats\n", encoding="utf-8")
            with self.assertRaisesRegex(ValueError, "CSV header"):
                read_frame_times(path)

    def test_rejects_empty_valid_frame_set(self):
        with tempfile.TemporaryDirectory() as temp_dir:
            path = Path(temp_dir) / "empty.txt"
            path.write_text(HEADER + "\n" + row(1_000, 0) + "\n", encoding="utf-8")
            with self.assertRaisesRegex(ValueError, "no valid"):
                read_frame_times(path)


if __name__ == "__main__":
    unittest.main()
