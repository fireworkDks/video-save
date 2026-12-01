import http.client
import json
import tempfile
import threading
import time
import unittest
from pathlib import Path
from unittest.mock import patch

import server
from douyin_downloader import BrowserRequired, Cancelled, Video


VIDEO_ID = "7123456789012345678"


class ServerTests(unittest.TestCase):
    def setUp(self):
        self.temporary = tempfile.TemporaryDirectory()
        self.addCleanup(self.temporary.cleanup)
        self.settings_file = Path(self.temporary.name) / "settings.json"
        self.manager = server.JobManager(Path(self.temporary.name), self.settings_file)
        self.server = server.LocalServer(("127.0.0.1", 0), self.manager)
        self.port = self.server.server_address[1]
        self.thread = threading.Thread(target=self.server.serve_forever, daemon=True)
        self.thread.start()
        self.addCleanup(self.stop_server)

    def stop_server(self):
        self.server.shutdown()
        self.server.server_close()
        self.thread.join(timeout=3)

    def request(self, method, route, body=None, headers=None):
        connection = http.client.HTTPConnection("127.0.0.1", self.port, timeout=3)
        default_headers = {"Host": f"127.0.0.1:{self.port}"}
        if body is not None:
            body = json.dumps(body).encode()
            default_headers.update({"Content-Type": "application/json", "X-Local-Token": server.TOKEN})
        default_headers.update(headers or {})
        try:
            connection.request(method, route, body, default_headers)
            response = connection.getresponse()
            return response.status, dict(response.getheaders()), response.read()
        finally:
            connection.close()

    def wait_for(self, job_id, status):
        deadline = time.monotonic() + 3
        while time.monotonic() < deadline:
            job = self.manager.snapshot(job_id)
            if job["status"] == status:
                return job
            time.sleep(0.01)
        self.fail(f"任务未达到 {status}：{self.manager.snapshot(job_id)}")

    def test_home_and_assets(self):
        for route in ("/", "/app.js", "/style.css", "/browser-helper.js"):
            with self.subTest(route=route):
                status, headers, body = self.request("GET", route)
                self.assertEqual(status, 200)
                self.assertEqual(headers["X-Content-Type-Options"], "nosniff")
                self.assertEqual(headers["X-Frame-Options"], "DENY")
                self.assertIn("frame-ancestors 'none'", headers["Content-Security-Policy"])
                self.assertGreater(len(body), 100)
                if route == "/":
                    self.assertIn(server.TOKEN.encode(), body)
                    self.assertNotIn(b"__CSRF_TOKEN__", body)

    def test_dns_rebinding_host_block(self):
        status, _, _ = self.request("GET", "/api/status", headers={"Host": "evil.example"})
        self.assertEqual(status, 403)

    def test_post_requires_token(self):
        status, _, _ = self.request("POST", "/api/parse", {"text": "test"}, {"X-Local-Token": "wrong"})
        self.assertEqual(status, 403)

    def test_cross_origin_post_rejected(self):
        status, _, _ = self.request("POST", "/api/parse", {"text": "test"}, {"Origin": "https://evil.example"})
        self.assertEqual(status, 403)

    def test_bad_payloads(self):
        for body in (None, [], {"text": []}, {"text": ""}, {"text": "a" * 50001}):
            with self.subTest(body=str(body)[:60]):
                status, _, _ = self.request("POST", "/api/parse", body)
                self.assertIn(status, (400, 403))

    def test_unknown_route_and_traversal(self):
        for route in ("/missing", "/../server.py", "/files/../../server.py", "/files/unknown"):
            with self.subTest(route=route):
                status, _, _ = self.request("GET", route)
                self.assertEqual(status, 404)

    def test_full_mocked_workflow(self):
        video = Video(VIDEO_ID, "测试视频", "作者", 12, ["https://v.douyinvod.com/test"], {})

        def save_video(video, directory, suffix, cancel, progress):
            target = directory / "测试视频.mp4"
            target.write_bytes(b"mock video")
            progress(10, 10)
            return target

        with patch("server.resolve_video", return_value=video), patch("server.download_video", side_effect=save_video):
            status, _, body = self.request("POST", "/api/parse", {"text": "https://v.douyin.com/ABC/"})
            self.assertEqual(status, 200)
            job_id = json.loads(body)["job"]["id"]
            ready = self.wait_for(job_id, "ready")
            self.assertNotIn("urls", ready["video"])
            status, _, _ = self.request("POST", "/api/download", {"id": job_id})
            self.assertEqual(status, 200)
            done = self.wait_for(job_id, "done")
            status, headers, body = self.request("GET", done["file_url"])
            self.assertEqual(status, 200)
            self.assertEqual(body, b"mock video")
            self.assertIn("filename*=UTF-8", headers["Content-Disposition"])

    def test_single_task_and_cancel(self):
        entered = threading.Event()

        def resolve(text, cancel):
            entered.set()
            cancel.wait(timeout=3)
            raise Cancelled("已取消")

        with patch("server.resolve_video", side_effect=resolve):
            job = self.manager.start_parse("test")
            self.assertTrue(entered.wait(timeout=1))
            with self.assertRaisesRegex(server.DownloadError, "已有任务"):
                self.manager.start_parse("another")
            self.manager.cancel_job(job["id"])
            self.wait_for(job["id"], "cancelled")

    def test_status_and_no_download_before_parse(self):
        status, _, body = self.request("GET", "/api/status")
        self.assertEqual(status, 200)
        self.assertIsNone(json.loads(body)["job"])
        status, _, _ = self.request("POST", "/api/download", {"id": "unknown"})
        self.assertEqual(status, 400)

    def test_browser_assisted_import_workflow(self):
        with patch("server.resolve_video", side_effect=BrowserRequired(VIDEO_ID, ["页面缺少视频详情"])):
            job = self.manager.start_parse("test")
            failed = self.wait_for(job["id"], "error")
        self.assertEqual(failed["browser_url"], f"https://www.douyin.com/video/{VIDEO_ID}")
        data = json.dumps({
            "kind": "douyin-browser-video-v1", "video_id": VIDEO_ID,
            "title": "视频", "duration": 54.45, "urls": ["https://v.douyinvod.com/test"],
        })
        status, _, body = self.request("POST", "/api/browser-import", {"id": job["id"], "data": data})
        self.assertEqual(status, 200)
        self.assertEqual(json.loads(body)["job"]["status"], "ready")
        status, _, _ = self.request("POST", "/api/browser-import", {"id": job["id"], "data": data})
        self.assertEqual(status, 400)

    def test_browser_import_requires_token_and_correct_job(self):
        status, _, _ = self.request("POST", "/api/browser-import", {"id": "missing", "data": "{}"}, {"X-Local-Token": ""})
        self.assertEqual(status, 403)
        status, _, _ = self.request("POST", "/api/browser-import", {"id": "missing", "data": "{}"})
        self.assertEqual(status, 400)

    def test_set_output_directory_and_persist(self):
        directory = Path(self.temporary.name) / "自定义 下载" / "videos"
        status, _, body = self.request("POST", "/api/settings", {"output_dir": str(directory)})
        self.assertEqual(status, 200)
        self.assertEqual(json.loads(body)["output_dir"], str(directory.resolve()))
        self.assertTrue(directory.is_dir())
        self.assertEqual(self.manager.output_dir, directory.resolve())
        self.assertEqual(server.load_output_dir(self.settings_file), directory.resolve())
        status, _, body = self.request("GET", "/api/status")
        self.assertEqual(json.loads(body)["output_dir"], str(directory.resolve()))
        self.assertEqual(list(directory.iterdir()), [])

    def test_invalid_settings_preserve_previous_directory(self):
        original = self.manager.output_dir
        regular_file = original / "not-a-directory.txt"
        regular_file.write_text("keep", encoding="utf-8")
        for value in (None, [], 123, "", "   ", "relative/path", "a" * 4097, str(regular_file), str(original) + "\n"):
            with self.subTest(value=str(value)[:80]):
                status, _, body = self.request("POST", "/api/settings", {"output_dir": value})
                self.assertEqual(status, 400)
                self.assertIn("error", json.loads(body))
                self.assertEqual(self.manager.output_dir, original)
        self.assertFalse(self.settings_file.exists())
        self.assertEqual(regular_file.read_text(encoding="utf-8"), "keep")

    def test_settings_require_token_and_same_origin(self):
        for headers in ({"X-Local-Token": "wrong"}, {"Origin": "https://evil.example"}):
            status, _, _ = self.request("POST", "/api/settings", {"output_dir": str(self.manager.output_dir / "blocked")}, headers)
            self.assertEqual(status, 403)
        self.assertFalse((self.manager.output_dir / "blocked").exists())

    def test_busy_task_blocks_settings(self):
        job = server.Job("busy", status="downloading")
        self.manager.jobs[job.job_id] = job
        status, _, _ = self.request("POST", "/api/settings", {"output_dir": str(self.manager.output_dir / "blocked")})
        self.assertEqual(status, 400)
        self.assertFalse((self.manager.output_dir / "blocked").exists())

    def test_unwritable_directory_preserves_settings(self):
        original = self.manager.output_dir
        with patch("server.tempfile.TemporaryFile", side_effect=PermissionError("denied")):
            status, _, body = self.request("POST", "/api/settings", {"output_dir": str(original)})
        self.assertEqual(status, 400)
        self.assertIn("无法写入", json.loads(body)["error"])
        self.assertEqual(self.manager.output_dir, original)
        self.assertFalse(self.settings_file.exists())

    def test_config_save_failure_preserves_previous_setting(self):
        original = self.manager.output_dir
        server.persist_output_dir(self.settings_file, original)
        with patch("server.os.replace", side_effect=PermissionError("denied")):
            status, _, _ = self.request("POST", "/api/settings", {"output_dir": str(original / "next")})
        self.assertEqual(status, 400)
        self.assertEqual(self.manager.output_dir, original)
        self.assertEqual(server.load_output_dir(self.settings_file), original)
        self.assertEqual(list(original.glob(".settings-*.tmp")), [])

    def test_new_download_uses_selected_directory_and_old_file_stays(self):
        original = self.manager.output_dir
        old_file = original / "old.mp4"
        old_file.write_bytes(b"old video")
        previous = server.Job("previous", status="done", file=old_file, output_dir=original)
        self.manager.jobs[previous.job_id] = previous
        video = Video(VIDEO_ID, "新视频", "作者", 12, ["https://v.douyinvod.com/test"], {})
        job = server.Job("next", status="ready", video=video)
        self.manager.jobs[job.job_id] = job
        selected = original / "selected"
        self.manager.set_output_dir(str(selected))

        def save(video, directory, suffix, cancel, progress):
            target = directory / "new.mp4"
            target.write_bytes(b"new video")
            return target

        with patch("server.download_video", side_effect=save):
            self.manager.start_download(job.job_id)
            done = self.wait_for(job.job_id, "done")
        self.assertEqual(done["output_dir"], str(selected.resolve()))
        self.assertEqual(done["file_path"], str(selected.resolve() / "new.mp4"))
        self.assertEqual(old_file.read_bytes(), b"old video")
        self.assertEqual((selected / "new.mp4").read_bytes(), b"new video")
        status, _, body = self.request("GET", "/files/previous")
        self.assertEqual(status, 200)
        self.assertEqual(body, b"old video")

    def test_load_missing_and_malformed_settings(self):
        self.assertEqual(server.load_output_dir(self.settings_file), server.default_output_dir())
        for data in ("invalid json", "[]", "{}", '{"output_dir": 3}', '{"output_dir": "relative"}'):
            with self.subTest(data=data):
                self.settings_file.write_text(data, encoding="utf-8")
                with self.assertRaises(server.DownloadError):
                    server.load_output_dir(self.settings_file)


if __name__ == "__main__":
    unittest.main()
