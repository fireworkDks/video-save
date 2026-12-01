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
- [ ] 验证提示不自动破解；不承诺平台没有提供的清晰度或无水印内容。

## 创建正式 Release

1. 更新 Manifest versionCode（递增）和 versionName，同步 npm 元数据、展示文本与 CHANGELOG。
2. 使用保密的稳定发布密钥构建，执行 apksigner verify，记录证书指纹与 SHA-256。
3. 将 APK、源码 ZIP、SHA-256 放到 GitHub Release 资产，而不是提交到源码目录。
4. 说明验证过的设备/系统、已知限制、升级方式与签名变化；没有验证的项目如实标注。
5. 公开前人工检查源码包内容、Release 描述和截图，确保无个人资料、Cookie、媒体签名或第三方视频样本。
