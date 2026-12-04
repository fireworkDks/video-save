# 开发说明

## 工具链

| 部分 | 必需工具 |
| --- | --- |
| Python 本地服务 / 单元测试 | Python 3.9+，标准库即可；建议新贡献者用 Python 3.12 |
| JavaScript 测试 / 浏览器适配 | Node.js 20+，`npm ci --ignore-scripts` |
| Java 状态单元测试 | Windows PowerShell，JDK 17+ |
| Android APK | JDK 17+，Android Platform 35，Build Tools 35.0.0，Windows PowerShell |
| 可选端到端 | 已安装的 Edge/Chrome/Chromium；Android 真机另行验证 |

Python 核心不需要 pip 包。`requirements-optional.txt` 中的 yt-dlp 只供网页备用解析使用，版本兼容以第三方自身声明为准，不影响原生 APK 构建。

## Android 构建

使用 Android Studio 的 SDK Manager，或官方 `sdkmanager` 安装：

```text
sdkmanager "platforms;android-35" "build-tools;35.0.0"
```

安装过程需要接受 Android SDK 许可。项目不下载/分发 SDK，不会自动接受许可。

```powershell
$env:JAVA_HOME = 'C:\path\to\jdk-17'
$env:ANDROID_SDK_ROOT = 'C:\path\to\Android\Sdk'
./android/test.ps1
./android/build.ps1
```

JDK 查找顺序：`-JavaHome`、`JAVA_HOME`、PATH 上的 `javac.exe`。检测到旧 JDK 会报错，不会静默使用不兼容版本。

SDK 查找顺序：显式参数、`ANDROID_SDK_ROOT`、`ANDROID_HOME`，最后兼容原本的项目内 `.android-build` 布局。自定义路径：

```powershell
./android/build.ps1 -JavaHome 'C:\path\to\jdk-17' `
  -SdkTools 'C:\path\to\sdk\build-tools\35.0.0' `
  -AndroidJar 'C:\path\to\sdk\platforms\android-35\android.jar'
```

`-SigningDirectory` 可指定已有签名目录，内含 `release.jks`（别名 `video-save`）和 `password.txt`。不指定时使用 `.android-signing/`，首次生成个人密钥。已有密钥但密码文件丢失时失败，不覆盖密钥。CI 使用临时目录中的一次性签名，不能覆盖正式发行版，也不会上传密钥。

版本来源为 `android/AndroidManifest.xml`；发布时同步 `package.json`、`package-lock.json` 和文档。Android 展示和更新检查直接读取系统安装包版本。`python tools/check_release.py` 检查主要版本元数据。

## 测试层次

CI 中 Python 3.9/3.12 使用固定的 `ubuntu-22.04` 镜像，避免 `ubuntu-latest` 升级到不提供 Python 3.9 的系统。一组矩阵失败时不自动取消另一组。Action 的运行时弃用警告与作业失败原因需分开判断；Android 失败应查看其具体红色步骤日志。

Android CI 使用 GitHub Windows 托管构建机预装的 SDK，不再运行第三方 `setup-android` 的下载与许可证初始化流程。工作流统一 `ANDROID_HOME` 和 `ANDROID_SDK_ROOT`，已有 Platform 35 / Build Tools 35.0.0 时直接构建；缺失时调用预装的 sdkmanager，检查退出码并核验所需文件。不会自动接受新的许可；如果构建机缺少所需许可，安装失败并保留日志。本地测试无法代替 GitHub 托管构建机的实际运行验证。

源码白名单 `source_files(root)` 返回规范化绝对路径。调用方计算相对路径时也须先对根目录执行 `resolve()`；Windows runner 的临时目录可能以 `RUNNER~1` 短路径呈现，不能直接与规范化后的长路径做字面相对路径比较。相关回归保留敏感文件排除断言，不通过跳过安全测试规避错误。

```powershell
python -m unittest discover -s tests -v
npm test
npm run check
./android/test.ps1
```

- Python：模拟解析/媒体响应、本机 API、文件写入和仓库规范检查。
- JavaScript：直接执行实际打包的 `android/res/raw/player.js`，验证编号绑定、URL 限制及清晰度排序。
- Java：解析生命周期、下载取消、批次和历史模型、Unicode 文件名，以及更新版本比较、请求节流与发布链接校验，不依赖 Android 运行时。
- 构建后 Python 测试另外验证 APK 结构和实际打包脚本一致性。
- `npm run test:browser`：受控页面的桌面浏览器回归，先安装本机浏览器；不是 Android UI 测试。
- `npm run test:live`：会连接平台和下载部分真实媒体，仅手动执行，不在 CI 中运行。只使用有权下载的公开视频；失败可能来自平台限制，不要添加绕过策略。

## 打包与发布检查

```powershell
python tools/check_release.py
python tools/package.py
```

生成源码 ZIP 时采用明确的源码范围并排除密钥、个人配置和产物。这个 ZIP 可上传 GitHub 初始化源码，但不会包含 `.git` 历史；已有 Git 仓库仍需检查索引和提交历史。正式 APK 与源码分开发布，流程见 [发布检查单](releasing.md)。
