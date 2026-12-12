from pathlib import Path
import unittest


class DatabaseMigrationStringTest(unittest.TestCase):
    def test_migration_sql_does_not_escape_backticks_in_kotlin_strings(self):
        source = Path(
            "app/src/main/java/ai/sakana/aura/gallery/data/local/AuraGalleryDatabase.kt"
        ).read_text(encoding="utf-8")
        self.assertNotIn("\\`", source)


if __name__ == "__main__":
    unittest.main()
