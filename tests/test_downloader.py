import io
import json
import tempfile
import threading
import unittest
import urllib.parse
from pathlib import Path
from unittest.mock import patch

import douyin_downloader as downloader


VIDEO_ID = "7123456789012345678"
MEDIA_URL = "https://v3.example.douyinvod.com/video.mp4"


def payload(video_id=VIDEO_ID):
    return {
        "loaderData": {
            "video_(id)/page": {
                "videoInfoRes": {
                    "item_list": [{
                        "aweme_id": video_id, "desc": "测试视频 / 标题",
                        "author": {"nickname": "测试作者"},
                        "video": {"duration": 12340, "play_addr": {"url_list": [MEDIA_URL]}},
                    }],
                },
            },
        },
    }


class Response(io.BytesIO):
    def __init__(self, data, headers=None):
        super().__init__(data)
        self.headers = headers or {}


class ShareLinkTests(unittest.TestCase):
    def test_chinese_share_text(self):
        text = "3.45 复制打开抖音，看看测试！ https://v.douyin.com/AbCdEf/ 11/30 ABC:/"
        self.assertEqual(downloader.extract_share_url(text), "https://v.douyin.com/AbCdEf/")

    def test_chinese_punctuation(self):
        self.assertEqual(downloader.extract_share_url("视频（https://v.douyin.com/AbCd/）。"), "https://v.douyin.com/AbCd/")

    def test_bare_short_link(self):
        self.assertEqual(downloader.extract_share_url("v.douyin.com/ABC/"), "https://v.douyin.com/ABC/")

    def test_user_escaped_share_link(self):
        text = r'9.43 复制打开抖音，看看【小小梦工厂 | 看动画学英语的作品】 https\://v.douyin.com/ft5-vBTEPWE/ :7pm HVY:/'
        self.assertEqual(downloader.extract_share_url(text), "https://v.douyin.com/ft5-vBTEPWE/")

    def test_desktop_modal_link(self):
        url = f"https://www.douyin.com/?modal_id={VIDEO_ID}"
        self.assertEqual(downloader.extract_share_url(url), url)
        self.assertEqual(downloader.video_id_from_url(url), VIDEO_ID)

    def test_normal_video_link(self):
        url = f"https://www.douyin.com/video/{VIDEO_ID}?foo=bar"
        self.assertEqual(downloader.extract_share_url(url), url)

    def test_mobile_video_link(self):
        self.assertEqual(downloader.video_id_from_url(f"https://www.iesdouyin.com/share/video/{VIDEO_ID}/"), VIDEO_ID)

    def test_duplicate_link(self):
        url = "https://v.douyin.com/ABC/"
        self.assertEqual(downloader.extract_share_url(f"{url} {url}"), url)

    def test_multiple_links_rejected(self):
        with self.assertRaisesRegex(downloader.DownloadError, "多个"):
            downloader.extract_share_url("https://v.douyin.com/ABC/ https://v.douyin.com/DEF/")

    def test_invalid_links(self):
        for text in (
            "", "普通文字", "https://evil.example/video", "https://www.douyin.com/",
            "https://v.douyin.com/", "https://www.douyin.com/user/123",
            "https://www.douyin.com.evil.example/video/" + VIDEO_ID,
            "https://v.douyin.com@evil.example/ABC/", "https://evil@v.douyin.com/ABC/",
            "https://v.douyin.com:9999/ABC/", "https://www.tiktok.com/video/" + VIDEO_ID,
            "文字" * 12001,
        ):
            with self.subTest(text=text[:100]), self.assertRaises(downloader.DownloadError):
                downloader.extract_share_url(text)

    def test_public_dns_only(self):
        with patch("socket.getaddrinfo", return_value=[(2, 1, 6, "", ("127.0.0.1", 443))]):
            with self.assertRaisesRegex(downloader.DownloadError, "私有"):
                downloader.validate_url("https://v.douyin.com/ABC/")
        with patch("socket.getaddrinfo", return_value=[(2, 1, 6, "", ("8.8.8.8", 443))]):
            downloader.validate_url("https://v.douyin.com/ABC/")

    def test_private_redirect_rejected(self):
        handler = downloader.SafeRedirectHandler(media=True)
        with self.assertRaises(downloader.DownloadError):
            handler.redirect_request(None, None, 302, "", {}, "http://127.0.0.1/admin")

    def test_url_allowlists(self):
        for url in ("file:///etc/passwd", "http://localhost/video", "https://evil.example/test", "https://douyinvod.com.evil.example/test"):
            with self.subTest(url=url), self.assertRaises(downloader.DownloadError):
                downloader.validate_url(url, media=True, resolve_dns=False)
        downloader.validate_url(MEDIA_URL, media=True, resolve_dns=False)


class PayloadTests(unittest.TestCase):
    def setUp(self):
        browser = patch("douyin_downloader.resolve_with_browser", return_value=None)
        self.browser = browser.start()
        self.addCleanup(browser.stop)

    def test_router_data(self):
        page = "<script>window._ROUTER_DATA = " + json.dumps(payload()) + ";</script>"
        values = downloader.page_payloads(page)
        self.assertEqual(len(values), 1)
        video = downloader.video_from_payload(values[0], VIDEO_ID)
        self.assertEqual(video.author, "测试作者")
        self.assertEqual(video.duration, 12.34)
        self.assertEqual(video.urls, [MEDIA_URL])

    def test_percent_encoded_render_data(self):
        content = urllib.parse.quote(json.dumps(payload(), ensure_ascii=False))
        page = f'<script id="RENDER_DATA" type="application/json">{content}</script>'
        self.assertIsNotNone(downloader.video_from_payload(downloader.page_payloads(page)[0], VIDEO_ID))

    def test_next_data(self):
        page = '<script id="__NEXT_DATA__" type="application/json">' + json.dumps(payload()) + "</script>"
        self.assertIsNotNone(downloader.video_from_payload(downloader.page_payloads(page)[0], VIDEO_ID))

    def test_no_recommended_video_substitution(self):
        self.assertIsNone(downloader.video_from_payload(payload("7999999999999999999"), VIDEO_ID))

    def test_missing_video_or_malformed_script(self):
        self.assertEqual(downloader.page_payloads('<script id="RENDER_DATA">{oops</script>'), [])
        self.assertIsNone(downloader.video_from_payload({"aweme_id": VIDEO_ID, "images": ["photo"]}, VIDEO_ID))

    def test_camel_case_payload(self):
        video = downloader.video_from_payload({
            "awemeId": VIDEO_ID, "desc": "标题", "author": {"nickname": "作者"},
            "video": {"playAddr": {"urlList": [MEDIA_URL, MEDIA_URL]}, "duration": "bad"},
        }, VIDEO_ID)
        self.assertEqual(video.duration, 0)
        self.assertEqual(video.urls, [MEDIA_URL])

    @patch("douyin_downloader.fetch_page")
    def test_shortlink_resolution(self, fetch):
        fetch.return_value = (
            f"https://www.iesdouyin.com/share/video/{VIDEO_ID}/",
            "<script>window._ROUTER_DATA = " + json.dumps(payload()) + ";</script>",
        )
        video = downloader.resolve_video("https://v.douyin.com/ABC/", threading.Event())
        self.assertEqual(video.video_id, VIDEO_ID)

    @patch("douyin_downloader.resolve_with_ytdlp", return_value=None)
    @patch("douyin_downloader.fetch_page", return_value=(f"https://www.douyin.com/video/{VIDEO_ID}", "<html>请登录</html>"))
    def test_platform_restriction_error(self, fetch, fallback):
        with self.assertRaisesRegex(downloader.DownloadError, "不绕过"):
            downloader.resolve_video(f"https://www.douyin.com/video/{VIDEO_ID}", threading.Event())

    def test_actual_share_page_missing_video_details(self):
        page = '<script>window._ROUTER_DATA = ' + json.dumps({
            "loaderData": {"video_layout": None, "video_(id)/page": {
                "itemId": "7696128823116596465", "renderInSSR": 1, "serverToken": "", "abParams": {},
            }}, "errors": None,
        }) + ';</script>'
        with patch("douyin_downloader.fetch_page", return_value=(
            "https://www.iesdouyin.com/share/video/7696128823116596465/", page,
        )), patch("douyin_downloader.importlib.util.find_spec", return_value=None):
            with self.assertRaises(downloader.BrowserRequired) as raised:
                downloader.resolve_video("https://v.douyin.com/ft5-vBTEPWE/", threading.Event())
        self.assertEqual(raised.exception.video_id, "7696128823116596465")
        self.assertIn("未包含视频详情", str(raised.exception))
        self.assertIn("yt-dlp 未安装", str(raised.exception))
        self.assertIn("不代表作品已删除", str(raised.exception))

    def test_javascript_check_page_diagnosis(self):
        message = downloader.page_diagnostic('<script>window.byted_acrawler.sign("", __ac_signature)</script>')
        self.assertIn("JavaScript", message)

    @patch("douyin_downloader.fetch_page", return_value=(f"https://www.douyin.com/video/{VIDEO_ID}", "<html></html>"))
    @patch("douyin_downloader.resolve_with_ytdlp")
    def test_browser_fallback_is_integrated_into_resolve(self, fallback, fetch):
        expected = downloader.Video(VIDEO_ID, "动态加载视频", "作者", 54.45, [MEDIA_URL], {})
        self.browser.return_value = expected
        actual = downloader.resolve_video("https://v.douyin.com/ABC/", threading.Event())
        self.assertIs(actual, expected)
        self.browser.assert_called_once()
        fallback.assert_not_called()


class AutoBrowserTests(unittest.TestCase):
    @patch("douyin_downloader.shutil.which", return_value=None)
    def test_missing_node_diagnostic(self, which):
        diagnostics = []
        self.assertIsNone(downloader.resolve_with_browser(VIDEO_ID, threading.Event(), diagnostics))
        self.assertIn("Node.js", diagnostics[0])

    @patch("douyin_downloader.shutil.which", return_value="node")
    @patch("pathlib.Path.is_dir", return_value=False)
    def test_missing_browser_dependency(self, is_dir, which):
        diagnostics = []
        self.assertIsNone(downloader.resolve_with_browser(VIDEO_ID, threading.Event(), diagnostics))
        self.assertIn("npm install", diagnostics[0])

    @patch("douyin_downloader.subprocess.Popen")
    def test_cancel_before_browser_starts(self, process):
        cancel = threading.Event()
        cancel.set()
        with self.assertRaises(downloader.Cancelled):
            downloader.resolve_with_browser(VIDEO_ID, cancel, [])
        process.assert_not_called()

    @patch("douyin_downloader.shutil.which", return_value="node")
    @patch("pathlib.Path.is_dir", return_value=True)
    @patch("douyin_downloader.subprocess.Popen")
    def test_browser_subprocess_output(self, process, is_dir, which):
        def launch(*args, **kwargs):
            kwargs["stdout"].write(json.dumps({"video": {
                "kind": "douyin-browser-video-v1", "video_id": VIDEO_ID,
                "title": "动态视频", "duration": 54.45, "urls": [MEDIA_URL],
            }}).encode())
            process.return_value.poll.return_value = 0
            return process.return_value

        process.side_effect = launch
        result = downloader.resolve_with_browser(VIDEO_ID, threading.Event(), [])
        self.assertEqual(result.title, "动态视频")
        self.assertEqual(result.duration, 54.45)

    @patch("douyin_downloader.shutil.which", return_value="node")
    @patch("pathlib.Path.is_dir", return_value=True)
    @patch("douyin_downloader.subprocess.Popen")
    def test_browser_failure_preserves_reason(self, process, is_dir, which):
        def launch(*args, **kwargs):
            kwargs["stdout"].write(json.dumps({"error": "未找到浏览器引擎。"}).encode())
            process.return_value.poll.return_value = 1
            return process.return_value

        process.side_effect = launch
        diagnostics = []
        self.assertIsNone(downloader.resolve_with_browser(VIDEO_ID, threading.Event(), diagnostics))
        self.assertIn("未找到浏览器", diagnostics[0])

    @patch("douyin_downloader.open_url")
    def test_cancel_before_request(self, request):
        cancel = threading.Event()
        cancel.set()
        with self.assertRaises(downloader.Cancelled):
            downloader.fetch_page("https://v.douyin.com/ABC/", cancel)
        request.assert_not_called()


class DownloadTests(unittest.TestCase):
    def setUp(self):
        self.temporary = tempfile.TemporaryDirectory()
        self.addCleanup(self.temporary.cleanup)
        self.output = Path(self.temporary.name)
        self.video = downloader.Video(VIDEO_ID, "../测试:标题", "作者", 1, [MEDIA_URL], {})
        self.mp4 = b"\x00\x00\x00\x18ftypisom" + b"0" * 4096

    @patch("douyin_downloader.open_url")
    def test_download_success(self, request):
        request.return_value = Response(self.mp4, {"Content-Length": str(len(self.mp4))})
        reports = []
        result = downloader.download_video(self.video, self.output, "abc123", threading.Event(), lambda done, total: reports.append((done, total)))
        self.assertEqual(result.read_bytes(), self.mp4)
        self.assertEqual(result.parent, self.output)
        self.assertFalse(list(self.output.glob("*.part")))
        self.assertEqual(reports[-1], (len(self.mp4), len(self.mp4)))

    @patch("douyin_downloader.open_url")
    def test_unknown_length(self, request):
        request.return_value = Response(self.mp4)
        result = downloader.download_video(self.video, self.output, "abc", threading.Event(), lambda *args: None)
        self.assertEqual(result.stat().st_size, len(self.mp4))

    @patch("douyin_downloader.open_url")
    def test_html_is_not_saved_as_video(self, request):
        request.return_value = Response(b"<html>Login required</html>")
        with self.assertRaisesRegex(downloader.DownloadError, "MP4"):
            downloader.download_video(self.video, self.output, "abc", threading.Event(), lambda *args: None)
        self.assertEqual(list(self.output.iterdir()), [])

    @patch("douyin_downloader.open_url")
    def test_truncated_download_cleanup(self, request):
        request.return_value = Response(self.mp4, {"Content-Length": str(len(self.mp4) + 100)})
        with self.assertRaisesRegex(downloader.DownloadError, "不完整"):
            downloader.download_video(self.video, self.output, "abc", threading.Event(), lambda *args: None)
        self.assertEqual(list(self.output.iterdir()), [])

    @patch("douyin_downloader.open_url")
    def test_cancelled_download_cleanup(self, request):
        request.return_value = Response(self.mp4)
        cancel = threading.Event()
        with self.assertRaises(downloader.Cancelled):
            downloader.download_video(self.video, self.output, "abc", cancel, lambda *args: cancel.set())
        self.assertEqual(list(self.output.iterdir()), [])

    @patch("douyin_downloader.open_url")
    def test_fallback_url(self, request):
        request.side_effect = [downloader.DownloadError("地址过期"), Response(self.mp4)]
        self.video.urls.append(MEDIA_URL + "?second=1")
        result = downloader.download_video(self.video, self.output, "abc", threading.Event(), lambda *args: None)
        self.assertTrue(result.is_file())

    @patch("douyin_downloader.open_url")
    def test_oversized_download(self, request):
        request.return_value = Response(self.mp4, {"Content-Length": str(downloader.MAX_VIDEO_BYTES + 1)})
        with self.assertRaisesRegex(downloader.DownloadError, "2GB"):
            downloader.download_video(self.video, self.output, "abc", threading.Event(), lambda *args: None)
        self.assertEqual(list(self.output.iterdir()), [])

    def test_filename(self):
        for title in ("../../etc/file", "CON", "NUL", "标题" * 300, "😀" * 300, "", "bad\x00name", "file:foo?bar"):
            with self.subTest(title=title):
                name = downloader.safe_filename(title, VIDEO_ID, "abc")
                self.assertNotIn("/", name)
                self.assertNotIn("\\", name)
                self.assertNotIn(":", name)
                self.assertLess(len(name.encode("utf-8")), 255)
                self.assertTrue(name.endswith(".mp4"))


class BrowserImportTests(unittest.TestCase):
    def data(self, **overrides):
        value = {
            "kind": "douyin-browser-video-v1", "video_id": VIDEO_ID,
            "title": "浏览器中的标题", "author": "作者", "duration": 54.45,
            "urls": [MEDIA_URL + "?__vid=" + VIDEO_ID],
        }
        value.update(overrides)
        return json.dumps(value)

    def test_valid_import(self):
        video = downloader.video_from_browser_data(self.data(), VIDEO_ID)
        self.assertEqual(video.video_id, VIDEO_ID)
        self.assertEqual(video.duration, 54.45)
        self.assertEqual(video.headers, {})

    def test_invalid_import(self):
        for data in (
            "not json", "[]", self.data(kind="other"), self.data(video_id="7999999999999999999"),
            self.data(urls=["http://127.0.0.1/admin"]), self.data(urls=["file:///etc/passwd"]),
            self.data(urls=["https://evil.example/video.mp4"]), self.data(urls=[]),
            self.data(urls=[MEDIA_URL + "?__vid=7999999999999999999"]),
            self.data(duration=-1), self.data(duration=float("nan")), self.data(duration=True),
        ):
            with self.subTest(data=data[:100]), self.assertRaises(downloader.DownloadError):
                downloader.video_from_browser_data(data, VIDEO_ID)


if __name__ == "__main__":
    unittest.main()
