"""Regression checks for explicit attribution in all image-based theme builders."""
import json
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest
import zipfile

ROOT = Path(__file__).resolve().parents[1]
IMAGE = ROOT / "release/watermelonchat-themes/previews/mint-morning-preview.png"
BUILDERS = [ROOT / "tools/build_theme_from_image.py"] + [
    ROOT / folder / "skills/watermelonchat-theme-author/scripts/build_theme_from_image.py"
    for folder in (".agents", ".codebuddy")
]


class ThemeAuthorTest(unittest.TestCase):
    def run_builder(self, script, destination, *args):
        return subprocess.run(
            [sys.executable, str(script), "--light", str(IMAGE), "--name", "Review",
             "--id", "com.example.review", "--out", destination, "--no-fonts", *args],
            capture_output=True, text=True,
        )

    def test_unset_and_blank_author_never_create_a_package(self):
        for builder in BUILDERS:
            for args in [(), ("--author", "   ")]:
                with self.subTest(builder=builder, args=args), tempfile.TemporaryDirectory() as out:
                    result = self.run_builder(builder, out, *args)
                    self.assertNotEqual(result.returncode, 0)
                    self.assertIn("--author", result.stderr)
                    self.assertFalse(list(Path(out).glob("*.zip")))

    def test_author_is_preserved_in_manifest(self):
        for builder in BUILDERS:
            author = "Example Author" if builder == BUILDERS[0] else "馨馨"
            with self.subTest(builder=builder), tempfile.TemporaryDirectory() as out:
                result = self.run_builder(builder, out, "--author", f"  {author}  ")
                self.assertEqual(result.returncode, 0, result.stderr)
                with zipfile.ZipFile(next(Path(out).glob("*.zip"))) as archive:
                    self.assertEqual(json.loads(archive.read("manifest.json"))["author"], author)


if __name__ == "__main__":
    unittest.main()
