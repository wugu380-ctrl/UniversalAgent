# 腾讯、百度、讯飞与智谱接入核对

2026-12-13（中国时间）核对官方公开资料，并对照 Android 工程中的 `Access`、`ProviderRoutes`、`Gateway`、`ModelCatalog` 和三套协议适配器。未登录控制台，未使用真实密钥、发起推理、验证额度或账单。下列地址表示厂商提供的访问方式。客户端实现、模型能力、账户开通状态及第三方工具授权分别判断。

## 先选正确的产品

- 自建手机助手、后台任务、定时执行或批量处理，先选择允许相应用途的标准 API。订阅文档写明交互使用、限定客户端或限定编程任务时，不能从协议相同推断本应用得到授权。本文没有找到任何一家把 Universal Agent 明列为已批准工具。
- 表中路径均从主机名后的第一个斜杠开始，已含协议后缀。用原始 HTTP 发送 JSON 时不要再拼接 `/v1`。表中的「—」表示未找到对应产品的官方说明。不得把套餐请求自动切到按量地址重试。
- Chat、Responses 以及下文明确支持的模型列表通常使用 `Authorization: Bearer <API_KEY>`。Messages 按各家单独核对。除明示 curl 示例外，按兼容 SDK 的认证方式实现仍需合法账户联调。一次只发一套密钥头。模型清单中的候选、能力或「在线」标识均不授权自动开启本地工具、网页访问、截图读取或原文件上传。
- 额度按实际请求计。一次问答可能包含多次推理、工具回传和历史输入。不同模型的缓存、思考、搜索等成本不能直接按客户端显示的字数计。限流、失败、流中断后应先检查响应和账单，避免重放已计费请求。

## 腾讯云 TokenHub 与原混元

### 站点、地址及认证

[原混元迁移公告](https://cloud.tencent.com/document/product/1729/131925)说明旧平台已安排在 2026 年 9 月 30 日停服。迁移需在 TokenHub 开通模型服务、创建新密钥、核对新模型 ID 和地址。旧配置仅供识别，不能自动把原密钥发送至新域名。

[TokenHub 按量调用概览](https://cloud.tencent.com/document/product/1823/130079)给出广州站 `https://tokenhub.tencentmaas.com` 与新加坡站 `https://tokenhub-intl.tencentmaas.com`。按服务实际开通站点选，禁止跨站尝试鉴权。个人套餐表列广州域名，企业版按区域选择。旧 Coding Plan 单独使用 `https://api.lkeap.cloud.tencent.com`。

| 产品 | Chat | Responses | Messages |
| --- | --- | --- | --- |
| 按量及资源包 | `/v1/chat/completions` | `/v1/responses` | `/v1/messages` |
| 通用、Hy 个人 Token Plan | `/plan/v3/chat/completions` | `/plan/v3/responses` | `/plan/anthropic/v1/messages` |
| 企业专业、轻享 Token Plan | `/plan/v3/chat/completions` | `/plan/v3/responses` | `/plan/anthropic/v1/messages` |
| Coding Plan | `/coding/v3/chat/completions` | — | `/coding/anthropic/v1/messages` |

[Messages 接口](https://cloud.tencent.com/document/product/1823/135874)明确要求 `anthropic-version: 2023-06-01`，优先 `x-api-key`，也接受 Bearer。此处没有将 TokenHub 新版接口特性套用到旧 Coding Plan。[旧套餐的 Codex 指南](https://cloud.tencent.com/document/product/1823/130098)使用 Chat 兼容路径，不能据此为旧套餐打开 Responses。

### 选型、额度与授权

| 入口 | 配置和边界 |
| --- | --- |
| [按量 API 与模型列表](https://cloud.tencent.com/document/product/1823/130078) | 持本站普通 Key 调用 `GET /v1/models`，读取 `data[].id/name/status`。用 ID 请求，`online` 仅表示在线，`pre-offline` 需要准备迁移。401 查密钥及站点，402 类错误还要查模型开通和额度。平台目录不保证本密钥享有权限，不据此推断视觉或函数调用。 |
| [个人 Token Plan](https://cloud.tencent.com/document/product/1823/130060)及[密钥说明](https://cloud.tencent.com/document/product/1823/130119) | 通用、Hy 共用本人 `sk-tp-` 密钥，各有 Lite、Standard、Pro、Max。用完不转扣账户余额，按订阅月刷新。限个人在兼容 AI 工具中使用，禁止脚本、应用后端、非交互批量调用。Hy 当前说明限文本，以 `hy4`、`hy4-flash` 为主。通用还列出 `tc-code-latest`、`deepseek/deepseek-flash`、`glm-5.4`、`kimi-k3.1-pro`、`minimax-m4` 等。动态路由不保证固定模型和视觉能力。 |
| [企业版概述](https://cloud.tencent.com/document/product/1823/131172)、[专业版](https://cloud.tencent.com/document/product/1823/130659)、[轻享版](https://cloud.tencent.com/document/product/1823/131173) | 专业版共用月度积分池，区分缓存命中、未命中、写入和输出。轻享版共用月度 Token 池，**只支持 `auto`**。按[企业版快速入门](https://cloud.tencent.com/document/product/1823/130660)从企业套餐创建密钥，核对可用模型、独占额度、总额上限和 TPM。企业文档未证明固定前缀，不能按个人版 `sk-tp-` 校验。支持的业务范围遵守企业合同及管理员配置。 |
| [Coding Plan](https://cloud.tencent.com/document/product/1823/130092)与[常见问题](https://cloud.tencent.com/document/product/1823/130103) | `sk-sp-` 专属 Key，文本模型入口 `tc-code-latest`。限编程工具内交互，不得用于脚本、应用后端或非交互批量。按请求控制，5 小时、周、订阅月分别计数，用尽等待相应窗口恢复。与阿里同前缀，不能据此自动选择服务商。 |

个人版模型表仍可能出现已到公告下线日的条目。按核对日，`hy4-preview` 的 12 月 7 日已过，Hy 套餐 `hy3` 计划 12 月 30 日下线，通用套餐 `kimi-k2.7-code` 计划 2027 年 1 月 7 日下线。新安装不宜依赖这些旧别名，已有配置以实时服务状态确认。

### 协议细节

- [Chat 接口](https://cloud.tencent.com/document/product/1823/135872)优先用于兼容范围较窄的翻译等模型。按型号传 `max_tokens`、`thinking.type` 和 `reasoning_effort`。思考模式下需要保留工具调用轮原始 `reasoning_content`。部分模型开启思考时强制工具选择会报 400，默认让模型自行选择。流式工具参数必须按索引拼完整后再校验。
- [Responses 兼容范围](https://cloud.tencent.com/document/product/1823/133813)需逐模型检查。可用 URL 或 Base64 传图，文件采用 `input_file.file_data`，不要直接传别处的文件 ID。部分内置工具或参数可能被忽略，收到 200 后仍要检查实际输出事件与调用结果。
- Messages 的 `assistant` 工具块、思考块及签名按原顺序保留，下一条 `user` 回齐对应的 `tool_result`。图片需模型明确支持，能接收文档也不保证返回引用。客户端应只在当前工具循环内持有所需中间内容。

## 百度智能云千帆

统一主机为 `https://qianfan.baidubce.com`。普通接口按[鉴权文档](https://cloud.baidu.com/doc/qianfan-api/s/vmwbl43ut)使用千帆 API Key。普通 Messages 的[百度官方请求示例](https://cloud.baidu.com/article/9967292)使用 `x-api-key` 和 `anthropic-version: 2023-06-01`。套餐页主要给出兼容协议和地址，未逐档复证这两项请求头。

| 产品 | Chat | Responses | Messages |
| --- | --- | --- | --- |
| 千帆普通服务 | `/v2/chat/completions` | `/v2/responses` | `/anthropic/v1/messages` |
| Token Plan 个人 | `/v2/tokenplan/personal/chat/completions` | — | `/anthropic/tokenplan/personal/v1/messages` |
| Token Plan 企业 | `/v2/tokenplan/team/chat/completions` | — | `/anthropic/tokenplan/team/v1/messages` |
| 存量 Coding Plan | `/v2/coding/chat/completions` | — | `/anthropic/coding/v1/messages` |

### 普通服务选模与参数

[GET /v2/models](https://cloud.baidu.com/doc/qianfan-api/s/Amwbl43sp)是优先使用的能力来源。列表里的标题字段为 `model_name`，调用参数使用 `id`。普通服务目录不能替代订阅账户的可用模型清单。

| 返回字段 | 工程处理 |
| --- | --- |
| `type`、`status` | 识别 chat。图片生成、视频、向量和重排不进入对话。active、new、soon_offline 可区分显示，offline 不允许选择。 |
| `endpoints` | 仅匹配表中普通服务三个完整相对路径。已选协议仍可用则保留，否则切换到该模型声明的可用协议。不能把返回内容当作任意网址。 |
| `architecture.input_modalities`、`output_modalities` | 文本输入输出均适用才用于普通对话，按明确的 image 输入识别图片。能读图片不能推定能接收 PDF。 |
| `features` | 识别 function_call、web_search、structured_output、prompt_caching 与 fim_completion。部分属性表写字符串，示例用数组，两类均应容忍。 |
| `prompt_tokens`、`max_tokens`、`max_completions_tokens`、`context_length` | 分别显示最大输入、可见输出、思考加输出、完整上下文。不能把第三项作为可见输出值回填。 |
| `rpm`、`tpm`、`pricing` | 主账号分钟上限与实时余量分开。价格可固定或分段。客户端展示声明的上限，未实现按所有模型分档精确估费。 |

[文本生成](https://cloud.baidu.com/doc/qianfan-api/s/wmwbl48n4)和[思考模式说明](https://cloud.baidu.com/doc/qianfan-api/s/5mwsodmx3)区分 `thinking.type`、`enable_thinking` 与不同模型的推理强度。GLM-5.3、5.3-Flash 不能关思考。不要对所有模型强发采样参数或强制工具。工具调用按 `assistant.tool_calls` 与 `tool.tool_call_id` 配对，切换服务时不要带入别家未完成的工具历史。[视觉接口](https://cloud.baidu.com/doc/qianfan-api/s/ymwbl48ky)支持 `image_url`，按文档校验链接、Base64 和尺寸。[Responses 接口](https://cloud.baidu.com/doc/qianfan-api/s/dmwbl48vd)支持状态化续接，客户端采用本地历史时避免再附加 `previous_response_id`。未明确关闭服务端存储时不能向用户保证零留存。

### 三类套餐不能混用

- [个人 Token Plan](https://cloud.baidu.com/doc/qianfan/s/Dmrabu8b6)配合[使用须知](https://cloud.baidu.com/doc/qianfan/s/mmt8h5mfp)。使用个人版专属 Key，仅限兼容编程与智能体工具中的交互，禁脚本、后端和非交互批量。Mini、Lite、Pro、Max 等档位及活动版以购买页为准。Token 制统一计输入、输出与缓存，积分制分项折算。积分制 5 小时及 7 天限制文档说明暂取消，不应硬编码长期豁免。总量耗尽后等待恢复，不扣普通余额。
- 个人版 `qianfan-code-latest` 取控制台当前模型。也可按套餐权限传 `deepseek-v4.1-flash-1017`、`deepseek-v4-pro-0813`、`glm-5.3`、`glm-5.3-flash`。表中 `ernie-5.5-flash-preview`、`ernie-light-dt-1.0`、`unlimited-ocr-2` 限积分制。OCR 不作为通用聊天。百度搜索需另外核对工具额度，传普通 Key 可能按普通服务另行收费。
- [企业 Token Plan](https://cloud.baidu.com/doc/qianfan/s/ymq8wwch2)由管理员分配轻享、标准、高级或尊享席位，成员创建本人专属 Key。每席一人，限兼容工具交互，禁止脚本、后端。先扣席位积分，再扣最早到期的共享包。席位到期后即使有共享积分也会拒绝服务。官方列出上述六个具体聊天 ID 及 OCR，未确认个人版路由别名通用。`glm-5.3-flash` 暂不支持文件输入。企业说明明确输入和输出不用于模型训练，此说明仅适用于该产品。
- [旧 Coding Plan](https://cloud.baidu.com/doc/qianfan/s/imlg0beiu)使用原套餐专属 Key。控制台路由 `qianfan-code-latest` 变更后约一分钟生效，固定 ID 列有 `deepseek-v4-pro`、`glm-5.1`。按[升级与权益调整说明](https://cloud.baidu.com/doc/qianfan/s/Tmraddql4)，迁移前原权益按原规则，申请时剩余有效期需大于 24 小时。迁移后核对新套餐、密钥、地址、额度及有效期，不能直接重写旧配置或自行迁移。
- 个人版 401 先查密钥是否专用、路径是否匹配和订阅有效期，403 查订阅及模型权限，429 区分剩余额度和临时限流。旧套餐出现 `coding_plan_cluster_rate_limited` 时等待恢复，不自动更换计费入口。以上错误以各套餐官方错误码表为准。

## 科大讯飞星辰 MaaS 与 Astron 套餐

### 地址、凭证与模型

三种产品的主机名不同。使用各自控制台的 API Key，普通 MaaS 示例为 `ak-` 开头，但不能把示例当成全部凭证的格式要求。不要粘贴旧 WebSocket 服务的 AppID 和签名用 Secret。

| 产品 | HTTPS 主机 | Chat | Responses | Messages |
| --- | --- | --- | --- | --- |
| 普通 MaaS | `maas-api.cn-huabei-1.xf-yun.com` | `/v2/chat/completions` | `/v1/responses` | `/anthropic/v1/messages` |
| [Astron Token Plan](https://maas.xfyun.cn/document/guide/5、套餐订阅/5.2%20Tokenplan.html) | `maas-token-api.cn-huabei-1.xf-yun.com` | `/v2/chat/completions` | `/v1/responses` | `/anthropic/v1/messages` |
| [Astron Coding Plan](https://maas.xfyun.cn/document/guide/5、套餐订阅/5.1%20Codingplan) | `maas-coding-api.cn-huabei-1.xf-yun.com` | `/v2/chat/completions` | `/v1/responses` | `/anthropic/v1/messages` |

套餐说明提供 Chat 基址 `/v2`、Anthropic 基址 `/anthropic` 和 Responses 完整路径。表内 Chat 与 Messages 后缀按对应 MaaS 接口展开。未从三种产品的以上文档确认稳定的 `GET /models`，优先使用官方参考 ID 或控制台的模型标识。未列出接口时不应自动发探测请求。

- [Chat](https://maas.xfyun.cn/document/guide/3、API%20接口/3.1%20星火模型%20API/3.1.1%20Chat)使用 Bearer。普通星火可选 `spark-x2.6`、`spark-x2.6-4b`、`spark-x2.6-preview` 等。该接口的内容块只列文本。以 `max_completion_tokens` 控制思考和输出的总量，旧 `max_tokens` 已废弃。省略固定的 `temperature=1`、`top_p=0.95`。用 `thinking.type` 表示 enabled、disabled 或 auto。工具最多 128 个，支持 function 与独立的 web_search，流式以 `[DONE]` 结束。
- [Responses](https://maas.xfyun.cn/document/guide/3、API%20接口/3.1%20星火模型%20API/3.1.2%20Responses.html)使用 Bearer。注意版本为 v1。用 `max_output_tokens`、`reasoning.effort`，后者列有 none、low、medium、high、max。按 SSE 事件分别处理增量、工具调用和完成状态。函数结果用对应调用 ID 回传。
- [Messages](https://maas.xfyun.cn/document/guide/3、API%20接口/3.1%20星火模型%20API/3.1.3%20Anthropic.html)示例使用 `x-api-key`，未列强制版本头。按该协议传 `max_tokens` 和对应型号支持的 thinking 类型。工具用 `tool_use.id` 对应 `tool_result.tool_use_id`。保留思考时原样回传历史块。官方说明签名目前可能为空，兼容例外仅作用于明确支持此行为的服务，不能放宽原生 Claude 的校验。
- [普通服务限流](https://maas.xfyun.cn/document/guide/1、快速开始/1.3%20速率限制.html)分密钥及模型独立计算并发和 TPM。默认值为 20 并发、每分钟 100 万 Token，实际额度以账号为准。SSE 在结束前占用并发。限流 429 和已部分处理的 503 要分开处理，后者可能已计费。

### 套餐限制

[Token Plan](https://maas.xfyun.cn/document/guide/5、套餐订阅/5.2%20Tokenplan.html)按标准、高级、尊享成员区分，月度有效期 31 天。月积分分别为 2 万、6 万、20 万，TPM 分别为 200 万、300 万、500 万。未命中输入、缓存命中、输出、思考分别折算，再乘时段系数。另赠的图片理解、OCR 等 Skill 使用独立开放平台鉴权和赠量，不能据此给普通星火模型开启图片或文件输入。

- 套餐型号使用平台 ID。例如 `spark-x2.6`、`xsparkx2flash`、`xopglm52`、`xopglm51`、`xopglm5`、`xopkimik26`、`xopkimik25`、`xopqwen35397b`、`xopqwen36v35b`、`xopqwen35v35b`、`xop3qwencodernext`、`xopglmv47flash`。模型收费表注明部分 Kimi 和 Qwen 支持多模态，能否通过所选协议直接传图仍需核对。
- Token Plan 表中旧 `spark-x2.5` 和 `xopdeepseekv4pro` 标注 2026 年 11 月 24 日下线，`xminimaxm25` 标注 12 月 16 日即将下线。以实际控制台清单为准。Token Plan 页面未明确本应用是否在许可范围内，不能据此承诺可用于后台或非交互任务。

[Coding Plan](https://maas.xfyun.cn/document/guide/5、套餐订阅/5.1%20Codingplan)第 3.2 节只允许在编程工具内交互式编码。禁止自动化脚本、批处理、后端、非编程工具或非交互调用。本应用的通用手机任务不符合该限定。高效版使用 5 小时、周、订阅月请求数上限，速通版按订阅月上限，模型与时段另有抵扣系数。无忧、专业两版文档已标下线。专属路由 `astron-code-latest` 跟随控制台选择，通常等待 1 至 3 分钟生效。也列出 `auto`、`xsparkx2flash`、`xopglm52`、`xopkimik26` 等，不能直接搬用 Token Plan 的清单或状态。

## 智谱开放平台 GLM

主机为 `https://open.bigmodel.cn`。这里讨论中国站，不混用国际站 Z.ai、其他云厂商托管的 GLM 或网页会员。

| 入口 | Chat | Responses | Messages |
| --- | --- | --- | --- |
| 按量、普通资源包 | `/api/paas/v4/chat/completions` | `/api/v1/responses` | `/api/anthropic/v1/messages` |
| 个人、团队 Coding Plan | `/api/coding/paas/v4/chat/completions` | `/api/v1/responses` | `/api/anthropic/v1/messages` |

[Chat 兼容文档](https://docs.bigmodel.cn/cn/guide/develop/openai/introduction)和[Responses 文档](https://docs.bigmodel.cn/cn/guide/develop/responses/introduction)采用 Bearer。[工具兼容文档](https://docs.bigmodel.cn/cn/coding-plan/tool/others)给出 `/api/anthropic` 基址，表中按 SDK 补全 `/v1/messages`。应用使用 Bearer 与 Anthropic 兼容版本头，未从这些页面核实该组合对全部型号的支持范围。未查到面向所有套餐的通用模型列表 API 保证，套餐目录采用参考 ID。

### 额度归属和客户端授权

1. 按[密钥分类管理说明](https://docs.bigmodel.cn/cn/coding-plan/notice/api-key-management)，自 2026 年 10 月 16 日起，新建标准、个人、团队密钥分开管理。新标准密钥即使填在编程工具中也可能扣普通余额。不能通过修改地址更换凭证归属。
2. 历史密钥先看控制台分类。对兼容密钥，标准 Chat 使用普通额度，订阅 Chat 依账号历史判定。共享地址的 Messages 和 Responses 对曾有套餐的账号可能走套餐，过期会中断。不能把同一个历史兼容密钥当成两个相互隔离的资金来源。
3. [指定工具名单](https://docs.bigmodel.cn/cn/coding-plan/tool/others)明确限制工具和产品环境，未列本应用。名单中的部分通用智能体工具也可能在高负载时排队。未经单独许可时，本应用只应在本地查看套餐候选，实际通用任务选择标准 API。
4. [个人套餐](https://docs.bigmodel.cn/cn/coding-plan/overview)列出 GLM-5.4、5.3、5.3-Flash。Lite、Pro、Max 同时受滚动 5 小时及每周积分限制。GLM-5.4 的 1M 上下文与套餐建议客户端值 512000 应分开理解。[团队版](https://docs.bigmodel.cn/cn/coding-plan/team)按标准或高级席位管理，成员使用本人席位密钥。缓存命中、输出及 MCP 使用分别核算。按量并发查[速率限制](https://docs.bigmodel.cn/cn/api/rate-limit)，不套用订阅积分。

### 思考、工具、跨轮和多模态

- [GLM-5.4 模型卡](https://docs.bigmodel.cn/cn/guide/models/glm-5.4)列出文本、图片、视频、文件输入，1M 上下文、128K 输出。普通应用只按当前可发送的媒体格式展示，不能从「文件输入」推断任意文件格式、大小或协议都可用。GLM-5.3 与 5.3-Flash 的模态也不能互换。
- [思考模式](https://docs.bigmodel.cn/cn/guide/capabilities/thinking-mode)中，5.4、5.3、5.3-Flash 需开启思考。[工具调用](https://docs.bigmodel.cn/cn/guide/capabilities/function-calling)要求原始 `tool_calls`、调用 ID 和工具结果连续配对。交错式思考的 `reasoning_content` 按原顺序回传。流式工具参数分片需按调用合并，并检查正常结束状态。
- 保留式思考在 Coding Plan 及 5.4 起的普通服务默认开启。显式设 `clear_thinking=false` 需要提供连续且未改写的完整思考历史。应用按当前工具循环暂存中间内容，Chat 对强制思考型号显式设 `clear_thinking=true`。不承诺跨会话保留式思考、完整缓存命中或恢复未完成工具轮。
- [Responses 兼容说明](https://docs.bigmodel.cn/cn/guide/develop/responses/introduction)有独立基址和续接机制。客户端使用本地历史时避免与服务端历史叠加。协议支持、文件、流式函数参数、服务端搜索和上下文续接分别验证。

## 回归检查和待验证项

| 检查 | 期望 |
| --- | --- |
| 离线切换产品和协议 | 检查最终主机、版本路径、认证头及是否有多余后缀。相同模型 ID 不得自动换域或更换套餐。限制使用的入口只做本地检查。 |
| 模拟模型列表 | 千帆分别返回数组、单字符串、空值、已下线状态及恶意绝对 URL。只识别合法相对路径并分开展示限额。腾讯列表仅给在线状态时不增加图片或工具能力。 |
| 模拟多轮工具流 | 分片、多个并行调用、空签名特例、流中断、服务端报错逐个覆盖。未完成的工具参数不得执行。思考中间值不进入可见文本和持久化聊天记录。 |
| 有授权的单独联调 | 对合法标准 API 或明确获准的套餐，从一条短文本开始，核对控制台扣费产品，再依次检查无副作用的工具回合、公开样例图及小型 PDF。不同产品分开建配置。不得拿真实账户做全模型自动扫测。 |
| 仍需单独确认 | 账户可用型号、第三方工具授权、实时余额和账单、地域权限、每个模型的组合能力、服务端数据保留策略及动态限流，均无法由离线单测证明。 |
