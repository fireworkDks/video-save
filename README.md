# 视频留存 · Video Save

轻量的抖音公开视频本地保存工具。以 **Android 原生应用**为主，同时保留 Windows / Termux 本地网页版本。不使用第三方解析服务器，不提供账号采集或权限绕过。

> 独立社区项目，与抖音及相关平台无隶属或官方授权关系。仅保存你有权下载的内容；软件许可证不代表获得视频的转载授权。

## 功能

- 识别整段分享文字、抖音短链接和作品完整链接。
- Android 每批最多 20 条，顺序下载、去重、单条取消、停止全部及重试。
- 系统下载目录或自定义文件夹，记住授权；打开/分享前检查文件是否可读。
- 本地封面、任务状态、实际分辨率与下载历史；保留最近 500 条历史记录。
- 优先选择官方页面已提供的较高画质播放源，不二次压缩；**不保证所有作品高清或无水印**，不消除作者画面水印。

## Android 界面预览

点击任意截图查看原图。

| 首页 | 下载面板 |
| :---: | :---: |
| <a href="docs/screenshots/android-home.jpg"><img src="docs/screenshots/android-home.jpg" alt="视频留存首页：粘贴链接、保存设置、最近视频和下载记录" width="280"></a> | <a href="docs/screenshots/android-download.jpg"><img src="docs/screenshots/android-download.jpg" alt="下载面板：粘贴分享文字或多个链接，预览保存位置" width="280"></a> |
| **保存与设置** | **下载任务与历史** |
| <a href="docs/screenshots/android-settings.jpg"><img src="docs/screenshots/android-settings.jpg" alt="保存与设置：自定义保存文件夹、重置播放会话和关于与更新" width="280"></a> | <a href="docs/screenshots/android-history.jpg"><img src="docs/screenshots/android-history.jpg" alt="下载任务与历史：筛选和搜索记录，查看本地视频封面" width="280"></a> |

## 选择版本

| 版本 | 环境 | 使用方式 |
| --- | --- | --- |
| Android 原生 APK（推荐） | Android 10+，较新的系统 WebView | 安装 APK，不依赖电脑、Termux 或 Python |
| 本地网页 | Python 3.9+、Node.js 20+、Edge/Chrome/Chromium | 启动本机服务，浏览器处理单条链接 |
| iOS | 暂不支持 | 没有 iOS 安装包 |

当前版本：**1.0.3**，首个公开版本为 1.0.0，见 [更新记录](CHANGELOG.md)。Android 应用可在「保存设置 → 关于与更新」检查 [GitHub 正式发布](https://github.com/fireworkDks/video-save/releases)。源码仓库不包含 APK、SDK、下载视频或签名密钥。

下载安装包请查看 [GitHub Releases](https://github.com/fireworkDks/video-save/releases)；若尚未发布、或仓库仍为私有，下载页可能没有可访问的安装包。首次发布方法见 [Release 指南](docs/releasing.md)，不要将 Actions 的临时签名测试包当作正式更新包。

### Android 使用

1. 安装可信来源的 APK，点击“粘贴链接，开始下载”。
2. 粘贴一个或多个分享链接，确认数量后开始；下载时保持应用在前台，不要锁屏。
3. 默认保存在 `下载 / DouyinDownloads`；“保存设置”可授权专用子文件夹。
4. “下载任务”查看历史，点击卡片打开、分享、重新下载或移除记录。

同一签名可覆盖升级；不同人自行构建的签名通常不同，不能直接覆盖维护者版本。完整说明见 [Android 使用与版本说明](android/README.md)。

### Windows 本地网页

从项目根目录执行：

```powershell
npm ci --ignore-scripts
python server.py
```

浏览器访问 `http://127.0.0.1:18765`，默认输出到 `downloads/`。服务仅监听本机，不应暴露到公网。依赖不会自动安装浏览器；可用 `DOUYIN_BROWSER_PATH` 指定已安装的浏览器。更多配置和 Termux 安装见 [网页指南](docs/web-guide.md)。

## 开发与构建

### Android（Windows）

需要 **JDK 17+、Android SDK Platform 35、Build Tools 35.0.0 和 PowerShell**。通过 Android Studio SDK Manager 或官方命令行工具安装 SDK，按其条款接受许可；不需要 Gradle。

```powershell
$env:JAVA_HOME = 'C:\path\to\jdk-17'
$env:ANDROID_SDK_ROOT = 'C:\path\to\Android\Sdk'
./android/test.ps1
./android/build.ps1
```

输出 `dist/video-save-android.apk`。首次构建在 `.android-signing/` 创建个人本地签名；**不要上传或分享该目录，务必私下备份**。脚本也支持显式工具链参数，见 [开发说明](docs/development.md)。本项目目前仅提供 Windows 原生构建脚本，不宣称支持其他系统的 APK 构建。

### 自动检查

```powershell
python -m unittest discover -s tests -v
npm ci --ignore-scripts
npm test
npm run check
./android/test.ps1
```

需要浏览器的受控页面测试为 `npm run test:browser`；真实联网测试 `npm run test:live` **不会在 CI 自动执行**。自动测试不代表平台访问或 Android 真机回归通过。Android 设备上的实际功能已有用户反馈，但维护者仍需按 [发布检查单](docs/releasing.md) 验证每个版本。

## 项目结构

```text
android/              原生 Java 应用、资源、构建及状态单元测试
web/                  本地网页界面和浏览器辅助脚本
douyin_downloader.py   Python 解析与文件下载
server.py             本机 HTTP 服务与任务管理
tools/                浏览器适配、发布前检查、源码打包
tests/                Python 与 JavaScript 回归
docs/                 开发、网页使用和发布指南
.github/              CI、Issue 与 Pull Request 模板
```

## 限制与安全

- 仅支持抖音有限、用户主动提供的公开视频链接；不支持其他平台、直播、图文、账号主页采集。
- 不绕过登录、验证码、私密或付费权限。平台变动、风控和网络环境可能导致公开作品也无法解析。
- Android 没有后台下载服务；进程被清理、强制退出可能中断任务。单文件上限 2GB。
- Android 网页会话可能保留 Cookie；历史与目录授权只存本机，可在设置中重置网页会话。
- 分享故障信息前移除 Cookie、签名媒体 URL、个人路径和账号信息；不要上传他人的视频作为测试材料。

## 贡献与许可

欢迎通过 Issue 反馈和 Pull Request 改进，请先阅读 [贡献指南](CONTRIBUTING.md)。安全问题见 [安全说明](SECURITY.md)，首次公开仓库前按 [发布检查单](docs/releasing.md) 清查文件。

本项目采用 [MIT License](LICENSE)。第三方组件与商标说明见 [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)。
