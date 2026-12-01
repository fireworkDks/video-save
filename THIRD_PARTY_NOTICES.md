# 第三方组件与商标

本项目自己的代码采用 [MIT](LICENSE) 许可证。第三方组件继续遵守其原许可证，项目许可证不替代第三方许可证。

| 组件 | 用途 | 许可 / 来源 |
| --- | --- | --- |
| playwright-core | 本地网页版本的浏览器自动化；开发中的浏览器回归 | Apache-2.0，https://github.com/microsoft/playwright |
| yt-dlp（可选） | 本地网页版本的备用解析器 | Unlicense；打包发行版可能有其他组件许可，见 https://github.com/yt-dlp/yt-dlp#license |
| Android SDK / Build Tools | 本地编译与签名，不随源码包分发 | Google Android SDK 条款，https://developer.android.com/studio/terms |
| Android System WebView | Android 系统提供的网页组件 | 随设备提供，不由本项目重新分发 |
| Edge / Chrome / Chromium | 用户自行安装的本地浏览器，不随源码分发 | 各浏览器自身许可与条款 |

Android 应用不打包 Playwright、yt-dlp、浏览器或第三方运行时库。源码包不包含 Android SDK、JDK 或 npm 依赖目录。若自行制作包含第三方二进制的发行包，需要重新检查相应的许可与通知义务。

“抖音”、Douyin、Android、Chrome 等商标归其各自权利人所有。本项目是独立社区工具，与相关平台无隶属、合作或官方授权关系。示例中的公开作品编号仅用于测试，不构成对视频内容的授权。MIT 许可证只覆盖软件，不授予视频、音频、作者标识或平台内容的使用权。
