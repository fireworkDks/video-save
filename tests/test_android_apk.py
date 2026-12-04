import unittest
import xml.etree.ElementTree as ElementTree
from pathlib import Path
from zipfile import ZipFile


ROOT = Path(__file__).resolve().parent.parent
ANDROID = "{http://schemas.android.com/apk/res/android}"


class AndroidPackageTests(unittest.TestCase):
    def test_native_manifest_permissions_and_share(self):
        root = ElementTree.parse(ROOT / "android" / "AndroidManifest.xml").getroot()
        permissions = [item.get(ANDROID + "name") for item in root.findall("uses-permission")]
        self.assertEqual(permissions, ["android.permission.INTERNET"])
        self.assertEqual(root.find("uses-sdk").get(ANDROID + "minSdkVersion"), "29")
        application = root.find("application")
        self.assertEqual(application.get(ANDROID + "usesCleartextTraffic"), "false")
        self.assertEqual(application.get(ANDROID + "allowBackup"), "false")
        actions = [item.get(ANDROID + "name") for item in application.findall("activity/intent-filter/action")]
        self.assertIn("android.intent.action.SEND", actions)
        self.assertIn("android.intent.action.MAIN", actions)

    def test_webview_security_settings(self):
        source = (ROOT / "android" / "src" / "com" / "local" / "douyindownloader" / "MainActivity.java").read_text(encoding="utf-8")
        self.assertNotIn("addJavascriptInterface", source)
        self.assertIn("web.setAllowFileAccess(false)", source)
        self.assertIn("web.setAllowContentAccess(false)", source)
        self.assertIn("sslHandler.cancel()", source)
        self.assertIn("MIXED_CONTENT_NEVER_ALLOW", source)
        self.assertNotIn("127.0.0.1", source)
        self.assertNotIn("7696128823116596465", source)

    def test_repeated_parse_lifecycle_guards(self):
        source = (ROOT / "android" / "src" / "com" / "local" / "douyindownloader" / "MainActivity.java").read_text(encoding="utf-8")
        self.assertIn("createBrowser(task)", source)
        self.assertIn("destroyBrowser();", source)
        self.assertIn("browser.loadUrl(link)", source)
        self.assertNotIn("resolveShortLink", source)
        self.assertIn("parseSession.bind(task, resolved)", source)
        self.assertIn("!parseSession.isActive(task)", source)
        self.assertIn("handler.postDelayed(() -> failParse(task", source)
        self.assertIn("parse(item.link)", source)
        self.assertIn("parseSession.finish(task, expectedId)", source)
        self.assertIn("queue.downloading(expectedId, title)", source)
        self.assertIn("onNewIntent(Intent intent)", source)
        self.assertNotIn("browserExpanded", source)
        self.assertIn("transferSession.owns(task)", source)
        self.assertIn("transferSession.isCancelled(task)", source)
        self.assertIn("getResources().openRawResource(R.raw.player)", source)

    def test_batch_queue_and_ui_integration(self):
        source = (ROOT / "android" / "src" / "com" / "local" / "douyindownloader" / "MainActivity.java").read_text(encoding="utf-8")
        for expected in ("showDownloadPanel()", "startBatch()", "nextQueued()", "retryBatch()", "persistQueue()", "restoreQueue()", "queueGeneration", 'finishQueued("done"', 'finishQueued("error"', 'finishQueued("cancelled"', "ShareLinks.extract", "queue.stop()"):
            self.assertIn(expected, source)
        self.assertIn('"下载面板"', source)
        self.assertIn('"保存设置"', source.replace("⚙\\n", ""))
        self.assertIn("private void showTasks()", source)
        self.assertIn("tasksDialog = new AlertDialog.Builder", source)
        self.assertIn("cancelItem(item)", source)
        self.assertIn("queue.cancelWaiting(item)", source)

    def test_ui_theme_and_interaction_structure(self):
        source = (ROOT / "android/src/com/local/douyindownloader/MainActivity.java").read_text(encoding="utf-8")
        root = ElementTree.parse(ROOT / "android/AndroidManifest.xml").getroot()
        self.assertEqual(root.find("application").get(ANDROID + "theme"), "@style/AppTheme")
        style = ElementTree.parse(ROOT / "android/res/values/styles.xml").getroot().find("style")
        self.assertEqual(style.get("name"), "AppTheme")
        for icon in ("ic_folder", "ic_play", "ic_tasks", "ic_download"):
            vector = ElementTree.parse(ROOT / f"android/res/drawable/{icon}.xml").getroot()
            self.assertEqual(vector.tag, "vector")
            self.assertIn(f"R.drawable.{icon}", source)
        for expected in ("updateInputPreview()", "linkPreview.setText(hint)", "getConfiguration().screenWidthDp < 600", "dp(720)", "showSettings()", "styleSheet(tasksDialog, true)", "onConfigurationChanged", "inputFolder.setText", "queue.hasFailures()"):
            self.assertIn(expected, source)
        self.assertNotIn("settingsPanel.setVisibility", source)
        self.assertIn("SOFT_INPUT_STATE_ALWAYS_HIDDEN", source)

    def test_history_and_file_access_guards(self):
        source = (ROOT / "android/src/com/local/douyindownloader/MainActivity.java").read_text(encoding="utf-8")
        for expected in ("showItemActions(item)", "openSavedFile(savedUri", "openFileDescriptor(uri, \"r\")", "java.io.FileNotFoundException", "catch (SecurityException", "Intent.ACTION_SEND", "ClipData.newRawUri", "history.archive(queue.items())", "restoreHistory()", "persistHistory()", "getScaledFrameAtTime", "METADATA_KEY_VIDEO_WIDTH", "TaskFilter.FAILED", "loadVisibleThumbnails"):
            self.assertIn(expected, source)
        self.assertIn("找不到原视频文件", source)
        self.assertIn("文件访问权限已失效", source)

    def test_download_filename_uses_unicode_safe_builder(self):
        source = (ROOT / "android/src/com/local/douyindownloader/MainActivity.java").read_text(encoding="utf-8")
        self.assertIn('FileNames.video(selected.getString("title"), selected.getString("video_id"), System.currentTimeMillis())', source)
        self.assertNotIn("title.substring(0, 35)", source)

    def test_update_checks_do_not_add_install_permissions(self):
        source = (ROOT / "android/src/com/local/douyindownloader/MainActivity.java").read_text(encoding="utf-8")
        root = ElementTree.parse(ROOT / "android/AndroidManifest.xml").getroot()
        self.assertNotIn("android.permission.REQUEST_INSTALL_PACKAGES", [item.get(ANDROID + "name") for item in root.findall("uses-permission")])
        for expected in ("checkForUpdates(false)", "checkForUpdates(true)", "ReleaseUpdates.check(appVersion)", "openProjectLink(release.apk)"):
            self.assertIn(expected, source)

    def test_palette_contrast_and_icon_resources(self):
        colors = {color.get("name"): color.text for color in ElementTree.parse(ROOT / "android/res/values/colors.xml").getroot()}

        def luminance(value):
            channels = [int(value[index:index + 2], 16) / 255 for index in (1, 3, 5)]
            linear = [channel / 12.92 if channel <= 0.04045 else ((channel + 0.055) / 1.055) ** 2.4 for channel in channels]
            return sum(channel * weight for channel, weight in zip(linear, (0.2126, 0.7152, 0.0722)))

        for foreground, background in (("brand_teal", "surface_teal"), ("soft_blue", "surface_blue"), ("soft_amber", "surface_amber"), ("soft_plum", "surface_plum")):
            contrast = (luminance(colors[background]) + 0.05) / (luminance(colors[foreground]) + 0.05)
            self.assertGreaterEqual(contrast, 4.5, foreground)
        source = (ROOT / "android/src/com/local/douyindownloader/MainActivity.java").read_text(encoding="utf-8")
        for icon in ("ic_link", "ic_share", "ic_refresh", "ic_delete", "ic_browser"):
            vector = ElementTree.parse(ROOT / f"android/res/drawable/{icon}.xml").getroot()
            self.assertEqual(vector.tag, "vector")
            self.assertIn(f"R.drawable.{icon}", source)
            for shape in vector:
                for value in shape.attrib.values():
                    if value.startswith("@color/"):
                        self.assertIn(value.removeprefix("@color/"), colors)
        for name, value in colors.items():
            if name.startswith("surface_"):
                continue
            self.assertIn("0xff" + value[1:].lower(), source)

    @unittest.skipUnless((ROOT / "dist" / "video-save-android.apk").exists(), "Build APK first")
    def test_apk_contents(self):
        with ZipFile(ROOT / "dist" / "video-save-android.apk") as archive:
            self.assertIsNone(archive.testzip())
            names = archive.namelist()
            self.assertIn("AndroidManifest.xml", names)
            self.assertIn("classes.dex", names)
            self.assertIn("resources.arsc", names)
            self.assertIn("res/raw/player.js", names)
            self.assertEqual(archive.read("res/raw/player.js"), (ROOT / "android/res/raw/player.js").read_bytes())
            self.assertTrue(archive.read("classes.dex").startswith(b"dex\n"))
            self.assertFalse(any(name.endswith((".jks", ".py", ".pem")) for name in names))
            self.assertFalse(any("password" in name.lower() for name in names))


if __name__ == "__main__":
    unittest.main()
