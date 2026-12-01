import subprocess
import tempfile
import unittest
from pathlib import Path


REPO_ROOT = Path(__file__).resolve().parents[1]
CHECKER = REPO_ROOT / "tools" / "check_kotlin_integrity.py"


class KotlinIntegrityCheckerTest(unittest.TestCase):
    def run_checker(self, source: str) -> subprocess.CompletedProcess[str]:
        with tempfile.TemporaryDirectory() as temporary:
            root = Path(temporary)
            source_file = root / "app" / "src" / "main" / "Example.kt"
            source_file.parent.mkdir(parents=True)
            source_file.write_text(source, encoding="utf-8")
            return subprocess.run(
                ["python3", str(CHECKER), str(root)],
                check=False,
                capture_output=True,
                text=True,
            )

    def test_accepts_balanced_kotlin_and_ignores_braces_in_comments_and_strings(self):
        result = self.run_checker(
            'fun example() {\n'
            '    val message = "a } brace"\n'
            '    val raw = """{ still a string }"""\n'
            '    /* outer { /* nested } */ comment */\n'
            '    // ignored }\n'
            '    println(message + raw)\n'
            '}\n'
        )
        self.assertEqual(0, result.returncode, result.stderr + result.stdout)

    def test_rejects_unclosed_delimiter_from_truncated_file(self):
        result = self.run_checker("fun example() {\n    if (true) {\n        println(\"unfinished\")\n")
        self.assertNotEqual(0, result.returncode)
        self.assertIn("unclosed", (result.stderr + result.stdout).lower())

    def test_rejects_incomplete_expression_at_end_of_file(self):
        result = self.run_checker("fun example() {\n    val result =\n}\n")
        self.assertNotEqual(0, result.returncode)
        self.assertIn("incomplete", (result.stderr + result.stdout).lower())

    def test_rejects_mismatched_delimiters(self):
        result = self.run_checker("fun example() {\n    val items = listOf(1, 2]\n}\n")
        self.assertNotEqual(0, result.returncode)
        self.assertIn("mismatched", (result.stderr + result.stdout).lower())

    def test_rejects_unterminated_string_or_comment(self):
        for source in ('val text = "never closed\n', '/* never closed\n'):
            with self.subTest(source=source):
                result = self.run_checker(source)
                self.assertNotEqual(0, result.returncode)


if __name__ == "__main__":
    unittest.main()
