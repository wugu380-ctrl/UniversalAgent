# 数据、权限和确认

| 使用场景 | 数据去向 | 由你决定的步骤 |
| --- | --- | --- |
| `/apps`、`/daily` 等独立指令 | 用系统公开入口在本机筛选，应用目录不发给聊天模型 | 核对应用、内容和操作，时钟可能在确认后直接开始计时 |
| 导入系统分享 | 先在本机预览。加入草稿后，发送时会把选定的材料交给模型 | 仅需交接文件时，从「应用连接」选应用和文件，接收方可保留副本 |
| 连接模型 | 在线拉取列表会向所选地址发送凭据。测试连接可能计费 | 先核对域名、模板和套餐。部分按量模板在粘贴完整密钥后会自动请求列表 |
| 对话与文件 | 消息、近期上下文、选中附件、工具结果及启用的偏好可能进入模型请求 | 编辑和重新生成可能重发原附件。关闭或删除本地记录无法撤回已发请求 |
| 听写与对话 | 录音在本地识别，或交给你选择的语音服务。语音对话会自动把转写文字发给聊天模型 | 麦克风用于语音输入。只想核对文字时使用听写，选本机离线可避免上传音频 |
| 可选设备操作 | 打开所选应用时可回传应用名和启动状态。读取控件需要额外的系统无障碍授权 | 按轮选择一个应用，审核控件文字后再分享。动作逐次确认，可停止，已执行动作不会自动撤回 |

本地指令匹配失败的普通消息可能进入模型对话。**只需本机操作时，直接进「设置 → 应用连接」。** 不要在账号、支付、聊天隐私或验证码页面测试屏幕操作，控件过滤可能有遗漏。关闭应用里的设备操作后，可到系统设置撤销无障碍授权。

应用请求联网、录音和设置闹钟权限，不申请 root。短信和邮件只准备正文，拨号只打开拨号盘。系统选择器交接单个文件时授予临时读取权限。「复制并打开」会替换剪贴板，系统可能同步剪贴板。

API 配置和手动记忆分别由 Android Keystore 管理的密钥加密。聊天、草稿、附件保存在应用私有空间，没有额外的数据库加密。备份已禁用。另存和分享出的副本需在目标应用中处理。

## English

The app requests Internet, microphone and alarm permissions. It can discover compatible apps through Android intents. Local commands use the on-device catalog. A message that does not match a local command can reach your chosen chat service. Use the app chooser directly for strictly local actions.

Confirm the endpoint before entering a key. Some providers fetch a model list when you paste a key. Cloud calls may incur charges. Sent messages can include recent context, attachments, shared content, enabled preferences and tool results. Voice chat sends transcripts automatically, including when transcription runs locally. Cloud transcription also sends the audio to the selected speech provider.

Accessibility is optional. App names and launch results may return to the model. Reading controls requires separate permission and review before sharing. Check each action and avoid sensitive screens. Filters can miss personal data. Stopping a task cannot undo a completed action.

Account settings and manual memories are encrypted using Android Keystore. Chats, drafts and attachments live in private app storage without additional database encryption. Deleting local data cannot recall remote requests or files handed to other apps.
