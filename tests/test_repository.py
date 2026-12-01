import importlib.util
import json
import tempfile
import unittest
import shutil
import subprocess
import sys
from pathlib import Path


ROOT = Path(__file__).resolve().parent.parent
SPEC = importlib.util.spec_from_file_location("release_checks", ROOT / "tools/check_release.py")
release = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(release)


class RepositoryTests(unittest.TestCase):
    def test_versions_and_license(self):
        release.check_metadata(ROOT)
        package = json.loads((ROOT / "package.json").read_text(encoding="utf-8"))
        self.assertEqual(package["engines"]["node"], ">=20")
        self.assertIn("test_android_player.cjs", package["scripts"]["test"])

    def test_source_allowlist_excludes_local_state(self):
        paths = [path.relative_to(ROOT).as_posix() for path in release.source_files(ROOT)]
        self.assertIn(".github/workflows/ci.yml", paths)
        self.assertIn("android/toolchain.ps1", paths)
        self.assertIn("LICENSE", paths)
        self.assertIn("web/index.html", paths)
        self.assertIn("web/style.css", paths)
        self.assertFalse(any(release.private_path(path) for path in paths))

    def test_sensitive_paths_are_rejected(self):
        for path in (".android-signing/password.txt", "android/private.jks", "settings.json", "downloads/video.mp4", ".env", "dist/app.apk", "tools/access.pem", "node_modules/package/index.js", "android/local.properties", "tests/__pycache__/test.pyc"):
            with self.subTest(path=path):
                self.assertTrue(release.private_path(path))
        self.assertFalse(release.private_path("android/src/MainActivity.java"))

    def test_nested_sensitive_source_is_not_packaged(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory).resolve()
            for name in release.ROOT_FILES:
                (root / name).write_text("fixture", encoding="utf-8")
            for folder in release.SOURCE_DIRS:
                (root / folder).mkdir()
            (root / "android/example.java").write_text("fixture", encoding="utf-8")
            (root / "android/password.txt").write_text("private fixture", encoding="utf-8")
            (root / "android/settings.json").write_text("{}", encoding="utf-8")
            paths = [path.relative_to(root).as_posix() for path in release.source_files(root)]
            self.assertIn("android/example.java", paths)
            self.assertNotIn("android/password.txt", paths)
            self.assertNotIn("android/settings.json", paths)

    def test_source_paths_use_resolved_root(self):
        root = ROOT.resolve()
        alias = root / "android" / ".."
        files = release.source_files(alias)
        self.assertTrue(files)
        paths = [path.relative_to(root).as_posix() for path in files]
        self.assertIn(".editorconfig", paths)
        self.assertIn("android/AndroidManifest.xml", paths)
        self.assertTrue(all(path.is_absolute() for path in files))

    @unittest.skipUnless(sys.platform == "win32", "Windows short-path regression")
    def test_source_paths_accept_windows_short_alias(self):
        import ctypes
        from ctypes import wintypes

        get_short_path = ctypes.WinDLL("kernel32", use_last_error=True).GetShortPathNameW
        get_short_path.argtypes = (wintypes.LPCWSTR, wintypes.LPWSTR, wintypes.DWORD)
        get_short_path.restype = wintypes.DWORD
        buffer = ctypes.create_unicode_buffer(32768)
        length = get_short_path(str(ROOT), buffer, len(buffer))
        self.assertGreater(length, 0)
        self.assertLess(length, len(buffer))
        alias = Path(buffer.value)
        if str(alias).casefold() == str(ROOT).casefold():
            self.skipTest("8.3 short names are not available on this filesystem")
        root = alias.resolve()
        paths = [path.relative_to(root).as_posix() for path in release.source_files(alias)]
        self.assertIn(".editorconfig", paths)
        self.assertIn("android/AndroidManifest.xml", paths)

    def test_no_personal_defaults_in_toolchain(self):
        for filename in ("build.ps1", "test.ps1", "toolchain.ps1"):
            source = (ROOT / "android" / filename).read_text(encoding="utf-8")
            self.assertNotIn("D:\\WorkApp", source)
        self.assertIn("JAVA_HOME", (ROOT / "android/toolchain.ps1").read_text(encoding="utf-8"))

    def test_ci_preserves_python39_runner_compatibility(self):
        workflow = (ROOT / ".github/workflows/ci.yml").read_text(encoding="utf-8")
        self.assertIn("runs-on: ubuntu-22.04", workflow)
        self.assertNotIn("runs-on: ubuntu-latest", workflow)
        self.assertIn("fail-fast: false", workflow)
        self.assertIn("python: ['3.9', '3.12']", workflow)
        self.assertIn("actions/setup-java@v5", workflow)

    def test_ci_uses_preinstalled_android_sdk(self):
        workflow = (ROOT / ".github/workflows/ci.yml").read_text(encoding="utf-8")
        self.assertNotIn("uses: android-actions/setup-android", workflow)
        self.assertIn("name: Use preinstalled Android SDK", workflow)
        self.assertIn('"ANDROID_SDK_ROOT=$sdk" >> $env:GITHUB_ENV', workflow)
        self.assertIn("if ($missing.Count -gt 0)", workflow)
        self.assertIn("if ($LASTEXITCODE -ne 0)", workflow)
        for component in ("android.jar", "aapt2.exe", "zipalign.exe", "d8.jar", "apksigner.jar"):
            self.assertIn(component, workflow)

    @unittest.skipUnless(shutil.which("git"), "Git is optional for an extracted source archive")
    def test_tracked_personal_config_blocks_release(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory).resolve()
            subprocess.run(["git", "init", "--quiet", str(root)], check=True, capture_output=True)
            (root / "settings.json").write_text("{}", encoding="utf-8")
            subprocess.run(["git", "add", "settings.json"], cwd=root, check=True, capture_output=True)
            with self.assertRaisesRegex(ValueError, "settings.json"):
                release.check_tracked_files(root)


if __name__ == "__main__":
    unittest.main()
