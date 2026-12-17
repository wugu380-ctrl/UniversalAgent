# Universal Agent 0.2.1 · 选择和核对模型入口

2026 年 12 月 13 日 · Android 预览版 · 13 个品牌 · 31 个可选入口 · 82 种协议组合

需要在手机上聊天、阅读文件、使用记忆或操作设备时，优先选**开发者按量 API**，并核对数据处理要求。已有订阅的人，应先按密钥的发放平台和产品找入口，再确认套餐是否允许本应用、当前用途、模型和席位。没有确认的先看本地目录。不要为测试通用助手而盲目买编程套餐。

**这次完成的是接入适配和本地验证。** 下表的 30 种 Chat、24 种 Responses、28 种 Messages 是应用能构造的请求。每一行包含该产品已知或可按官方兼容说明配置的协议，具体模型可能只支持其中一部分。此次没有拿用户密钥请求厂商，没有验证任何新套餐的权限、地区可达性、真实工具调用成功率或账单。订阅条款与价格会变，使用前请点产品名复查。

## 先看哪一章

- [DeepSeek 与小米 MiMo](providers/deepseek-mimo.md) 涵盖开发者 API、MiMo 个人和团队密钥、工具调用、搜索计费与思考开关。
- [千问、百炼、方舟、Kimi 与 MiniMax](providers/aliyun-ark-kimi-minimax.md) 涵盖共享密钥前缀、模型档位、签名与密文续接、个人数据政策和超额扣费。专题中标为 0.2.0 的段落记录改造前状态，本页和随包测试记录反映 0.2.1。
- [腾讯、百度、讯飞与智谱](providers/tencent-baidu-spark-glm.md) 对照按量、个人、企业、旧套餐迁移、模型能力字段、限流与指定客户端条件。
- [OpenAI、Anthropic 与 Google](providers/openai-anthropic-google.md) 对照开发者计费与个人订阅、工具和推理参数、视觉和文件、停服型号。

## 用套餐前的判断

| 对应的密钥 | 推荐处理 | 具体风险 |
| --- | --- | --- |
| 通用开发者 API | 先核对站点和密钥归属。仅在可接受计费的前提下点「测试连接」。 | 余额、试用金、模型授权、服务配额彼此独立。网页或手机会员权益不能自动转成开发者额度。 |
| 千问、百炼 Token Plan | 限获支持的编程或智能体工具交互。先确认本人席位、个人或团队条款。 | [千问权限与数据说明](https://platform.qianwenai.com/docs/token-plan/token-plan-permissions-and-usage)和[百炼 FAQ](https://help.aliyun.com/zh/model-studio/token-plan-faq)需分别核对。个人版输入输出涉及模型改进，涉及隐私、患者资料或内部文件时不要直接发送。 |
| 智谱 Coding Plan | [官方工具清单](https://docs.bigmodel.cn/cn/coding-plan/tool/others)未列本应用。无额外授权请使用按量 API。 | 选择套餐模板不保证按套餐扣费。Messages 和 Responses 与按量地址相同，密钥归属尤其重要。 |
| MiMo Token Plan、腾讯/百炼/讯飞/旧千帆 Coding Plan | 仅供获准编程工具和相应编程用途。模板可查资料和做本地校验，未获额外许可时不应调用。 | 不用普通聊天、手机操作、自动脚本或后台批量请求消耗这些权益。千帆旧套餐已停售，仅供迁移前仍有效的老用户。 |
| 方舟 Agent Plan 或 Coding Plan | 选择正确的产品路径、席位和模型，核查[方舟官方说明](https://docs.volcengine.com/docs/ark/agent-plan-personal-other-tools?lang=zh)。 | 个人版 Coding Plan 误用普通路径可能按量计费。Agent Plan 开启超额后付费时仍可能产生账单。 |
| MiniMax M Plan、Kimi Code | 核对个人交互限制、客户端和档位，查看[MiniMax 套餐 FAQ](https://platform.minimax.cn/docs/m-plan/faq)和[Kimi Code 文档](https://www.kimi.com/code/docs/)。 | MiniMax 同主机凭密钥区分产品，积分包可能续扣。Kimi 会员额度、加油包和开放平台余额分开。 |
| 腾讯、百度、讯飞 Token Plan | 依各档许可选择交互工具。腾讯区分个人与企业，百度按独立席位路径，讯飞分产品主机。 | [腾讯企业轻享版](https://cloud.tencent.com/document/product/1823/131173)只选 `auto`，专业版需管理员授权。[千帆企业版](https://cloud.baidu.com/doc/qianfan/s/ymq8wwch2)可能在席位积分后消耗共享积分。 |

应用不伪造官方客户端身份，不在失败后改用另一家、另一个区域或按量路径。套餐初次发起文字或语音会话前会展示适用范围和费用提示，取消会保留已有草稿。确认只在当前应用会话内有效，编辑配置后重置。此操作只能表达使用者已经核对条件，无法替代服务商授权。

## 地址与鉴权速查

表内各路径直接接在该行的 `https://` 主机后，已包含版本与操作名，供核对出站请求。**在应用中选择模板即可，无需手动拼接。** 自定义接口只填协议对应的 Base URL。横线表示未开放该组合。Chat 和 Responses 使用 `Authorization: Bearer`。Messages 列的 B 表示 Bearer，X 表示 `X-API-Key`，两者不会同时发送。Claude 原生版本头为 `2026-10-21`，已适配的兼容 Messages 一般用 `2023-06-01`，星火按示例省略。不同产品对版本头、工具和账户权限的实际接受情况仍需单独联调。

### 17 个订阅入口

| 服务与官方文档 | HTTPS 主机 | Chat | Responses | Messages | Messages 认证 |
| --- | --- | --- | --- | --- | --- |
| [MiniMax · M Plan](https://platform.minimax.cn/docs/m-plan/faq) | `api.minimax.cn` | `/v1/chat/completions` | `/v1/responses` | `/anthropic/v1/messages` | B |
| [千问 · Token Plan](https://platform.qianwenai.com/docs/token-plan/token-plan-faq) | `token-plan.maas.qianwenaiapi.com` | `/compatible-mode/v1/chat/completions` | `/compatible-mode/v1/responses` | `/apps/anthropic/v1/messages` | B |
| [阿里云百炼 · Token Plan](https://help.aliyun.com/zh/model-studio/token-plan-faq) | `token-plan.cn-beijing.maas.aliyuncs.com` | `/compatible-mode/v1/chat/completions` | `/compatible-mode/v1/responses` | `/apps/anthropic/v1/messages` | B |
| [阿里云百炼 · Coding Plan](https://help.aliyun.com/zh/model-studio/coding-plan) | `coding.dashscope.aliyuncs.com` | `/v1/chat/completions` | — | `/apps/anthropic/v1/messages` | B |
| [智谱 GLM · Coding Plan](https://docs.bigmodel.cn/cn/coding-plan/tool/others) | `open.bigmodel.cn` | `/api/coding/paas/v4/chat/completions` | `/api/v1/responses` | `/api/anthropic/v1/messages` | B |
| [火山方舟 · Agent Plan](https://docs.volcengine.com/docs/ark/agent-plan-personal-other-tools?lang=zh) | `ark.cn-beijing.volces.com` | `/api/plan/v3/chat/completions` | `/api/plan/v3/responses` | `/api/plan/v1/messages` | B |
| [火山方舟 · Coding Plan](https://docs.volcengine.com/docs/ark/coding-plan-personal-plan-overview?lang=zh) | `ark.cn-beijing.volces.com` | `/api/coding/v3/chat/completions` | `/api/coding/v3/responses` | `/api/coding/v1/messages` | B |
| [Kimi · Kimi Code](https://www.kimi.com/code/docs/) | `api.kimi.com` | `/coding/v1/chat/completions` | `/coding/v1/responses` | `/coding/v1/messages` | X |
| [小米 MiMo · Token Plan](https://mimo.mi.com/docs/zh-CN/tokenplan/Token%20Plan/subscription) | `token-plan-cn.xiaomimimo.com` | `/v1/chat/completions` | `/v1/responses` | `/anthropic/v1/messages` | B |
| [腾讯混元 · Coding Plan](https://cloud.tencent.com/document/product/1823/130092) | `api.lkeap.cloud.tencent.com` | `/coding/v3/chat/completions` | — | — | — |
| [腾讯混元 · Token Plan 个人版](https://cloud.tencent.com/document/product/1823/130060) | `tokenhub.tencentmaas.com` | `/plan/v3/chat/completions` | `/plan/v3/responses` | `/plan/anthropic/v1/messages` | X |
| [腾讯混元 · Token Plan 企业版](https://cloud.tencent.com/document/product/1823/130660) | `tokenhub.tencentmaas.com` | `/plan/v3/chat/completions` | `/plan/v3/responses` | `/plan/anthropic/v1/messages` | X |
| [讯飞星火 · Token Plan](https://maas.xfyun.cn/document/guide/5%E3%80%81%E5%A5%97%E9%A4%90%E8%AE%A2%E9%98%85/5.2%20Tokenplan.html) | `maas-token-api.cn-huabei-1.xf-yun.com` | `/v2/chat/completions` | `/v1/responses` | `/anthropic/v1/messages` | X |
| [讯飞星火 · Coding Plan](https://maas.xfyun.cn/document/guide/5%E3%80%81%E5%A5%97%E9%A4%90%E8%AE%A2%E9%98%85/5.1%20Codingplan) | `maas-coding-api.cn-huabei-1.xf-yun.com` | `/v2/chat/completions` | `/v1/responses` | `/anthropic/v1/messages` | X |
| [百度千帆 · Token Plan 个人版](https://cloud.baidu.com/doc/qianfan/s/Dmrabu8b6) | `qianfan.baidubce.com` | `/v2/tokenplan/personal/chat/completions` | — | `/anthropic/tokenplan/personal/v1/messages` | X |
| [百度千帆 · Token Plan 企业版](https://cloud.baidu.com/doc/qianfan/s/ymq8wwch2) | `qianfan.baidubce.com` | `/v2/tokenplan/team/chat/completions` | — | `/anthropic/tokenplan/team/v1/messages` | X |
| [百度千帆 · Coding Plan（存量）](https://cloud.baidu.com/doc/qianfan/s/imlg0beiu) | `qianfan.baidubce.com` | `/v2/coding/chat/completions` | — | `/anthropic/coding/v1/messages` | X |

### 14 个按量入口

| 服务与官方文档 | HTTPS 主机 | Chat | Responses | Messages | Messages 认证 |
| --- | --- | --- | --- | --- | --- |
| [DeepSeek](https://api-docs.deepseek.com/zh-cn/) | `api.deepseek.com` | `/chat/completions` | `/responses` | `/anthropic/v1/messages` | B |
| [智谱 GLM](https://docs.bigmodel.cn/cn/guide/develop/openai/introduction) | `open.bigmodel.cn` | `/api/paas/v4/chat/completions` | `/api/v1/responses` | `/api/anthropic/v1/messages` | B |
| [小米 MiMo](https://mimo.mi.com/docs/zh-CN/quick-start/summary/first-api-call) | `api.xiaomimimo.com` | `/v1/chat/completions` | `/v1/responses` | `/anthropic/v1/messages` | B |
| [千问](https://platform.qianwenai.com/docs/developer-guides/clients-and-developer-tools/other-tools) | `maas.qianwenaiapi.com` | `/compatible-mode/v1/chat/completions` | `/compatible-mode/v1/responses` | `/apps/anthropic/v1/messages` | B |
| [阿里云百炼](https://help.aliyun.com/zh/model-studio/base-url) | `dashscope.aliyuncs.com` | `/compatible-mode/v1/chat/completions` | `/compatible-mode/v1/responses` | `/apps/anthropic/v1/messages` | B |
| [火山方舟](https://docs.volcengine.com/docs/ark/integrate-third-party-tools?lang=zh) | `ark.cn-beijing.volces.com` | `/api/v3/chat/completions` | `/api/v3/responses` | `/api/compatible/v1/messages` | B |
| [MiniMax](https://platform.minimax.cn/docs/api-reference/text-openai-api) | `api.minimax.cn` | `/v1/chat/completions` | `/v1/responses` | `/anthropic/v1/messages` | B |
| [Kimi](https://platform.kimi.com/docs/get-api-key) | `api.moonshot.cn` | `/v1/chat/completions` | `/v1/responses` | `/anthropic/v1/messages` | B |
| [腾讯混元 · TokenHub](https://cloud.tencent.com/document/product/1823/130078) | `tokenhub.tencentmaas.com` | `/v1/chat/completions` | `/v1/responses` | `/v1/messages` | X |
| [讯飞星火](https://maas.xfyun.cn/document/guide/3%E3%80%81API%20%E6%8E%A5%E5%8F%A3/3.1%20%E6%98%9F%E7%81%AB%E6%A8%A1%E5%9E%8B%20API/3.1.1%20Chat) | `maas-api.cn-huabei-1.xf-yun.com` | `/v2/chat/completions` | `/v1/responses` | `/anthropic/v1/messages` | X |
| [百度千帆](https://cloud.baidu.com/doc/qianfan-api/s/Amwbl43sp) | `qianfan.baidubce.com` | `/v2/chat/completions` | `/v2/responses` | `/anthropic/v1/messages` | X |
| [OpenAI](https://developers.openai.com/api/docs/quickstart) | `api.openai.com` | `/v1/chat/completions` | `/v1/responses` | — | — |
| [Anthropic · Claude](https://platform.claude.com/docs/en/api/overview) | `api.anthropic.com` | — | — | `/v1/messages` | X |
| [Google · Gemini](https://ai.google.dev/gemini-api/docs/openai) | `generativelanguage.googleapis.com` | `/v1beta/openai/chat/completions` | — | — | — |

阿里体系把千问平台与百炼的主机、控制台和密钥分开，按同一品牌归类统计。腾讯原混元平台的枚举保留给旧配置读取，入口已隐藏，不能发送。自定义接口不计入 31 个模板。海外站点和工作空间专属域名如果没有固定模板，应按对应站点文档确认地址、数据边界和适用条款后再配置。本版没有实现所有国家、所有 API 或厂商专用 SDK。

## 配置与验证流程

1. **选择产品。** 在「模型与 API」选择订阅或按量。`sk-sp-` 同时见于千问、百炼和腾讯不同产品，程序不会靠它猜主机。MiMo 团队版 `ttp-` 与个人版 `tp-` 分开核对。能排除的明显错配会在列模型前拦截。密钥和自定义头保存在本机加密配置中。
2. **选择型号。** 新装不预设模型和密钥。点「选择模型」可看本地候选，保留手填、搜索和批量添加。套餐与星火按量先看参考列表。千问和百炼 Token Plan、MiniMax M Plan、Kimi Code 可在确认授权后手动刷新。这些产品的实际列表可用性取决于账号。其余套餐不探测列表。普通按量模板在空配置一次粘贴完整密钥时可请求模型列表，DeepSeek 还会查余额是否可用。手写自定义地址不自动发密钥。
3. **选择协议。** 主机由产品确定。切换协议时，设置页展示实际路径和认证方式。官方模型列表用原产品目录，Gemini 使用原生 `/v1beta/models` 和 `x-goog-api-key`。推理改用 OpenAI 兼容路径。返回的状态、输入模态、推理档、输出上限等仅按厂商实际声明展示。手填未知 ID 允许保存，已识别的向量、语音、图像生成等专用型号不作为普通对话模型使用。
4. **核对费用。** 「检查配置」仅在本地检查地址、密钥格式与参数，无法判断余额、额度和授权。「测试连接」会真实发送一条简短文本，可能产生费用。连接成功不代表图片、工具或套餐抵扣通过。无法确认账单归属时，请先停在本地检查阶段。
5. **配置工具与附件。** 默认关闭工具，模型切换后检查能力开关。编程专用套餐不提供通用设备操作。图片压缩后发送。直传 PDF 上限 4 MiB，仅开放原生 Claude Messages、OpenAI 或腾讯 TokenHub 按量 Responses，以及部分智谱 Chat 型号，仍需模型本身支持。自定义接口按协议提供开关。[千问 Responses](https://platform.qianwenai.com/docs/api-reference/chat/openai-responses.md)与[百炼 Responses](https://help.aliyun.com/zh/model-studio/qwen-api-via-openai-responses)要求公网文件链接，本版不会把本地 PDF 自动上传或转换成公网链接。可改用本地提取文本的文件格式。
6. **观察一次完整工具任务。** 调用工具时可能多次请求模型，实际额度以各服务商结算为准。中间协议内容仅在单次任务中回填，聊天历史不保留密文、签名和推理过程。OpenAI、千问、百炼、方舟、智谱、千帆的 Responses 显式使用 `store=false`。该选项控制响应对象，不等于服务端零留存或禁止训练。启用长期记忆时，所选配置的记忆也会随消息发送。

## 出错后先看什么

| 现象 | 先核对 |
| --- | --- |
| 401、403 或密钥类型不匹配 | 控制台、产品、地区、组织/席位、模型授权和指定客户端名单。不要跨主机轮流试密钥。 |
| 402、429 或额度提示 | 订阅窗口、积分余额、RPM/TPM、账户并发和是否开启超额付费。不要用循环请求判断剩余额度。 |
| 400、404、422 或不支持模型 | 检查模型是否已下线、路径版本、协议、推理模式、工具和附件。先用支持该任务的产品配置，保留原来的可用配置。 |
| 能出文字却无法连续调用工具 | 确认型号支持工具且已开启，检查流式是否完整、调用 ID 与结果是否匹配、必要签名或加密字段是否按协议回填。中途断开后先核对外部动作是否已发生。 |
| 列表为空或只有参考项 | 参考列表缺席不等于账户无模型，列表成功也不能确认该模型推理可用。可按控制台 ID 手填，避免把专用图片或语音型号填进对话接口。 |

本次测试包括构造真实 HTTP 请求对象、校验 URL 和认证头、模拟流式与非流式返回、检查工具回填与中断行为、APK 升级及界面走查。测试数据均为本地样例。应用未自动发起跨厂商批量推理，也未代购、续费、修改厂商控制台或变更网络权限。
