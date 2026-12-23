import sys
import unittest
import xml.etree.ElementTree as ET
from pathlib import Path

sys.path.insert(0, str(Path(__file__).parent))

from check_compose_string_resources import main as check_main, unlocalized_added_lines

ROOT = Path(__file__).resolve().parents[1]
ANDROID_NS = "{http://schemas.android.com/apk/res/android}"


class ComposeStringResourceGuardTest(unittest.TestCase):
    def test_rejects_new_literal_compose_text(self):
        diff = """+++ b/app/src/main/java/example/Screen.kt
+Text("Untranslated label")
"""
        self.assertEqual(1, len(unlocalized_added_lines(diff)))

    def test_rejects_literal_accessibility_and_input_copy(self):
        diff = """+++ b/app/src/main/java/example/Screen.kt
+contentDescription = "Open image"
+placeholder = "Describe this edit"
"""
        self.assertEqual(2, len(unlocalized_added_lines(diff)))

    def test_accepts_string_resources_and_non_ui_domain_strings(self):
        diff = """+++ b/app/src/main/java/example/Screen.kt
+Text(stringResource(R.string.nav_photos))
+val request = "open_ai_erase"
"""
        self.assertEqual([], unlocalized_added_lines(diff))

    def test_ignores_test_and_resource_files(self):
        diff = """+++ b/app/src/test/java/example/ScreenTest.kt
+Text("test")
+++ b/app/src/main/res/values/strings.xml
+<string name="screen_title">Title</string>
"""
        self.assertEqual([], unlocalized_added_lines(diff))

    def test_japanese_resources_cover_every_default_resource(self):
        def names(path):
            root = ET.parse(path).getroot()
            return {node.attrib["name"] for node in root.findall("string")}

        default = names(ROOT / "app/src/main/res/values/strings.xml")
        japanese = names(ROOT / "app/src/main/res/values-ja/strings.xml")
        self.assertTrue(default)
        self.assertEqual(default, japanese)

    def test_locale_config_and_manifest_register_japanese(self):
        locale_root = ET.parse(ROOT / "app/src/main/res/xml/locales_config.xml").getroot()
        locales = {node.attrib[f"{ANDROID_NS}name"] for node in locale_root.findall("locale")}
        self.assertEqual({"en", "ja"}, locales)

        manifest = ET.parse(ROOT / "app/src/main/AndroidManifest.xml").getroot()
        application = manifest.find("application")
        self.assertIsNotNone(application)
        self.assertEqual("@xml/locales_config", application.attrib[f"{ANDROID_NS}localeConfig"])


    def test_main_rejects_missing_empty_or_zero_shas(self):
        from unittest.mock import patch
        for args in (
            ["prog", "", "HEAD"],
            ["prog", "0" * 40, "HEAD"],
            ["prog", "HEAD", ""],
            ["prog", "HEAD", "0" * 40],
        ):
            with patch.object(sys, "argv", args):
                self.assertEqual(2, check_main())


if __name__ == "__main__":
    unittest.main()
