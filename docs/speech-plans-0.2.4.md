# 语音识别能否使用订阅额度

2026 年 12 月 13 日按 `Access.kt` 的 17 个订阅入口核对。这里的语音识别（ASR）指把一段录音转成文字。判断依据是厂商是否公布了相应套餐、转写模型和调用方式。账号实际授权和扣费还要看席位、地区、工具使用范围与账单。以下是文档核查，未用真实密钥消费额度。

## 有独立转写接口的订阅

| 入口 | 官方说明与适用范围 |
| --- | --- |
| [MiniMax M Plan](https://platform.minimax.cn/docs/guides/speech-to-text) | **明确支持**。转写指南列出了订阅 M Plan 和按量两种开通方式。模型为 `asr-1.0`，接收文件的地址是 `https://api.minimax.cn/v1/speech_to_text`。[订阅密钥规则](https://platform.minimax.cn/docs/m-plan/faq)说明超额后可能继续扣除积分包。 |
| [千问 Token Plan](https://platform.qianwenai.com/docs/token-plan/best-practices/speech-recognition) | **明确支持**。个人和已分配团队席位可用套餐密钥调用非实时模型 `qwen-audio-3.0-asr-flash`。主机为 `token-plan.maas.qianwenaiapi.com`。 |
| [阿里云百炼 Token Plan](https://help.aliyun.com/zh/model-studio/token-plan-speech-recognition) | **明确支持**。同一非实时模型，百炼北京站套餐主机为 `token-plan.cn-beijing.maas.aliyuncs.com`。两平台的密钥与主机分别绑定。[工具交互与使用限制](https://help.aliyun.com/zh/model-studio/token-plan-permissions-and-usage)适用于套餐调用。 |
| 火山方舟 Agent Plan [个人版](https://docs.volcengine.com/docs/ark/agent-plan-personal-voice-model?lang=zh)及[企业版](https://docs.volcengine.com/docs/ark/agent-plan-enterprise-voice-model?lang=zh) | **明确支持**。使用 Agent Plan 专属密钥和 `doubao-seed-asr-2.0`。[个人版语音模型](https://docs.volcengine.com/docs/ark/agent-plan-personal-plan-overview?lang=zh)受日额度和月额度约束，若已开启超额后付费，用尽月额度可能继续计费。 |
| [小米 MiMo Token Plan](https://mimo.mi.com/docs/zh-CN/tokenplan) | **有权益，场景受限**。个人版列出 `mimo-v2.5-asr`，按音频时长消耗 Credits。官方将套餐使用范围限定在编程工具，日常手机助手不按此权益启用。未把个人版规则推定给团队。 |

千问和百炼都要求走原生 DashScope 的 `POST /api/v1/services/aigc/multimodal-generation/generation`，支持直接传入 WAV 的 Base64 数据。官方上限 5 分钟。只应由本人通过合规工具主动发起，不将套餐接成对外服务、后台脚本或批处理。本项目并未取得厂商单独认证。

方舟 Agent Plan 走 `wss://openspeech.bytedance.com/api/v3/plan/sauc/bigmodel_async`，用 `X-Api-Key` 和 `X-Api-Resource-Id: volc.seedasr.sauc.duration`。聊天接口和普通语音接口地址都不适用于此套餐。[二进制分包与结果格式](https://www.volcengine.com/docs/6561/1354869)按豆包语音协议处理。客户端先完成短句录音，再按音频时长分包提交，需要额外等待上传。

## 其余 12 个入口

| 入口 | 套餐密钥用于生活助手转写的结论 |
| --- | --- |
| [百炼 Coding Plan](https://help.aliyun.com/zh/model-studio/coding-plan) | **场景受限**。指定编程工具与型号，不可沿用 Token Plan 的语音地址或密钥。 |
| [智谱 GLM Coding Plan](https://docs.bigmodel.cn/cn/coding-plan/tool/others) | **工具受限**。仅授权指定工具，本应用未列入。未确认编程套餐可抵扣 GLM-ASR。 |
| [火山方舟 Coding Plan](https://docs.volcengine.com/docs/ark/agent-plan-personal-faq?lang=zh) | **模型范围受限**。官方对照表只给 Coding Plan 列出语言和向量化模型，独立语音模型属于 Agent Plan 的权益。 |
| [Kimi Code](https://www.kimi.com/code/docs/kimi-code/models.html) | **尚无证据**。当前套餐模型表列出图片、视频等输入，未列语音转写。Kimi 客户端的语音功能不能据此转用。 |
| [腾讯 Coding Plan](https://cloud.tencent.com/document/product/1823/130092) | **场景受限**。面向编程工具，套餐文档注明模型暂不支持多模态。 |
| [腾讯 Token Plan 个人版](https://cloud.tencent.com/document/product/1823/130060) | **尚无证据**。未在通用与 Hy 套餐的清单中确认 Hy ASR。 |
| 腾讯 Token Plan 企业版[专业](https://cloud.tencent.com/document/product/1823/130659)及[轻享](https://cloud.tencent.com/document/product/1823/131173) | **尚无证据**。按套餐模型库和管理员授权使用。[TokenHub Hy ASR 接口](https://cloud.tencent.com/document/product/1823/141837)未说明企业套餐密钥和积分可通用。 |
| [讯飞星辰 Token Plan](https://maas.xfyun.cn/doc/guide/5%E3%80%81%E5%A5%97%E9%A4%90%E8%AE%A2%E9%98%85/5.2%20Tokenplan.html) | **另行鉴权**。官方列出极速语音转写 Skill 赠量，发到购买席位的账号。需到讯飞开放平台核对赠量并取得 APPID、APISecret 和 APIKey，不能直接复用星辰套餐密钥。 |
| [讯飞星辰 Coding Plan](https://maas.xfyun.cn/document/guide/5%E3%80%81%E5%A5%97%E9%A4%90%E8%AE%A2%E9%98%85/5.1%20Codingplan) | **场景受限**。限交互式编码场景，日常助手语音不适用。 |
| [百度千帆 Token Plan 个人版](https://cloud.baidu.com/doc/qianfan/s/Dmrabu8b6) | **尚无证据**。个人套餐支持模型中未确认[千帆语音识别 API](https://cloud.baidu.com/doc/qianfan-api/s/hmwbk769s)享受额度抵扣。 |
| [百度千帆 Token Plan 企业版](https://cloud.baidu.com/product/qianfan_home/token_plan.html) | **尚无证据**。官方说明了模型、坐席和积分池，未确认独立语音转写的接入资格。 |
| [百度千帆存量 Coding Plan](https://cloud.baidu.com/news/notice_e839687d-1cf7-4a5b-afbd-ea2f7bcd325d) | **存量限制**。官方已公告停止续费、迁移个人版，未确认旧套餐有独立 ASR 权益。 |

若语音服务未授权、超额、连接失败或响应无法确认，停止本次请求，保留用户选择。切到按量账户前须让用户自己选择。录音交给云端前应显示实际服务商和套餐，避免把识别与后续聊天的计费混在一起。
