import ast
import json
import math
import shutil
import subprocess
import tempfile
import unittest
from pathlib import Path


NOTEBOOK = Path(__file__).parents[1] / "aura_colab_bridge.ipynb"


class VideoSpeedRampContractTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        notebook = json.loads(NOTEBOOK.read_text(encoding="utf-8"))
        source = "".join(notebook["cells"][2]["source"])
        module = ast.parse(source)
        helpers = [
            node for node in module.body
            if isinstance(node, ast.FunctionDef) and node.name in {
                "build_speed_ramp_filter", "build_audio_replace_command",
                "build_pip_overlay_command", "display_dimensions_for_ffmpeg",
            }
        ]
        if len(helpers) != 4:
            raise AssertionError("Colab bridge must define speed-ramp, audio, PiP and display-dimension helpers")
        isolated = ast.Module(body=helpers, type_ignores=[])
        namespace = {"math": math}
        exec(compile(isolated, str(NOTEBOOK), "exec"), namespace)
        cls.build_filter = staticmethod(namespace["build_speed_ramp_filter"])
        cls.build_audio_command = staticmethod(namespace["build_audio_replace_command"])
        cls.build_pip_command = staticmethod(namespace["build_pip_overlay_command"])
        cls.display_dimensions = staticmethod(namespace["display_dimensions_for_ffmpeg"])

    def test_ramp_keeps_before_and_after_segments_at_normal_speed(self):
        graph, video_map, audio_map = self.build_filter(
            start_ms=1000, end_ms=5000, duration_ms=7000,
            speed_start=0.5, speed_end=2.0, segment_count=4, has_audio=True,
        )
        self.assertIn("trim=start=0:end=1", graph)
        self.assertIn("trim=start=5:end=7", graph)
        self.assertIn("atempo=0.6875", graph)
        self.assertIn("atempo=1.8125", graph)
        self.assertIn("concat=n=6:v=1:a=1", graph)
        self.assertEqual("[outv]", video_map)
        self.assertEqual("[outa]", audio_map)

    def test_audio_less_clip_builds_a_video_only_concat_graph(self):
        graph, video_map, audio_map = self.build_filter(
            start_ms=0, end_ms=3000, duration_ms=3000,
            speed_start=1.0, speed_end=2.0, segment_count=3, has_audio=False,
        )
        self.assertIn("concat=n=3:v=1:a=0", graph)
        self.assertNotIn("atempo", graph)
        self.assertEqual("[outv]", video_map)
        self.assertIsNone(audio_map)

    def test_invalid_times_speeds_and_segment_counts_are_rejected(self):
        invalid = [
            dict(start_ms=0, end_ms=0, duration_ms=1000, speed_start=1.0, speed_end=1.5),
            dict(start_ms=-1, end_ms=500, duration_ms=1000, speed_start=1.0, speed_end=1.5),
            dict(start_ms=0, end_ms=1200, duration_ms=1000, speed_start=1.0, speed_end=1.5),
            dict(start_ms=0, end_ms=500, duration_ms=1000, speed_start=0.2, speed_end=1.5),
            dict(start_ms=0, end_ms=500, duration_ms=1000, speed_start=1.0, speed_end=2.5),
            dict(start_ms=0, end_ms=500, duration_ms=1000, speed_start=float("nan"), speed_end=1.5),
        ]
        for case in invalid:
            with self.subTest(case=case), self.assertRaises(ValueError):
                self.build_filter(**case)
        with self.assertRaises(ValueError):
            self.build_filter(0, 500, 1000, 1.0, 1.5, segment_count=1, has_audio=False)


    @unittest.skipUnless(shutil.which("ffmpeg") and shutil.which("ffprobe"), "FFmpeg is unavailable")
    def test_ffmpeg_exports_a_ramped_clip_with_synchronized_source_audio(self):
        with tempfile.TemporaryDirectory(prefix="aura-speed-ramp-test-") as directory:
            source = Path(directory) / "source.mp4"
            output = Path(directory) / "ramped.mp4"
            subprocess.run(
                [
                    "ffmpeg", "-hide_banner", "-loglevel", "error", "-y",
                    "-f", "lavfi", "-i", "testsrc=size=160x120:rate=10:duration=3",
                    "-f", "lavfi", "-i", "sine=frequency=660:sample_rate=48000:duration=3",
                    "-shortest", "-c:v", "libx264", "-pix_fmt", "yuv420p", "-c:a", "aac", str(source),
                ],
                check=True, capture_output=True, timeout=30,
            )
            graph, video_map, audio_map = self.build_filter(
                start_ms=500, end_ms=2500, duration_ms=3000,
                speed_start=0.5, speed_end=2.0, segment_count=4, has_audio=True,
            )
            command = [
                "ffmpeg", "-hide_banner", "-loglevel", "error", "-y", "-i", str(source),
                "-filter_complex", graph, "-map", video_map, "-map", audio_map,
                "-fps_mode", "vfr", "-c:v", "libx264", "-preset", "ultrafast", "-pix_fmt", "yuv420p",
                "-c:a", "aac", str(output),
            ]
            subprocess.run(command, check=True, capture_output=True, timeout=30)
            metadata = json.loads(subprocess.check_output([
                "ffprobe", "-v", "error", "-show_entries", "format=duration",
                "-show_entries", "stream=codec_type,duration", "-of", "json", str(output),
            ], text=True, timeout=10))
            stream_types = {stream["codec_type"] for stream in metadata["streams"]}
            self.assertEqual({"video", "audio"}, stream_types)
            durations = {stream["codec_type"]: float(stream["duration"]) for stream in metadata["streams"]}
            self.assertLessEqual(abs(durations["video"] - durations["audio"]), 0.12)
            self.assertGreater(output.stat().st_size, 1000)
            self.assertAlmostEqual(float(metadata["format"]["duration"]), 2.82, delta=0.18)

    @unittest.skipUnless(shutil.which("ffmpeg") and shutil.which("ffprobe"), "FFmpeg is unavailable")
    def test_ffmpeg_exports_a_silent_input_without_inventing_an_audio_stream(self):
        with tempfile.TemporaryDirectory(prefix="aura-speed-ramp-silent-") as directory:
            source = Path(directory) / "silent.mp4"
            output = Path(directory) / "ramped-silent.mp4"
            subprocess.run(
                [
                    "ffmpeg", "-hide_banner", "-loglevel", "error", "-y",
                    "-f", "lavfi", "-i", "testsrc=size=160x120:rate=10:duration=2",
                    "-c:v", "libx264", "-pix_fmt", "yuv420p", str(source),
                ],
                check=True, capture_output=True, timeout=30,
            )
            graph, video_map, audio_map = self.build_filter(
                start_ms=0, end_ms=2000, duration_ms=2000,
                speed_start=1.0, speed_end=1.5, segment_count=4, has_audio=False,
            )
            command = [
                "ffmpeg", "-hide_banner", "-loglevel", "error", "-y", "-i", str(source),
                "-filter_complex", graph, "-map", video_map, "-an",
                "-fps_mode", "vfr", "-c:v", "libx264", "-preset", "ultrafast", "-pix_fmt", "yuv420p", str(output),
            ]
            subprocess.run(command, check=True, capture_output=True, timeout=30)
            metadata = json.loads(subprocess.check_output([
                "ffprobe", "-v", "error", "-show_entries", "stream=codec_type",
                "-of", "json", str(output),
            ], text=True, timeout=10))
            self.assertEqual(["video"], [stream["codec_type"] for stream in metadata["streams"]])
            self.assertGreater(output.stat().st_size, 1000)


    def test_audio_replacement_command_maps_only_the_selected_track_and_bounds_to_video(self):
        command = self.build_audio_command("/tmp/source.mp4", "/tmp/music.m4a", "/tmp/edited.mp4")
        self.assertIn("-stream_loop", command)
        self.assertIn("-1", command)
        self.assertIn("0:v:0", command)
        self.assertIn("1:a:0", command)
        self.assertIn("-shortest", command)
        self.assertIn("copy", command)
        self.assertIn("aac", command)
        self.assertEqual("/tmp/edited.mp4", command[-1])

    @unittest.skipUnless(shutil.which("ffmpeg") and shutil.which("ffprobe"), "FFmpeg is unavailable")
    def test_ffmpeg_replaces_source_audio_and_preserves_video_duration(self):
        with tempfile.TemporaryDirectory(prefix="aura-audio-replace-") as directory:
            source = Path(directory) / "source.mp4"
            selected_audio = Path(directory) / "selected.m4a"
            output = Path(directory) / "replaced.mp4"
            subprocess.run(
                [
                    "ffmpeg", "-hide_banner", "-loglevel", "error", "-y",
                    "-f", "lavfi", "-i", "testsrc=size=160x120:rate=10:duration=2",
                    "-f", "lavfi", "-i", "sine=frequency=440:sample_rate=48000:duration=2",
                    "-shortest", "-c:v", "libx264", "-pix_fmt", "yuv420p", "-c:a", "aac", str(source),
                ], check=True, capture_output=True, timeout=30,
            )
            subprocess.run(
                ["ffmpeg", "-hide_banner", "-loglevel", "error", "-y",
                 "-f", "lavfi", "-i", "sine=frequency=880:sample_rate=48000:duration=1",
                 "-c:a", "aac", str(selected_audio)],
                check=True, capture_output=True, timeout=30,
            )
            subprocess.run(
                self.build_audio_command(str(source), str(selected_audio), str(output)),
                check=True, capture_output=True, timeout=30,
            )
            metadata = json.loads(subprocess.check_output([
                "ffprobe", "-v", "error", "-show_entries", "format=duration",
                "-show_entries", "stream=codec_type,duration", "-of", "json", str(output),
            ], text=True, timeout=10))
            self.assertEqual({"video", "audio"}, {stream["codec_type"] for stream in metadata["streams"]})
            durations = [float(stream["duration"]) for stream in metadata["streams"]]
            self.assertLessEqual(abs(durations[0] - durations[1]), 0.12)
            self.assertAlmostEqual(float(metadata["format"]["duration"]), 2.0, delta=0.12)
            self.assertGreater(output.stat().st_size, 1000)


    def test_pip_command_places_bounded_overlay_in_requested_corner_and_time_range(self):
        command = self.build_pip_command(
            "/tmp/base.mp4", "/tmp/overlay.mp4", "/tmp/pip.mp4",
            start_ms=1000, end_ms=4000, duration_ms=6000,
            position="top_left", size_fraction=0.3,
            base_width=1920, base_height=1080,
            overlay_width=640, overlay_height=360,
        )
        graph = command[command.index("-filter_complex") + 1]
        self.assertIn("overlay=24:24", graph)
        self.assertIn("between(t,1,4)", graph)
        self.assertIn("shortest=1", graph)
        self.assertIn("scale=576:324", graph)
        self.assertIn("-stream_loop", command)
        self.assertIn("-map", command)
        self.assertIn("0:a?", command)
        self.assertEqual("/tmp/pip.mp4", command[-1])

    def test_pip_rejects_invalid_geometry_position_and_time_range(self):
        base = dict(
            video_path="v.mp4", overlay_path="o.mp4", output_path="x.mp4",
            start_ms=0, end_ms=1000, duration_ms=2000, position="bottom_right",
            size_fraction=0.3, base_width=1920, base_height=1080,
            overlay_width=640, overlay_height=360,
        )
        invalid = [
            dict(base, position="center"),
            dict(base, size_fraction=0.05),
            dict(base, size_fraction=0.8),
            dict(base, overlay_width=0),
            dict(base, end_ms=2500),
        ]
        for case in invalid:
            with self.subTest(case=case), self.assertRaises(ValueError):
                self.build_pip_command(**case)

    @unittest.skipUnless(shutil.which("ffmpeg") and shutil.which("ffprobe"), "FFmpeg is unavailable")
    def test_ffmpeg_composes_short_overlay_over_base_clip_and_preserves_audio(self):
        with tempfile.TemporaryDirectory(prefix="aura-pip-") as directory:
            base = Path(directory) / "base.mp4"
            overlay = Path(directory) / "overlay.mp4"
            output = Path(directory) / "pip.mp4"
            subprocess.run(
                ["ffmpeg", "-hide_banner", "-loglevel", "error", "-y",
                 "-f", "lavfi", "-i", "testsrc=size=320x240:rate=10:duration=2",
                 "-f", "lavfi", "-i", "sine=frequency=440:sample_rate=48000:duration=2",
                 "-shortest", "-c:v", "libx264", "-pix_fmt", "yuv420p", "-c:a", "aac", str(base)],
                check=True, capture_output=True, timeout=30,
            )
            subprocess.run(
                ["ffmpeg", "-hide_banner", "-loglevel", "error", "-y",
                 "-f", "lavfi", "-i", "color=c=red:s=96x64:r=10:d=0.7",
                 "-c:v", "libx264", "-pix_fmt", "yuv420p", str(overlay)],
                check=True, capture_output=True, timeout=30,
            )
            command = self.build_pip_command(
                str(base), str(overlay), str(output),
                start_ms=500, end_ms=1500, duration_ms=2000,
                position="bottom_right", size_fraction=0.3,
                base_width=320, base_height=240,
                overlay_width=96, overlay_height=64,
            )
            subprocess.run(command, check=True, capture_output=True, timeout=30)
            metadata = json.loads(subprocess.check_output([
                "ffprobe", "-v", "error", "-show_entries", "format=duration",
                "-show_entries", "stream=codec_type,duration", "-of", "json", str(output),
            ], text=True, timeout=10))
            types = {stream["codec_type"] for stream in metadata["streams"]}
            self.assertEqual({"video", "audio"}, types)
            self.assertAlmostEqual(float(metadata["format"]["duration"]), 2.0, delta=0.12)
            self.assertGreater(output.stat().st_size, 1000)


    def test_ffmpeg_display_dimensions_swap_for_quarter_turn_display_matrices(self):
        self.assertEqual((360, 640), self.display_dimensions({
            "width": 640, "height": 360,
            "side_data_list": [{"rotation": 90}],
        }))
        self.assertEqual((360, 640), self.display_dimensions({
            "width": 640, "height": 360,
            "side_data_list": [{"rotation": -270}],
        }))
        self.assertEqual((640, 360), self.display_dimensions({
            "width": 640, "height": 360,
            "side_data_list": [{"rotation": 180}],
        }))
        self.assertEqual((640, 360), self.display_dimensions({
            "width": 640, "height": 360,
        }))

    def test_ffmpeg_display_dimensions_fall_back_to_legacy_rotate_tags(self):
        self.assertEqual((360, 640), self.display_dimensions({
            "width": 640, "height": 360, "tags": {"rotate": "90"},
        }))
        self.assertEqual((640, 360), self.display_dimensions({
            "width": 640, "height": 360, "tags": {"rotate": "180"},
        }))
        with self.assertRaises(ValueError):
            self.display_dimensions({
                "width": 640, "height": 360, "tags": {"rotate": "sideways"},
            })

    def test_ffmpeg_display_dimensions_reject_missing_or_invalid_frame_size(self):
        for stream in ({}, {"width": 0, "height": 360}, {"width": 640, "height": -1}):
            with self.subTest(stream=stream), self.assertRaises(ValueError):
                self.display_dimensions(stream)


    @unittest.skipUnless(shutil.which("ffmpeg") and shutil.which("ffprobe"), "FFmpeg is unavailable")
    def test_ffmpeg_pip_uses_display_dimensions_for_portrait_base_video(self):
        with tempfile.TemporaryDirectory(prefix="aura-pip-rotated-") as directory:
            raw_base = Path(directory) / "base-landscape.mp4"
            base = Path(directory) / "base-portrait-tagged.mp4"
            overlay = Path(directory) / "overlay.mp4"
            output = Path(directory) / "pip-portrait.mp4"
            subprocess.run(
                ["ffmpeg", "-hide_banner", "-loglevel", "error", "-y",
                 "-f", "lavfi", "-i", "testsrc=size=320x180:rate=10:duration=2",
                 "-c:v", "libx264", "-pix_fmt", "yuv420p", str(raw_base)],
                check=True, capture_output=True, timeout=30,
            )
            # FFmpeg 8 writes a display matrix from its input display-rotation option.
            subprocess.run(
                ["ffmpeg", "-hide_banner", "-loglevel", "error", "-y",
                 "-display_rotation:v:0", "90", "-i", str(raw_base),
                 "-c", "copy", str(base)],
                check=True, capture_output=True, timeout=30,
            )
            subprocess.run(
                ["ffmpeg", "-hide_banner", "-loglevel", "error", "-y",
                 "-f", "lavfi", "-i", "color=c=red:s=80x50:r=10:d=0.8",
                 "-c:v", "libx264", "-pix_fmt", "yuv420p", str(overlay)],
                check=True, capture_output=True, timeout=30,
            )
            base_probe = json.loads(subprocess.check_output([
                "ffprobe", "-v", "error", "-select_streams", "v:0",
                "-show_entries", "stream=width,height:stream_side_data=rotation:stream_tags=rotate",
                "-of", "json", str(base),
            ], text=True, timeout=10))
            display_width, display_height = self.display_dimensions(base_probe["streams"][0])
            self.assertEqual((180, 320), (display_width, display_height))
            command = self.build_pip_command(
                str(base), str(overlay), str(output),
                start_ms=0, end_ms=2000, duration_ms=2000,
                position="bottom_right", size_fraction=0.3,
                base_width=display_width, base_height=display_height,
                overlay_width=80, overlay_height=50,
            )
            subprocess.run(command, check=True, capture_output=True, timeout=30)
            output_probe = json.loads(subprocess.check_output([
                "ffprobe", "-v", "error", "-select_streams", "v:0",
                "-show_entries", "stream=width,height", "-of", "json", str(output),
            ], text=True, timeout=10))
            self.assertEqual((180, 320), (
                output_probe["streams"][0]["width"], output_probe["streams"][0]["height"],
            ))


if __name__ == "__main__":
    unittest.main()
