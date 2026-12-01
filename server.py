from __future__ import annotations

import argparse
import hmac
import json
import os
import secrets
import tempfile
import threading
import time
import urllib.parse
from dataclasses import dataclass, field
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from typing import Optional

from douyin_downloader import BrowserRequired, Cancelled, DownloadError, Video, download_video, resolve_video, video_from_browser_data


ROOT = Path(__file__).resolve().parent
WEB_ROOT = ROOT / "web"
TOKEN = secrets.token_urlsafe(32)
ACTIVE_STATES = {"parsing", "downloading", "cancelling"}
SETTINGS_FILE = ROOT / "settings.json"


def default_output_dir() -> Path:
    if os.environ.get("TERMUX_VERSION") or "/com.termux/" in os.environ.get("PREFIX", ""):
        shared_downloads = Path.home() / "storage" / "downloads"
        if shared_downloads.is_dir():
            return shared_downloads / "DouyinDownloads"
    return ROOT / "downloads"


def prepare_output_dir(value: str) -> Path:
    if not isinstance(value, str) or not value.strip() or len(value) > 4096:
        raise DownloadError("请输入有效的文件夹完整路径。")
    if any(ord(character) < 32 for character in value):
        raise DownloadError("路径不能包含换行或控制字符。")
    try:
        directory = Path(value.strip()).expanduser()
        if not directory.is_absolute():
            raise DownloadError("请填写绝对路径，例如 D:\\Videos\\Douyin 或 /storage/emulated/0/Download/Douyin。")
        directory = directory.resolve()
        directory.mkdir(parents=True, exist_ok=True)
        with tempfile.TemporaryFile(dir=directory):
            pass
        return directory
    except (OSError, ValueError, RuntimeError) as error:
        raise DownloadError("无法写入该文件夹，请检查路径、存储权限和剩余空间。") from error


def load_output_dir(settings_file: Path = SETTINGS_FILE) -> Path:
    if not settings_file.exists():
        return default_output_dir()
    try:
        data = json.loads(settings_file.read_text(encoding="utf-8"))
        value = data["output_dir"]
        if not isinstance(value, str) or not value.strip() or not Path(value).expanduser().is_absolute():
            raise ValueError("Invalid saved directory")
        return Path(value).expanduser()
    except (OSError, ValueError, KeyError, TypeError, RuntimeError) as error:
        raise DownloadError("保存路径配置无法读取，请用 --output 指定目录，或检查项目内 settings.json。") from error


def persist_output_dir(settings_file: Path, directory: Path) -> None:
    temporary = None
    try:
        with tempfile.NamedTemporaryFile(mode="w", encoding="utf-8", dir=settings_file.parent, prefix=".settings-", suffix=".tmp", delete=False) as target:
            temporary = Path(target.name)
            json.dump({"output_dir": str(directory)}, target, ensure_ascii=False, indent=2)
        os.replace(temporary, settings_file)
    except OSError as error:
        raise DownloadError("无法保存路径设置，请检查工具所在文件夹是否可写。原设置未改变。") from error
    finally:
        if temporary is not None:
            temporary.unlink(missing_ok=True)


@dataclass
class Job:
    job_id: str
    status: str = "parsing"
    message: str = "正在识别；如分享页没有视频地址，会自动启动独立浏览器加载，请稍候…"
    video: Optional[Video] = None
    downloaded: int = 0
    total: Optional[int] = None
    file: Optional[Path] = None
    started: float = field(default_factory=time.monotonic)
    cancel: threading.Event = field(default_factory=threading.Event)
    browser_video_id: Optional[str] = None
    output_dir: Optional[Path] = None

    def public(self) -> dict:
        return {
            "id": self.job_id, "status": self.status, "message": self.message,
            "video": self.video.public() if self.video else None,
            "downloaded": self.downloaded, "total": self.total,
            "elapsed": max(0, time.monotonic() - self.started) if self.status in ACTIVE_STATES else 0,
            "filename": self.file.name if self.file else None,
            "file_url": f"/files/{self.job_id}" if self.file else None,
            "browser_url": f"https://www.douyin.com/video/{self.browser_video_id}" if self.browser_video_id else None,
            "file_path": str(self.file) if self.file else None,
            "output_dir": str(self.output_dir) if self.output_dir else None,
        }


class JobManager:
    def __init__(self, output_dir: Path, settings_file: Optional[Path] = None):
        self.output_dir = output_dir
        self.settings_file = settings_file
        self.lock = threading.RLock()
        self.jobs: dict[str, Job] = {}
        self.current: Optional[str] = None

    def busy(self) -> bool:
        return any(job.status in ACTIVE_STATES for job in self.jobs.values())

    def set_output_dir(self, value: str) -> str:
        with self.lock:
            if self.busy():
                raise DownloadError("任务正在处理，请等待完成或取消后再修改保存路径。")
            directory = prepare_output_dir(value)
            if self.settings_file is not None:
                persist_output_dir(self.settings_file, directory)
            self.output_dir = directory
            return str(directory)

    def start_parse(self, text: str) -> dict:
        with self.lock:
            if self.busy():
                raise DownloadError("已有任务正在处理，请先等待完成或取消。")
            while len(self.jobs) >= 30:
                del self.jobs[next(iter(self.jobs))]
            job = Job(secrets.token_hex(8))
            self.jobs[job.job_id] = job
            self.current = job.job_id
            threading.Thread(target=self.parse_worker, args=(job, text), daemon=True).start()
            return job.public()

    def finish_error(self, job: Job, error: Exception) -> None:
        with self.lock:
            if isinstance(error, BrowserRequired) and not job.cancel.is_set():
                job.browser_video_id = error.video_id
            job.status = "cancelled" if isinstance(error, Cancelled) or job.cancel.is_set() else "error"
            job.message = "已取消，可以粘贴下一个链接。" if job.status == "cancelled" else (
                str(error) if isinstance(error, DownloadError) else "处理失败，请检查网络、存储权限和剩余空间后重试。"
            )

    def parse_worker(self, job: Job, text: str) -> None:
        try:
            video = resolve_video(text, job.cancel)
            with self.lock:
                if job.cancel.is_set():
                    raise Cancelled("已取消。")
                job.video = video
                job.status = "ready"
                job.message = "识别成功，点击“下载视频”保存。"
        except Exception as error:
            self.finish_error(job, error)

    def start_download(self, job_id: str) -> dict:
        with self.lock:
            job = self.jobs.get(job_id)
            if self.busy():
                raise DownloadError("已有任务正在处理，请先等待完成或取消。")
            if not job or not job.video or job.status != "ready":
                raise DownloadError("请先重新识别视频链接。")
            job.status = "downloading"
            job.output_dir = self.output_dir
            job.message = "正在下载到本机…"
            job.started = time.monotonic()
            threading.Thread(target=self.download_worker, args=(job,), daemon=True).start()
            return job.public()

    def import_browser(self, job_id: str, data: str) -> dict:
        with self.lock:
            job = self.jobs.get(job_id)
            if self.busy():
                raise DownloadError("请先等待当前任务结束。")
            if not job or job.status != "error" or not job.browser_video_id:
                raise DownloadError("请先识别链接，出现浏览器辅助入口后再导入。")
            job.video = video_from_browser_data(data, job.browser_video_id)
            job.status = "ready"
            job.message = "已导入浏览器公开播放地址，请确认视频信息后下载。地址可能很快过期。"
            return job.public()

    def download_worker(self, job: Job) -> None:
        def progress(downloaded: int, total: Optional[int]) -> None:
            with self.lock:
                job.downloaded = downloaded
                job.total = total

        try:
            destination = download_video(job.video, job.output_dir, job.job_id, job.cancel, progress)
            with self.lock:
                job.file = destination
                job.status = "done"
                job.message = "下载完成，视频已保存到本机。"
        except Exception as error:
            self.finish_error(job, error)

    def cancel_job(self, job_id: str) -> dict:
        with self.lock:
            job = self.jobs.get(job_id)
            if not job:
                raise DownloadError("没有找到该任务，请刷新页面。")
            if job.status in ACTIVE_STATES:
                job.cancel.set()
                job.status = "cancelling"
                job.message = "正在取消，请稍候；网络请求结束后会停止。"
            elif job.status == "ready":
                job.cancel.set()
                job.status = "cancelled"
                job.message = "已取消，可以粘贴下一个链接。"
            return job.public()

    def snapshot(self, job_id: Optional[str] = None) -> Optional[dict]:
        with self.lock:
            job = self.jobs.get(job_id or self.current)
            return job.public() if job else None


class LocalServer(ThreadingHTTPServer):
    daemon_threads = True

    def __init__(self, address, manager: JobManager):
        self.manager = manager
        super().__init__(address, Handler)


class Handler(BaseHTTPRequestHandler):
    server_version = "DouyinLocal/1.0"

    def log_message(self, format, *args):
        pass

    def valid_host(self) -> bool:
        port = self.server.server_address[1]
        return self.headers.get("Host", "") in (f"127.0.0.1:{port}", f"localhost:{port}")

    def send_common_headers(self, content_type: str, length: int) -> None:
        self.send_header("Content-Type", content_type)
        self.send_header("Content-Length", str(length))
        self.send_header("Cache-Control", "no-store")
        self.send_header("X-Content-Type-Options", "nosniff")
        self.send_header("Referrer-Policy", "no-referrer")
        self.send_header("X-Frame-Options", "DENY")
        self.send_header("Content-Security-Policy", "default-src 'self'; script-src 'self'; style-src 'self'; img-src 'self'; connect-src 'self'; object-src 'none'; base-uri 'none'; frame-ancestors 'none'")

    def send_bytes(self, status: int, body: bytes, content_type: str) -> None:
        self.send_response(status)
        self.send_common_headers(content_type, len(body))
        self.end_headers()
        try:
            self.wfile.write(body)
        except (BrokenPipeError, ConnectionResetError, ConnectionAbortedError):
            pass

    def send_json(self, status: int, data: dict) -> None:
        self.send_bytes(status, json.dumps(data, ensure_ascii=False).encode("utf-8"), "application/json; charset=utf-8")

    def do_GET(self):
        if not self.valid_host():
            self.send_json(403, {"error": "仅允许从本机访问。"})
            return
        route = urllib.parse.urlsplit(self.path)
        if route.path == "/api/status":
            job_id = urllib.parse.parse_qs(route.query).get("id", [None])[0]
            self.send_json(200, {"job": self.server.manager.snapshot(job_id), "output_dir": str(self.server.manager.output_dir)})
        elif route.path.startswith("/files/"):
            self.send_file(route.path.removeprefix("/files/"))
        elif route.path in ("/", "/app.js", "/style.css", "/browser-helper.js"):
            filename = "index.html" if route.path == "/" else route.path.lstrip("/")
            body = (WEB_ROOT / filename).read_bytes()
            if filename == "index.html":
                body = body.replace(b"__CSRF_TOKEN__", TOKEN.encode("ascii"))
            content_type = {"index.html": "text/html", "app.js": "text/javascript", "style.css": "text/css", "browser-helper.js": "text/javascript"}[filename]
            self.send_bytes(200, body, content_type + "; charset=utf-8")
        else:
            self.send_json(404, {"error": "页面不存在。"})

    def send_file(self, job_id: str) -> None:
        with self.server.manager.lock:
            job = self.server.manager.jobs.get(job_id)
            path = job.file if job and job.status == "done" else None
        if not path or not path.is_file():
            self.send_json(404, {"error": "文件不存在，请重新下载。"})
            return
        try:
            with path.open("rb") as source:
                self.send_response(200)
                self.send_common_headers("video/mp4", os.fstat(source.fileno()).st_size)
                self.send_header("Content-Disposition", "attachment; filename=video.mp4; filename*=UTF-8''" + urllib.parse.quote(path.name))
                self.end_headers()
                while True:
                    chunk = source.read(256 * 1024)
                    if not chunk:
                        break
                    self.wfile.write(chunk)
        except (BrokenPipeError, ConnectionResetError, ConnectionAbortedError, OSError):
            pass

    def do_POST(self):
        if not self.valid_host() or not hmac.compare_digest(self.headers.get("X-Local-Token", ""), TOKEN):
            self.send_json(403, {"error": "页面验证已过期，请刷新本机页面。"})
            return
        origin = self.headers.get("Origin")
        if origin and origin != "http://" + self.headers.get("Host", ""):
            self.send_json(403, {"error": "不允许跨站请求。"})
            return
        if self.headers.get("Content-Type", "").split(";")[0].strip() != "application/json":
            self.send_json(415, {"error": "只接受 JSON 请求。"})
            return
        try:
            length = int(self.headers.get("Content-Length", "0"))
            if not 0 < length <= 50000:
                raise DownloadError("请求内容为空或过长。")
            data = json.loads(self.rfile.read(length))
            if not isinstance(data, dict):
                raise DownloadError("请求格式不正确。")
            if self.path == "/api/settings":
                directory = self.server.manager.set_output_dir(data.get("output_dir"))
                self.send_json(200, {"output_dir": directory, "message": "保存路径已更新，之后下载生效；已有文件不会移动。"})
                return
            elif self.path == "/api/parse":
                text = data.get("text")
                if not isinstance(text, str) or not text.strip() or len(text) > 12000:
                    raise DownloadError("请粘贴一个视频的分享内容（不超过 12000 字）。")
                result = self.server.manager.start_parse(text)
            elif self.path == "/api/browser-import":
                if not isinstance(data.get("id"), str) or not isinstance(data.get("data"), str):
                    raise DownloadError("辅助数据格式不正确。")
                result = self.server.manager.import_browser(data["id"], data["data"])
            elif self.path in ("/api/download", "/api/cancel"):
                job_id = data.get("id")
                if not isinstance(job_id, str):
                    raise DownloadError("任务编号不正确，请刷新页面。")
                result = self.server.manager.start_download(job_id) if self.path == "/api/download" else self.server.manager.cancel_job(job_id)
            else:
                self.send_json(404, {"error": "接口不存在。"})
                return
            self.send_json(200, {"job": result})
        except (ValueError, UnicodeError, DownloadError) as error:
            message = str(error) if isinstance(error, DownloadError) else "请求格式不正确。"
            self.send_json(400, {"error": message})


def main() -> None:
    parser = argparse.ArgumentParser(description="抖音视频本机下载工具，仅监听本机地址。")
    parser.add_argument("--port", type=int, default=18765, help="本机服务端口，默认 18765")
    parser.add_argument("--output", type=Path, default=None, help="本次运行使用的保存目录，优先于网页记住的设置")
    args = parser.parse_args()
    if not 1 <= args.port <= 65535:
        parser.error("端口必须在 1 到 65535 之间。")
    try:
        selected = args.output.expanduser().resolve() if args.output is not None else load_output_dir()
        output_dir = prepare_output_dir(str(selected))
        server = LocalServer(("127.0.0.1", args.port), JobManager(output_dir, SETTINGS_FILE))
    except (OSError, DownloadError) as error:
        parser.exit(1, f"无法启动：{error}\n请检查文件权限，或使用 --port 18766 更换端口。\n")
    print(f"\n抖音视频下载工具已启动\n打开：http://127.0.0.1:{args.port}\n保存到：{output_dir}\n按 Ctrl+C 停止；安卓下载期间请保持 Termux 运行。\n", flush=True)
    try:
        server.serve_forever()
    except KeyboardInterrupt:
        print("\n正在停止…", flush=True)
    finally:
        with server.manager.lock:
            for job in server.manager.jobs.values():
                job.cancel.set()
        server.server_close()


if __name__ == "__main__":
    main()
