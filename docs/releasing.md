# 首次开源与发布检查单

## 第一次上传 GitHub 前

- [ ] 确认有权发布全部代码与图标；本次整理默认选择 MIT，若不同意应在公开前调整 LICENSE 和元数据。
- [ ] 不要直接把整个工作目录压缩上传。优先使用 `python tools/package.py` 的源码 ZIP，或初始化 Git 后严格检查待提交文件。
- [ ] `.android-signing/`、`*.jks`、密码、`.env`、本机 `settings.json`、下载视频、日志、SDK、依赖和 `dist/` 不得进入 Git。
- [ ] 运行 `python tools/check_release.py`；已有 Git 时另检查 `git status --short`、`git diff --cached` 和历史。自动检查不等于完整秘密扫描。
- [ ] 仓库名可选 `video-save`，简介说明仅支持抖音、Android 10+；不要使用“官方”“全平台”“保证无水印”等描述。
- [ ] 在 GitHub 开启 Private vulnerability reporting，按需启用 secret scanning / push protection；不要将工作流的 fork PR 改成可读取发布密钥的 `pull_request_target`。
- [ ] `README.md` 的本地构建输出不是可用的在线下载地址。仓库创建并发布 Release 后，手动添加真实 Releases 链接和脱敏截图。

本项目整理阶段不自动创建 Git 仓库、不提交、不推送、不创建线上 Release。

## 发布前自动验证

```powershell
npm ci --ignore-scripts
npm test
npm run check
./android/test.ps1
./android/build.ps1
python -m unittest discover -s tests -v
python tools/check_release.py
python tools/package.py
```

CI 仅做离线单元/结构检查与 Windows APK 构建，不连接真实抖音、不安装 APK 到设备。CI APK 使用临时签名供构建验证，**不是正式更新包**；正式发布应使用维护者私下保存的稳定密钥重新构建，并核验签名指纹。

## Android 真机回归

- [ ] 从上一正式版覆盖安装，目录授权、历史记录和文件保留。
- [ ] A、B 批量下载后再次添加 C；第二条失败后可开始新单条；退出重开后可下载。
- [ ] 排队、识别、下载三个阶段分别取消单条；其他任务继续。停止全部阻止下一条。
- [ ] 默认和自定义目录可写；撤销目录授权、删除/移动文件后打开与分享有明确提示。
- [ ] 历史封面、全部/失败筛选、删除记录、清空记录、重新下载均符合预期；不误删视频。
- [ ] 手机/平板竖屏、横屏、大字体、输入键盘与底部系统栏无遮挡。
- [ ] 关于页显示正确版本；检查更新可手动触发和关闭自动检查；发现新版后只经用户确认打开 GitHub。
- [ ] 验证提示不自动破解；不承诺平台没有提供的清晰度或无水印内容。

## 创建正式 Release

### 首发建议：本地正式签名 + 网页发布

Actions 当前使用一次性签名，不能把截图中的 `android-ci-test-apk-not-for-release` 直接作为长期正式更新包。本次首发已将版本名整理为 `1.0.0`，内部 versionCode 为 8，保留旧测试版同签名升级的能力。

1. 将本次本地改动提交、推送至 GitHub，等待对应提交的 Checks 通过。**先提交再创建标签**，否则标签可能指向旧代码。
2. 使用已有稳定密钥在本地构建。当前原始开发目录仍保存原密钥；新克隆目录不会自动获得它。可使用 `./android/build.ps1 -SigningDirectory '你的保密签名目录'`，不要将目录上传仓库。没有原密钥时不要误以为新生成的密钥可覆盖旧包。
3. 上传 APK 前完成设备回归与签名校验。首次发布说明模板在 [release-notes-v1.0.0.md](release-notes-v1.0.0.md)。
4. 在仓库首页点 **Releases → Draft a new release**；也可访问 `https://github.com/fireworkDks/video-save/releases/new`。
5. **Choose a tag** 填 `v1.0.0`，选择 **Create new tag on publish**；Target 选择包含本次修改的 `master`（或正确提交）。标题填 `视频留存 v1.0.0 · 首次开源发布`。
6. 将模板正文粘贴到发布说明，补充实际设备测试结果。拖入 `video-save-android-v1.0.0.apk`、`video-save-source-v1.0.0.zip` 和 `SHA256SUMS.txt`。不要上传签名目录、密码或整份工作目录。
7. 正式首发不勾选 **Set as a pre-release**。可先保存 Draft 检查附件，确认后点 **Publish release**。GitHub 自动生成的 Source code 是标签源码，不含 APK；APK 必须作为附件上传。

私有仓库的 Release 只对有访问权限的人可见。若准备公开，需要单独检查仓库内容后在 Settings 修改可见性；发布 Release 不会自动把私有仓库变公开。

### 后续自动 Release

现有 CI 是“自动测试/构建”，不自动创建 Release，也不持有正式密钥。若要云端自动生成可升级的正式包，需要另加受保护的发布工作流，通过 GitHub Secrets 保存密钥及密码，在可信标签触发时构建、核验版本/签名并上传 Release；普通 PR 不应获得这些秘密。本次未创建 Secrets、标签或线上 Release，也未将密钥传给 GitHub。

### 每次正式发布

1. 更新 Manifest versionCode（递增）和 versionName，同步 npm 元数据与 CHANGELOG。应用内版本自动读取安装包元数据。
2. 使用保密的稳定发布密钥构建，执行 apksigner verify，记录证书指纹与 SHA-256。
3. 将 APK、源码 ZIP、SHA-256 放到 GitHub Release 资产，而不是提交到源码目录。
4. 说明验证过的设备/系统、已知限制、升级方式与签名变化；没有验证的项目如实标注。
5. 公开前人工检查源码包内容、Release 描述和截图，确保无个人资料、Cookie、媒体签名或第三方视频样本。

### 让应用发现更新

从 1.0.3 开始，应用使用 [公开最新发布入口](https://github.com/fireworkDks/video-save/releases/latest) 检查正式版本，无需 GitHub API Token。发布比已安装版本更高的正式 Release 时，标签用 `v1.0.4` 或 `1.0.4`，附上同签名的 `video-save-android-v1.0.4.apk`，并确认它是最新正式发布。Draft、Pre-release、只有 Git 标签或 Actions 测试产物不会作为正式更新发给用户。若没有对应 APK，应用只引导打开发布页。
