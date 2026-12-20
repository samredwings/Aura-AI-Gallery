import ast
import json
import unittest
from pathlib import Path

from PIL import Image


NOTEBOOK = Path(__file__).parents[1] / "aura_colab_bridge.ipynb"


class InpaintRegionContractTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        notebook = json.loads(NOTEBOOK.read_text(encoding="utf-8"))
        server_source = next(
            "".join(cell.get("source", []))
            for cell in notebook["cells"]
            if cell.get("cell_type") == "code" and "def require_token(" in "".join(cell.get("source", []))
        )
        module = ast.parse(server_source)
        helper_names = {"prepare_inpaint_region", "restore_inpaint_region"}
        helpers = [
            node for node in module.body
            if isinstance(node, ast.FunctionDef) and node.name in helper_names
        ]
        if {node.name for node in helpers} != helper_names:
            raise AssertionError("Colab server must define both full-resolution inpaint helpers")
        namespace = {"Image": Image}
        exec(compile(ast.Module(body=helpers, type_ignores=[]), str(NOTEBOOK), "exec"), namespace)
        cls.prepare = staticmethod(namespace["prepare_inpaint_region"])
        cls.restore = staticmethod(namespace["restore_inpaint_region"])

    def test_model_crop_is_bounded_to_mask_plus_context(self):
        image = Image.new("RGB", (2048, 1024), (20, 40, 60))
        mask = Image.new("L", image.size, 0)
        mask.paste(255, (900, 400, 1100, 600))

        model_image, model_mask, bounds = self.prepare(image, mask)

        self.assertLess(bounds[2] - bounds[0], image.width)
        self.assertLess(bounds[3] - bounds[1], image.height)
        self.assertLessEqual(max(model_image.size), 1024)
        self.assertEqual(model_image.size, model_mask.size)
        self.assertEqual("RGB", model_image.mode)
        self.assertEqual("L", model_mask.mode)

    def test_restoration_changes_only_pixels_in_the_reviewed_mask(self):
        image = Image.new("RGB", (320, 240), (10, 20, 30))
        mask = Image.new("L", image.size, 0)
        mask.paste(255, (120, 80, 180, 140))
        _, _, bounds = self.prepare(image, mask)
        generated = Image.new("RGB", (64, 64), (220, 180, 140))

        restored = self.restore(image, mask, generated, bounds)

        self.assertEqual(image.getpixel((20, 20)), restored.getpixel((20, 20)))
        self.assertEqual(image.getpixel((110, 90)), restored.getpixel((110, 90)))
        self.assertEqual((220, 180, 140), restored.getpixel((150, 110)))
        self.assertEqual(image.size, restored.size)

    def test_empty_or_mismatched_masks_are_rejected(self):
        image = Image.new("RGB", (128, 128), (0, 0, 0))
        empty_mask = Image.new("L", image.size, 0)
        with self.assertRaises(ValueError):
            self.prepare(image, empty_mask)
        with self.assertRaises(ValueError):
            self.prepare(image, Image.new("L", (64, 64), 255))


if __name__ == "__main__":
    unittest.main()
