#!/usr/bin/env python3
"""Static contract tests for the Colab optical-flow video text tracking endpoint."""
import ast
import json
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
NOTEBOOK = ROOT / "tools/colab/aura_colab_bridge.ipynb"
CLIENT = ROOT / "app/src/main/java/ai/sakana/aura/gallery/data/agent/ColabBridgeClient.kt"
VIEW_MODEL = ROOT / "app/src/main/java/ai/sakana/aura/gallery/presentation/VideoEditorViewModel.kt"
SCREEN = ROOT / "app/src/main/java/ai/sakana/aura/gallery/presentation/VideoEditorScreen.kt"


def main():
    notebook = json.loads(NOTEBOOK.read_text(encoding="utf-8"))
    video_source = next(
        "".join(cell.get("source", []))
        for cell in notebook["cells"]
        if "def edit_video(" in "".join(cell.get("source", []))
    )
    tree = ast.parse(video_source)
    functions = {node.name: node for node in tree.body if isinstance(node, (ast.FunctionDef, ast.AsyncFunctionDef))}
    assert "build_tracked_text_masks" in functions
    assert "edit_video" in functions
    helper = ast.get_source_segment(video_source, functions["build_tracked_text_masks"])
    endpoint = ast.get_source_segment(video_source, functions["edit_video"])
    assert "calcOpticalFlowFarneback" in helper
    assert "cv2.remap" in helper
    assert "anchor_index" in helper
    assert "anchor_ms: int = Form(default=0)" in endpoint
    assert "build_tracked_text_masks(capture" in endpoint
    assert "tracked_path" in endpoint and "cv2.IMREAD_GRAYSCALE" in endpoint
    assert "cv2.boundingRect((current_mask > 0)" in endpoint
    assert "anchor_ms" in CLIENT.read_text(encoding="utf-8")
    assert "anchorMillis =" in VIEW_MODEL.read_text(encoding="utf-8") or "anchorMillis =" in SCREEN.read_text(encoding="utf-8")
    assert "playheadMillis, replacementText" in SCREEN.read_text(encoding="utf-8")
    print("Colab video tracking contract: PASS")


if __name__ == "__main__":
    main()
