from __future__ import annotations

import html
import importlib.util
import ipaddress
import json
import os
import re
import socket
import shutil
import subprocess
import tempfile
import threading
import urllib.error
import urllib.parse
import urllib.request
from dataclasses import dataclass
from html.parser import HTMLParser
from pathlib import Path
from typing import Any, Callable, Optional


PAGE_DOMAINS = ("douyin.com", "iesdouyin.com", "amemv.com")
MEDIA_DOMAINS = PAGE_DOMAINS + (
    "douyinvod.com", "douyinpic.com", "bytecdn.cn", "byteimg.com",
    "ibytedtos.com", "bytedance.com", "bytedanceapi.com", "bytescm.com",
    "snssdk.com", "ixigua.com", "byteoversea.com",
)
MOBILE_AGENT = (
    "Mozilla/5.0 (iPhone; CPU iPhone OS 17_0 like Mac OS X) "
    "AppleWebKit/605.1.15 (KHTML, like Gecko) Version/17.0 "
    "Mobile/15E148 Safari/604.1"
)
MAX_PAGE_BYTES = 6 * 1024 * 1024
MAX_VIDEO_BYTES = 2 * 1024 * 1024 * 1024
NETWORK_TIMEOUT = 20


class DownloadError(Exception):
    pass


class Cancelled(DownloadError):
    pass


class BrowserRequired(DownloadError):
    def __init__(self, video_id: str, details: list[str]):
        self.video_id = video_id
        super().__init__(
            f"已识别视频编号 {video_id}，但当前解析器没有取得视频地址；这不代表作品已删除或私密。\n"
            + "\n".join(dict.fromkeys(details))
            + "\n可使用下方“浏览器辅助”读取正常播放页面的公开媒体地址。本工具不绕过登录、付费或私密权限。"
        )


def check_cancelled(cancel: threading.Event) -> None:
    if cancel.is_set():
        raise Cancelled("已取消。")


def allowed_host(host: str, domains: tuple[str, ...]) -> bool:
    return any(host == domain or host.endswith("." + domain) for domain in domains)


def validate_url(url: str, media: bool = False, resolve_dns: bool = True) -> str:
    try:
        parsed = urllib.parse.urlsplit(url)
        host = (parsed.hostname or "").lower()
        port = parsed.port
    except ValueError as error:
        raise DownloadError("链接格式不正确。") from error
    if (
        parsed.scheme not in ("https", "http")
        or parsed.username is not None
        or parsed.password is not None
        or port not in (None, 80, 443)
        or not allowed_host(host, MEDIA_DOMAINS if media else PAGE_DOMAINS)
    ):
        raise DownloadError("链接不属于支持的抖音页面或视频域名。")
    if resolve_dns:
        try:
            addresses = socket.getaddrinfo(host, port or (443 if parsed.scheme == "https" else 80))
        except OSError as error:
            raise DownloadError("无法连接抖音，请检查网络后重试。") from error
        if not addresses or any(not ipaddress.ip_address(item[4][0]).is_global for item in addresses):
            raise DownloadError("为安全起见，不能连接本地或私有网络地址。")
    return url


def extract_share_url(text: str) -> str:
    if not isinstance(text, str) or not text.strip():
        raise DownloadError("请先粘贴抖音分享文字或视频链接。")
    if len(text) > 12000:
        raise DownloadError("分享文字过长，请只粘贴一个视频的分享内容。")
    matches = re.findall(
        r"https?://[^\s<>\"'，。！？；、【】（）]+|(?<![\w.])(?:v|www)\.douyin\.com/[^\s<>\"'，。！？；、【】（）]+",
        html.unescape(text), re.IGNORECASE,
    )
    candidates = []
    for candidate in matches:
        candidate = candidate.rstrip(".,!?;:)]}）】》\u200b")
        if not candidate.lower().startswith(("https://", "http://")):
            candidate = "https://" + candidate
        try:
            validate_url(candidate, resolve_dns=False)
            parsed = urllib.parse.urlsplit(candidate)
            if parsed.hostname != "v.douyin.com" and not video_id_from_url(candidate):
                continue
            if parsed.hostname == "v.douyin.com" and not parsed.path.strip("/"):
                continue
        except DownloadError:
            continue
        candidate = urllib.parse.urlunsplit(("https", parsed.netloc, parsed.path, parsed.query, ""))
        if candidate not in candidates:
            candidates.append(candidate)
    if not candidates:
        raise DownloadError("没有找到抖音视频链接。请在抖音中选择“分享 → 复制链接”，再粘贴整段文字。")
    if len(candidates) > 1:
        raise DownloadError("发现多个视频链接，请一次只粘贴一个视频。")
    return candidates[0]


def video_id_from_url(url: str) -> Optional[str]:
    parsed = urllib.parse.urlsplit(url)
    match = re.search(r"/(?:share/video|video)/(\d{15,22})(?:/|$)", parsed.path)
    if match:
        return match.group(1)
    query = urllib.parse.parse_qs(parsed.query)
    for name in ("modal_id", "aweme_id", "item_id"):
        value = query.get(name, [""])[0]
        if re.fullmatch(r"\d{15,22}", value):
            return value
    return None


class SafeRedirectHandler(urllib.request.HTTPRedirectHandler):
    def __init__(self, media: bool = False):
        super().__init__()
        self.media = media

    def redirect_request(self, request, response, code, message, headers, new_url):
        validate_url(new_url, media=self.media)
        return super().redirect_request(request, response, code, message, headers, new_url)


def open_url(url: str, media: bool = False, headers: Optional[dict] = None):
    validate_url(url, media=media)
    request_headers = {"User-Agent": MOBILE_AGENT, "Referer": "https://www.douyin.com/"}
    if not media:
        request_headers["Accept"] = "text/html,application/json;q=0.9,*/*;q=0.8"
    if headers:
        for key in ("User-Agent", "Referer", "Accept", "Accept-Language"):
            if key in headers:
                request_headers[key] = headers[key]
    opener = urllib.request.build_opener(urllib.request.ProxyHandler({}), SafeRedirectHandler(media))
    try:
        return opener.open(urllib.request.Request(url, headers=request_headers), timeout=NETWORK_TIMEOUT)
    except urllib.error.HTTPError as error:
        raise DownloadError(f"平台返回 HTTP {error.code}，视频可能已失效或受到访问限制。") from error
    except (urllib.error.URLError, OSError, ValueError) as error:
        raise DownloadError("网络请求失败，请检查网络；也可能是平台暂时限制访问。") from error


def fetch_page(url: str, cancel: threading.Event) -> tuple[str, str]:
    check_cancelled(cancel)
    with open_url(url) as response:
        data = response.read(MAX_PAGE_BYTES + 1)
        final_url = response.geturl()
    check_cancelled(cancel)
    if len(data) > MAX_PAGE_BYTES:
        raise DownloadError("平台返回的页面过大，无法安全解析。")
    return final_url, data.decode("utf-8", errors="replace")


class ScriptCollector(HTMLParser):
    def __init__(self):
        super().__init__(convert_charrefs=False)
        self.scripts: list[tuple[str, str]] = []
        self.current_id: Optional[str] = None
        self.parts: list[str] = []

    def handle_starttag(self, tag, attrs):
        if tag == "script":
            self.current_id = dict(attrs).get("id", "")
            self.parts = []

    def handle_data(self, data):
        if self.current_id is not None:
            self.parts.append(data)

    def handle_endtag(self, tag):
        if tag == "script" and self.current_id is not None:
            self.scripts.append((self.current_id, "".join(self.parts)))
            self.current_id = None
            self.parts = []


def page_payloads(page: str) -> list[Any]:
    collector = ScriptCollector()
    collector.feed(page)
    payloads = []
    decoder = json.JSONDecoder()
    for script_id, content in collector.scripts:
        stripped = content.strip()
        if script_id in ("RENDER_DATA", "__NEXT_DATA__", "__UNIVERSAL_DATA_FOR_REHYDRATION__"):
            try:
                payloads.append(json.loads(urllib.parse.unquote(stripped)))
            except (ValueError, RecursionError):
                pass
        for match in re.finditer(r"(?:window\.)?_+(?:ROUTER_DATA|INITIAL_STATE|NEXT_DATA|INIT_PROPS)_*\s*=\s*", content):
            try:
                payload, _ = decoder.raw_decode(content[match.end():].lstrip())
                payloads.append(payload)
            except (ValueError, RecursionError):
                pass
        if stripped.startswith("{"):
            try:
                payloads.append(json.loads(stripped))
            except (ValueError, RecursionError):
                pass
    return payloads


@dataclass
class Video:
    video_id: str
    title: str
    author: str
    duration: float
    urls: list[str]
    headers: dict[str, str]

    def public(self) -> dict:
        return {"video_id": self.video_id, "title": self.title, "author": self.author, "duration": self.duration}


def url_list(value: Any) -> list[str]:
    if not isinstance(value, dict):
        return []
    values = value.get("url_list") or value.get("urlList") or []
    return [html.unescape(item) for item in values if isinstance(item, str)] if isinstance(values, list) else []


def video_from_payload(payload: Any, expected_id: str) -> Optional[Video]:
    pending = [payload]
    count = 0
    while pending and count < 50000:
        value = pending.pop()
        count += 1
        if isinstance(value, list):
            pending.extend(value)
        elif isinstance(value, dict):
            item_id = str(value.get("aweme_id") or value.get("awemeId") or value.get("id") or "")
            video = value.get("video")
            if item_id == expected_id and isinstance(video, dict):
                urls = []
                for field in ("play_addr", "playAddr", "play_addr_h264", "download_addr", "downloadAddr"):
                    urls.extend(url_list(video.get(field)))
                urls = list(dict.fromkeys(urls))
                if not urls:
                    continue
                author = value.get("author") or {}
                duration = video.get("duration") or 0
                try:
                    duration = max(0, float(duration) / 1000)
                except (TypeError, ValueError):
                    duration = 0
                return Video(
                    expected_id, str(value.get("desc") or "抖音视频")[:500],
                    str(author.get("nickname") or "未知作者")[:100] if isinstance(author, dict) else "未知作者",
                    duration, urls, {},
                )
            pending.extend(value.values())
    return None


def resolve_with_ytdlp(
    video_id: str, cancel: threading.Event, diagnostics: Optional[list[str]] = None,
) -> Optional[Video]:
    if diagnostics is None:
        diagnostics = []
    if importlib.util.find_spec("yt_dlp") is None:
        diagnostics.append("备用解析器 yt-dlp 未安装。")
        return None
    import yt_dlp

    class QuietLogger:
        def debug(self, message):
            pass

        def warning(self, message):
            pass

        def error(self, message):
            pass

    check_cancelled(cancel)
    options = {
        "quiet": True, "no_warnings": True, "logger": QuietLogger(),
        "socket_timeout": NETWORK_TIMEOUT, "retries": 1, "extractor_retries": 1,
        "noplaylist": True, "format": "best[ext=mp4]/best", "proxy": "",
    }
    try:
        with yt_dlp.YoutubeDL(options) as downloader:
            info = downloader.extract_info(f"https://www.douyin.com/video/{video_id}", download=False)
    except Exception as error:
        check_cancelled(cancel)
        reason = str(error).lower()
        if "cookies" in reason or "403" in reason:
            diagnostics.append("备用解析器被平台拒绝访问，或需要新的浏览器 Cookie（不一定需要登录）。")
        elif "timed out" in reason or "unable to download" in reason:
            diagnostics.append("备用解析器网络请求失败。")
        else:
            diagnostics.append("备用解析器未能获取可下载的 MP4。")
        return None
    check_cancelled(cancel)
    if not info or str(info.get("id")) != video_id:
        return None
    media_url = info.get("url")
    if not isinstance(media_url, str) or info.get("protocol") in ("m3u8", "m3u8_native", "http_dash_segments"):
        return None
    return Video(
        video_id, str(info.get("title") or "抖音视频")[:500],
        str(info.get("uploader") or info.get("creator") or "未知作者")[:100],
        float(info.get("duration") or 0), [media_url], info.get("http_headers") or {},
    )


def page_diagnostic(page: str) -> str:
    if "__ac_signature" in page and "byted_acrawler" in page:
        return "平台返回了需要浏览器执行 JavaScript 的检查页。"
    for payload in page_payloads(page):
        if not isinstance(payload, dict):
            continue
        loader = payload.get("loaderData")
        if isinstance(loader, dict):
            for item in loader.values():
                if isinstance(item, dict) and item.get("itemId") and not item.get("videoInfoRes"):
                    return "分享页返回了视频编号，但未包含视频详情/播放地址，当前静态解析方式无法读取。"
    return "页面中未找到与该视频编号匹配的 MP4 播放地址。"


def video_from_browser_data(data: str, expected_id: str) -> Video:
    if not isinstance(data, str) or len(data) > 20000:
        raise DownloadError("浏览器辅助数据为空或过长。")
    try:
        info = json.loads(data)
    except (ValueError, RecursionError) as error:
        raise DownloadError("请粘贴浏览器辅助脚本生成的完整 JSON 内容，不是分享链接。") from error
    if not isinstance(info, dict) or info.get("kind") != "douyin-browser-video-v1":
        raise DownloadError("不是有效的浏览器辅助数据。")
    if info.get("video_id") != expected_id or not re.fullmatch(r"\d{15,22}", expected_id):
        raise DownloadError("辅助数据的视频编号与当前任务不一致，请打开对应的视频页面。")
    urls = info.get("urls")
    if not isinstance(urls, list) or not 1 <= len(urls) <= 6:
        raise DownloadError("辅助数据缺少可用视频地址。")
    for url in urls:
        if not isinstance(url, str) or len(url) > 6000:
            raise DownloadError("辅助数据的视频地址不正确。")
        validate_url(url, media=True, resolve_dns=False)
        linked_id = urllib.parse.parse_qs(urllib.parse.urlsplit(url).query).get("__vid", [None])[0]
        if linked_id is not None and linked_id != expected_id:
            raise DownloadError("播放地址指向其他视频，已拒绝导入。")
    duration = info.get("duration")
    if isinstance(duration, bool) or not isinstance(duration, (int, float)) or not 0 <= duration <= 86400:
        raise DownloadError("辅助数据的视频时长不正确。")
    return Video(
        expected_id, str(info.get("title") or "抖音视频")[:500],
        str(info.get("author") or "浏览器辅助")[:100], float(duration),
        list(dict.fromkeys(urls)), {},
    )


def resolve_with_browser(video_id: str, cancel: threading.Event, diagnostics: list[str]) -> Optional[Video]:
    check_cancelled(cancel)
    node = shutil.which("node")
    root = Path(__file__).resolve().parent
    if not node:
        diagnostics.append("自动浏览器未启用：缺少 Node.js，请按安装说明安装浏览器引擎。")
        return None
    if not (root / "node_modules" / "playwright-core").is_dir():
        diagnostics.append("自动浏览器依赖未安装：请在项目目录运行 npm install。")
        return None
    try:
        with tempfile.TemporaryFile() as output, tempfile.TemporaryFile() as errors:
            process = subprocess.Popen(
                [node, str(root / "tools" / "browser-resolver.cjs"), video_id], cwd=str(root),
                stdout=output, stderr=errors,
                creationflags=subprocess.CREATE_NO_WINDOW if os.name == "nt" else 0,
            )
            try:
                for attempt in range(900):
                    check_cancelled(cancel)
                    if process.poll() is not None:
                        break
                    cancel.wait(0.1)
                else:
                    diagnostics.append("自动浏览器加载超时，请检查网络或用浏览器辅助处理。")
                    return None
                check_cancelled(cancel)
                output.seek(0)
                raw = output.read(24001)
                if len(raw) > 24000:
                    raise ValueError("Browser response too large")
                result = json.loads(raw)
                if result.get("video"):
                    return video_from_browser_data(json.dumps(result["video"]), video_id)
                diagnostics.append(str(result.get("error") or "自动浏览器未取得匹配的视频地址。"))
            finally:
                if process.poll() is None:
                    if os.name == "nt":
                        subprocess.run(["taskkill", "/PID", str(process.pid), "/T", "/F"], stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL, creationflags=subprocess.CREATE_NO_WINDOW)
                    else:
                        process.terminate()
                    process.wait(timeout=10)
    except Cancelled:
        raise
    except (OSError, ValueError, subprocess.SubprocessError, DownloadError):
        diagnostics.append("自动浏览器执行失败，请检查 Node.js 和浏览器安装。")
    return None


def resolve_video(text: str, cancel: threading.Event) -> Video:
    share_url = extract_share_url(text)
    video_id = video_id_from_url(share_url)
    pages = []
    diagnostics = []
    try:
        final_url, page = fetch_page(share_url, cancel)
        video_id = video_id_from_url(final_url) or video_id
        pages.append(page)
    except Cancelled:
        raise
    except DownloadError as error:
        if not video_id:
            raise
        diagnostics.append(str(error))
    if not video_id:
        raise DownloadError("分享链接未跳转到视频页面，可能已失效，或需要在抖音中登录。请重新复制该视频链接。")
    for page in pages:
        for payload in page_payloads(page):
            video = video_from_payload(payload, video_id)
            if video:
                return video
        diagnostics.append(page_diagnostic(page))
    check_cancelled(cancel)
    try:
        _, mobile_page = fetch_page(f"https://www.iesdouyin.com/share/video/{video_id}/", cancel)
        for payload in page_payloads(mobile_page):
            video = video_from_payload(payload, video_id)
            if video:
                return video
        diagnostics.append(page_diagnostic(mobile_page))
    except Cancelled:
        raise
    except DownloadError as error:
        diagnostics.append(str(error))
    video = resolve_with_browser(video_id, cancel, diagnostics)
    if video:
        return video
    video = resolve_with_ytdlp(video_id, cancel, diagnostics)
    if video:
        return video
    raise BrowserRequired(video_id, diagnostics)


def safe_filename(title: str, video_id: str, suffix: str) -> str:
    clean = re.sub(r'[<>:"/\\|?*\x00-\x1f]', "_", title)
    clean = re.sub(r"\s+", " ", clean).strip(" .")[:60].rstrip(" .") or "抖音视频"
    clean = clean.encode("utf-8")[:180].decode("utf-8", errors="ignore").rstrip(" .") or "抖音视频"
    if re.match(r"^(?:CON|PRN|AUX|NUL|COM[1-9]|LPT[1-9])(?:\.|$)", clean, re.IGNORECASE):
        clean = "_" + clean
    return f"{clean}_{video_id}_{suffix}.mp4"


def download_video(
    video: Video, output_dir: Path, suffix: str, cancel: threading.Event,
    progress: Callable[[int, Optional[int]], None],
) -> Path:
    output_dir.mkdir(parents=True, exist_ok=True)
    destination = output_dir / safe_filename(video.title, video.video_id, suffix)
    temporary = destination.with_suffix(".mp4.part")
    last_error: Optional[Exception] = None
    for media_url in video.urls:
        check_cancelled(cancel)
        try:
            with open_url(media_url, media=True, headers=video.headers) as response:
                total_header = response.headers.get("Content-Length", "")
                total = int(total_header) if total_header.isdigit() else None
                if total is not None and total > MAX_VIDEO_BYTES:
                    raise DownloadError("视频超过 2GB，当前工具不支持下载。")
                first_chunk = response.read(64 * 1024)
                check_cancelled(cancel)
                if b"ftyp" not in first_chunk[:64]:
                    raise DownloadError("平台没有返回有效的 MP4 视频，可能需要登录或链接已过期。请重新识别链接。")
                downloaded = len(first_chunk)
                progress(downloaded, total)
                with temporary.open("xb") as target:
                    target.write(first_chunk)
                    while True:
                        check_cancelled(cancel)
                        chunk = response.read(256 * 1024)
                        if not chunk:
                            break
                        downloaded += len(chunk)
                        if downloaded > MAX_VIDEO_BYTES:
                            raise DownloadError("视频超过 2GB，已停止下载。")
                        target.write(chunk)
                        progress(downloaded, total)
                check_cancelled(cancel)
                if total is not None and downloaded != total:
                    raise DownloadError("视频传输不完整，请重新识别链接后再试。")
                if downloaded < 1024:
                    raise DownloadError("视频文件异常，未保存。")
                os.replace(temporary, destination)
                return destination
        except Cancelled:
            temporary.unlink(missing_ok=True)
            raise
        except (DownloadError, OSError, ValueError) as error:
            temporary.unlink(missing_ok=True)
            last_error = error
    if isinstance(last_error, DownloadError):
        raise last_error
    raise DownloadError("下载失败，请检查网络、剩余空间和存储权限，然后重新识别链接。") from last_error
