from pathlib import Path
from zipfile import ZIP_DEFLATED, ZipFile
from check_release import check_metadata, check_tracked_files, private_path, source_files


def main() -> None:
    root = Path(__file__).resolve().parent.parent
    destination = root / "dist" / "douyin-downloader-android.zip"
    destination.parent.mkdir(parents=True, exist_ok=True)
    check_metadata(root)
    print(check_tracked_files(root))
    files = source_files(root)
    with ZipFile(destination, "w", compression=ZIP_DEFLATED) as archive:
        for path in sorted(files):
            archive.write(path, path.relative_to(root).as_posix())
    with ZipFile(destination) as archive:
        invalid = archive.testzip()
        if invalid:
            raise RuntimeError(f"压缩包校验失败：{invalid}")
        if any(private_path(name) for name in archive.namelist()):
            raise RuntimeError("源码包包含私人或生成文件。")
        for required in ("LICENSE", "CONTRIBUTING.md", "SECURITY.md", "docs/development.md"):
            if required not in archive.namelist():
                raise RuntimeError(f"源码包缺少文档：{required}")
        if "web/index.html" not in archive.namelist() or "start-android.sh" not in archive.namelist():
            raise RuntimeError("压缩包缺少运行文件。")
        script = archive.read("start-android.sh")
        if b"\r\n" in script:
            raise RuntimeError("安卓脚本需要使用 LF 换行符。")
    print(f"已生成并校验：{destination}\n大小：{destination.stat().st_size} bytes")


if __name__ == "__main__":
    main()
