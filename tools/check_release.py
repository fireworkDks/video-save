import json
import re
import subprocess
import sys
import xml.etree.ElementTree as ElementTree
from pathlib import Path, PurePosixPath


ROOT_FILES = (
    ".editorconfig", ".gitattributes", ".gitignore", "README.md", "LICENSE",
    "CHANGELOG.md", "CONTRIBUTING.md", "SECURITY.md", "THIRD_PARTY_NOTICES.md",
    "douyin_downloader.py", "server.py", "requirements-optional.txt",
    "start-android.sh", "start-windows.bat", "package.json", "package-lock.json",
)
SOURCE_DIRS = ("android", "web", "tools", "tests", "docs", ".github")
SOURCE_SUFFIXES = {".py", ".java", ".js", ".cjs", ".json", ".xml", ".html", ".css", ".md", ".ps1", ".sh", ".bat", ".yml", ".yaml", ".png", ".jpg", ".svg"}
PRIVATE_DIRS = {".git", ".android-signing", ".android-build", ".vendor", ".venv", "venv", "node_modules", "downloads", "dist", "__pycache__", ".idea", ".vscode", ".pytest_cache"}
PRIVATE_SUFFIXES = {".jks", ".keystore", ".key", ".pem", ".p12", ".pfx", ".apk", ".aab", ".mp4", ".webm", ".part", ".log", ".pyc", ".zip"}


def private_path(value: str) -> bool:
    path = PurePosixPath(value.replace("\\", "/"))
    return (
        bool(set(path.parts) & PRIVATE_DIRS)
        or path.suffix.lower() in PRIVATE_SUFFIXES
        or path.name.lower() in {"settings.json", "local.properties", "password.txt"}
        or path.name.startswith((".env", ".settings-"))
    )


def source_files(root: Path) -> list[Path]:
    root = root.resolve()
    files = [root / name for name in ROOT_FILES]
    for directory in SOURCE_DIRS:
        base = root / directory
        if not base.is_dir():
            raise ValueError(f"Missing source directory: {directory}")
        for path in base.rglob("*"):
            relative = path.relative_to(root).as_posix()
            if private_path(relative):
                continue
            if path.is_symlink():
                raise ValueError(f"Source symlinks are not packaged: {relative}")
            if path.is_file() and path.suffix.lower() in SOURCE_SUFFIXES:
                files.append(path)
    for path in files:
        if not path.is_file() or path.is_symlink() or root not in path.resolve().parents:
            raise ValueError(f"Missing or unsafe source file: {path.relative_to(root)}")
    return sorted(set(files))


def check_metadata(root: Path) -> None:
    android = "{http://schemas.android.com/apk/res/android}"
    manifest = ElementTree.parse(root / "android/AndroidManifest.xml").getroot()
    version = manifest.get(android + "versionName")
    package = json.loads((root / "package.json").read_text(encoding="utf-8"))
    lock = json.loads((root / "package-lock.json").read_text(encoding="utf-8"))
    if not version or package["version"] != version or lock["version"] != version or lock["packages"][""]["version"] != version:
        raise ValueError("Manifest, package.json and package-lock.json versions must match")
    if package.get("license") != "MIT" or not (root / "LICENSE").read_text(encoding="utf-8").startswith("MIT License"):
        raise ValueError("License metadata does not match")
    activity = (root / "android/src/com/local/douyindownloader/MainActivity.java").read_text(encoding="utf-8")
    displayed = re.findall(r"视频留存 (\d+\.\d+\.\d+)", activity)
    if not displayed or any(value != version for value in displayed):
        raise ValueError("Android displayed versions must match the manifest")
    if b"\r\n" in (root / "start-android.sh").read_bytes():
        raise ValueError("start-android.sh must use LF line endings")


def check_tracked_files(root: Path) -> str:
    try:
        result = subprocess.run(["git", "rev-parse", "--show-toplevel"], cwd=root, capture_output=True, text=True, check=False)
    except FileNotFoundError:
        return "Git unavailable; source allowlist checked, index/history not checked."
    if result.returncode != 0:
        return "No Git repository; source allowlist checked, index/history not checked."
    if Path(result.stdout.strip()).resolve() != root.resolve():
        raise ValueError("Run release checks from a dedicated repository root, not a parent repository")
    tracked = subprocess.run(["git", "ls-files", "-z"], cwd=root, capture_output=True, check=True).stdout.decode("utf-8")
    unsafe = [name for name in tracked.split("\0") if name and private_path(name)]
    if unsafe:
        raise ValueError("Private/generated files are tracked by Git: " + ", ".join(unsafe))
    return "Git tracked paths checked; manually audit staged content and commit history."


def main() -> None:
    root = Path(__file__).resolve().parent.parent
    files = source_files(root)
    check_metadata(root)
    print(check_tracked_files(root))
    print(f"Release source checks passed: {len(files)} allowlisted files. This is not a full secret scan.")


if __name__ == "__main__":
    try:
        main()
    except (ValueError, OSError, subprocess.SubprocessError) as error:
        print(f"Release check failed: {error}", file=sys.stderr)
        sys.exit(1)
