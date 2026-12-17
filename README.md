<p align="center">
  <img src="docs/screens/orb.svg" alt="" width="78" height="78">
</p>
<h1 align="center">Universal Agent</h1>
<p align="center"><strong>你的生活百晓生。一个聊天框，连接手机里的应用、文件和你选的模型。</strong></p>
<p align="center">
  <a href="https://github.com/wugu380-ctrl/UniversalAgent/releases/download/v0.2.5-preview/UniversalAgent-0.2.5-preview.apk"><strong>下载 Android APK</strong></a> ·
  <a href="https://github.com/wugu380-ctrl/UniversalAgent/releases/tag/v0.2.5-preview">0.2.5 预览版</a> ·
  <a href="docs/guide.md">使用指南</a> ·
  <a href="#english">English</a> ·
  <a href="#build">Build</a>
</p>

朋友发来一句「周六下午两点半，故宫午门见」。把消息分享到 Universal Agent，选好支持工具调用的模型，告诉它「帮我查地图、准备日程，再拟一条回复」。你可以逐张修改卡片，再决定用哪个应用打开、保存或发送。

## 一条邀约，三件事

https://github.com/user-attachments/assets/4d4cc8c5-af28-4534-a0d6-e06214f8f90b

[下载 24 秒竖屏演示（MP4，9.5 MB）](https://github.com/wugu380-ctrl/UniversalAgent/raw/refs/heads/main/docs/UniversalAgent-Demo.mp4) · [查看操作步骤](docs/guide.md)

动画用虚构邀约和本地模拟回复演示地图查找、日程草稿和回复草稿。最后一步由你核对并决定是否发送。

<details>
<summary>查看模拟器里的三张卡片</summary>

<p align="center">
  <img src="docs/screens/outing.png" alt="模拟邀约生成了故宫午门地图查找、周六看展日历草稿和分享给朋友的回复草稿" width="780"><br>
  <sub>0.2.2 模拟器演示，使用虚构邀约和本地模拟回复。图中三张卡片都等待用户确认。</sub>
</p>

</details>

## 不填密钥，先试一分钟

安装 [APK](https://github.com/wugu380-ctrl/UniversalAgent/releases/tag/v0.2.5-preview) 后就能试。打开一个空白对话，单独发送下面任意一条文字。无需注册、root 或无障碍权限。

| 输入 | 可以看到什么 |
| --- | --- |
| `打开日常工具` 或 `/daily` | 本机能用的时钟、地图、日历等入口 |
| `倒计时 3 分 20 秒` | 核对 `00:03:20`，点取消保留原草稿。交给时钟后可能立即计时 |
| `打开应用列表` 或 `/apps` | 按名字、包名或支持的操作查找可用应用 |
| `打开蓝牙设置` | 确认后进入系统页面，蓝牙开关由你操作 |

本地匹配适用于独立纯文字。带有附件、分享资料或来自旧对话的编辑请求会走模型流程。只想在本机操作，可以直接进入「设置 → 应用连接」。

<details>
<summary>查看 0.2.5 日常工具界面</summary>

![模拟器显示设置闹钟、启动倒计时、地图查找与新建日程等入口](docs/screens/daily.png)

可见项目取决于设备和已安装应用。支持打开某个页面，只说明系统接受了跳转请求。请到目标应用核实结果。

</details>

## 接上自己的模型

点「添加模型」，选择平台或自定义接口，核对地址和计费方式后再填密钥。界面按模型配置显示可用入口。项目提供 **13 个品牌、31 个接入模板**，支持 Chat Completions、Responses 和 Messages。模板数量只反映客户端适配范围，套餐、地区和模型权限请向服务商确认。

- **读资料，写文件**　把讲义分享进草稿，要求模型提炼要点。开启工具后，可生成 Markdown、文本和 CSV 文件。点开文件卡片就能检查内容。
- **按需听写**　在「设置 → 语音识别」开启内置中英离线听写。也可选择云端识别服务。语音对话另需聊天模型，识别和聊天可能分别计费。
- **记住个人偏好**　按模型配置手动保存偏好，默认关闭。启用后，每条消息会附上该配置的全部偏好。
- **逐步确认设备操作**　可选的无障碍服务能读取结构化控件。每轮限一个应用，先预览要分享的控件，再分别确认点击、填写或滚动。请避开包含隐私的页面。

API 配置和手动记忆用 Android Keystore 加密。聊天、草稿与附件保存在应用私有空间，没有额外的数据库加密。发送前请核对服务商、近期对话、分享内容和附件。详情见[数据与权限](docs/privacy.md)。

[模型接入表](docs/provider-audit-0.2.1.md) · [语音适配记录](docs/speech-plans-0.2.4.md) · [应用连接与路线图](docs/life-terminal.md) · [代码结构](docs/architecture.md)

## English

Universal Agent is a personal assistant for Android phones and tablets. Try `/daily` or `/apps` in a blank conversation with no attachments. These commands run locally, without an account, root or Accessibility. The UI is primarily in Chinese.

Bring your own AI provider for chat and file tasks. Share an invitation and ask a tool-capable model to draft a map search, a calendar event and a reply. Review each card before handing it to another app. The first screenshot shows a simulated conversation. Check the destination app to confirm what actually happened.

The [preview APK](https://github.com/wugu380-ctrl/UniversalAgent/releases/tag/v0.2.5-preview) includes offline Chinese and English dictation. Cloud speech and chat may be billed separately. Model requests can include recent messages, attachments, enabled memories and approved screen content. [Read about privacy](docs/privacy.md#english) before testing.

## Build

Android 8.0+ · Kotlin · Jetpack Compose · JDK 17 · SDK 35 · Build Tools 34.0.0 · Gradle Wrapper 8.9

```sh
git clone https://github.com/wugu380-ctrl/UniversalAgent.git
cd UniversalAgent
./gradlew :app:testDebugUnitTest :app:lintDebug :app:assemblePreview
```

Windows PowerShell 用 `.\gradlew.bat` 代替 `./gradlew`。通过 `ANDROID_HOME` 或 `local.properties` 指定 Android SDK。预览包生成在 `app/build/outputs/apk/preview/app-preview.apk`。

The first build downloads a [pinned speech archive](https://github.com/wugu380-ctrl/UniversalAgent/releases/download/v0.2.5-preview/UniversalAgent-0.2.5-speech.zip) (~90 MiB) from this release. Gradle checks the ZIP and each binary with SHA-256. If the download is unavailable, place the same ZIP in the repository root and rerun the build. [Build details, tests and third-party notices](docs/build.md)

预览包使用本机 Android 调试证书签名，已关闭调试。自行构建的签名通常不同，无法直接覆盖下载版，卸载会清除本机记录。

## 一起试试

最想知道的是，同一句「倒计时 3 分 20 秒」，不同手机会给出怎样的预览。欢迎[反馈设备或模型兼容性](https://github.com/wugu380-ctrl/UniversalAgent/issues/new/choose)，也欢迎告诉我们你最想用一句话完成的事。请隐去账号、密钥、个人通知和真实对话。

如果这个方向对你有用，欢迎点一颗 **Star**。源码已公开，项目自身暂未指定开源许可证。[第三方组件](docs/build.md#third-party-notices)和[品牌图标](docs/brands.md)保留各自的许可与声明。
