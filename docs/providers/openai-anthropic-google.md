# OpenAI、Claude、Gemini 接入核查

2026 年 12 月 13 日。以下为开发者平台原文和 Universal Agent 0.2.1 代码对照，范围是这三个直连模板。未使用个人账户、真实密钥或付费调用。官网列出某款模型、账户可以列出该模型、一次推理成功、账单抵扣成功是四个不同的检查点。

## 订阅权益怎样用

| 账户 | 可走的官方途径 | 应用里选什么 |
| --- | --- | --- |
| ChatGPT | [符合条件的 Pro 和 Business](https://help.openai.com/en/articles/20001626-api-credits-benefit-for-eligible-chatgpt-subscriptions) 可申请关联一个 API 组织，激活后 API 赠额先于已购余额使用，月度剩余额度不滚存。余额耗尽会出现 429 和 `credit_balance_exhausted`。有已购余额或自动充值时可能继续付费。 | 在[独立的 API 账单](https://help.openai.com/en/articles/9039756-managing-billing-for-chatgpt-and-the-api-platform)确认组织、项目和赠额，再选 OpenAI 按量 API。ChatGPT 登录态及 Codex 使用额度不能填进密钥栏。 |
| Claude | [Max、Ultra 和 Team](https://support.claude.com/en/articles/17154008-monthly-api-credits-for-max-ultra-and-team-plans) 可按官方条件关联 Console 组织，符合条件的调用先用月度 API 赠额。用完后可转入预购或合同账单。Claude Code、Claude 应用和第三方 linked billing 另有结算规则。 | 选 Anthropic 按量 API，用该组织授权的开发者密钥。[Claude Code 使用条款](https://code.claude.com/docs/en/legal-and-compliance)限制把订阅 OAuth 用在第三方客户端。不能用复制登录令牌的办法抵扣月费。 |
| Google One AI | [Google AI Pro、Ultra 5x、Ultra 20x](https://developers.google.com/profile/help/benefits?hl=en) 可激活开发者权益，符合条件的 Google Cloud credits 可抵 Gemini API。需核对绑定的 Cloud Billing 账户和适用项目。[预付账户须保有有效预付余额](https://developers.google.com/profile/help/faq)，余额为零时赠额可能无法继续抵扣。 | 选 Google Gemini 按量 API，使用关联项目的 AI Studio 密钥。Gemini 应用会员权益、开发者赠额和项目 API 配额分别核对。 |

三家都需要在厂商侧核实资格和关联状态。建议先检查自动充值、剩余额度和账单归属，再用同一项目做一次短文本请求，核对用量记录与实际费用。界面只靠密钥格式或 HTTP 成功码无法判定这次是否消耗赠额。

## OpenAI

### 连接和模型

- 基址为 `https://api.openai.com/v1`，使用 Bearer 认证。通过 [GET /models](https://developers.openai.com/api/reference/resources/models/methods/list) 读取 `data[].id`。该列表主要提供 ID、所有者和创建时间，无法单独判定图片、工具、输出上限和计费能力。不要给实时、转写、嵌入、绘图等专用模型批量开启聊天。
- 默认走 [POST /responses](https://developers.openai.com/api/docs/guides/migrate-to-responses)。Chat 兼容入口为 `POST /chat/completions`。已存模型继续用用户选定的协议。旧型号出现弃用提示时参考 [API 生命周期](https://developers.openai.com/api/docs/deprecations)，不要把 ChatGPT 产品内下架日套到 API。
- 0.2.1 的候选包括 `gpt-6-luna`、`gpt-6.1-terra`、`gpt-6.2-sol`、`gpt-6.3-astra`。候选不代表已开通。切换前需要核验目标型号是否有相应工具和多模态能力。

### 固定推理档及参数

固定推理档这一列用 A 表示 `low / medium / high / xhigh / max`。留空表示不发送，采用平台默认值。Responses 使用 `reasoning.effort`，Chat 使用 `reasoning_effort`。参见 [GPT-6 与 6.1 迁移](https://developers.openai.com/api/docs/guides/latest-model?model=gpt-6-astra)、[GPT-6.2 迁移](https://developers.openai.com/api/docs/guides/latest-model?model=gpt-6.2-astra)、[部署清单](https://developers.openai.com/api/docs/guides/deployment-checklist)。

| 官方型号 | 可选固定推理档 | 自定义函数工具 |
| --- | --- | --- |
| `gpt-6-sol`、`gpt-6-luna` | A 加 `none` | 推荐 Responses。Chat 需显式设置 `none`。[Luna 默认为 medium](https://developers.openai.com/api/docs/models/gpt-6-luna)。 |
| `gpt-6.1-terra` | A 加 `none` | 仅 Responses，即使不推理也不能在 Chat 下调工具。 |
| `gpt-6-astra`、`gpt-6.1-sol` | A | 仅 Responses |
| `gpt-6.2-astra`、`gpt-6.2-sol`、`gpt-6.3-astra` | A | 仅 Responses |

- 上表型号在实际推理档不为 `none` 时去掉 `temperature`、`top_p`、`top_logprobs`。Chat 还要去掉 `logprobs`，Responses 的 `include` 里不要加 `message.output_text.logprobs`。限制要同时检查表单和自定义 JSON。Responses 设 `max_output_tokens`，Chat 设 `max_completion_tokens`。推理也占输出预算。
- GPT-6.2 不支持 `service_tier: flex`。[GPT-6.3 Astra](https://developers.openai.com/api/docs/guides/latest-model) 不支持 Pro 模式和 Ultrafast。[持久推理测试版](https://developers.openai.com/api/docs/guides/persistent-reasoning) 需 Responses、托管时钟工具、24 小时截止参数且不设固定 effort。0.2.1 的本地时间函数与十分钟任务机制无法承担这项能力。

### 工具、流式和文件

- [函数调用](https://developers.openai.com/api/docs/guides/function-calling)要求按原顺序保留本轮输出中的推理项及函数项，将结果按 `call_id` 关联为 `function_call_output`。0.2.1 的 `ResponsesAdapter` 使用 `store=false`，`ResponsesDecoder` 在本轮回放加密推理项。[无状态模式](https://developers.openai.com/api/docs/guides/reasoning)现已默认返回加密内容，显式指定 `include` 仍受兼容支持。其他厂商使用相近路径时不应凭路径自动套用这个字段。
- [流式完成判据](https://developers.openai.com/api/docs/guides/streaming-responses)是 `response.completed`，单个文本片段完成不能触发设备动作。遇到 incomplete、failed、error 或提前断流，保留已显示的文字并标明失败。0.2.1 已检查总体终态，尚未完整消费托管工具事件和费用明细。
- [PDF 文件输入](https://developers.openai.com/api/docs/guides/file-inputs)可同时消耗页面图像和提取文字的输入额度，需要支持视觉的型号。官方单文件小于 50 MB、合计不超过 50 MB。0.2.1 应用内 PDF 上限 4 MiB，OpenAI 模板的 PDF 入口只在 Responses 下展示。语音转写、语音合成和实时会话有独立接口，不能用聊天成功代替验收。
- [限流](https://developers.openai.com/api/docs/guides/rate-limits)同时涉及组织、项目、模型、请求频率和 Token 数。发生 429 时要区分余额、配额、瞬时速率。优先检查错误代码及响应头。涉及写文件和设备动作的任务不应自动重新触发。

## Anthropic Claude

### 连接与账户作用域

- 使用 `https://api.anthropic.com/v1`，原生 `POST /messages`。按 [API 概览](https://platform.claude.com/docs/en/api/overview)发送 `anthropic-version: 2026-10-21`、JSON 内容类型以及一种凭证。Developer API Key 可用 Bearer 或旧版 `x-api-key`，0.2.1 用后者。组织级密钥须再提供 `anthropic-workspace-id`，可用高级设置里的自定义请求头。不要同时发送两份凭证。
- [开发者密钥](https://platform.claude.com/docs/en/manage-claude/api-keys)区分个人工具和服务账户。先确认密钥是否过期、工作区是否正确。Admin API Key 管理组织，不能当聊天模型密钥。
- [版本迁移](https://platform.claude.com/docs/en/api/migration-2026-10-21)明确拒绝 `temperature`、`top_p`、`top_k`，即使值等于默认值也会报错。直接的文档块放在 user 消息中，不给 user 文本附加非空 citations。0.2.1 已拒绝上述三个采样字段。

### 模型发现与思考

[GET /models](https://platform.claude.com/docs/en/api/models/list) 通过 `has_more` 和 `last_id` 翻页，下一页使用 `after_id`。读取 `max_input_tokens`、`max_tokens` 和 `lifecycle`。active 可用于新接入，deprecated 通常仅存量组织可用，retired 不应再发推理请求。对照[下线表](https://platform.claude.com/docs/en/about-claude/model-deprecations)，例如 Opus 4.5 目前已有弃用标识。0.2.1 解析状态和上下限，并读取 `capabilities` 中的 `image_input`、`pdf_input` 和 `effort`。模型的 `thinking.types` 子项还需要动态解析。本地仅对核实过的型号检查模式，空值按未知处理。

[思考模式表](https://platform.claude.com/docs/en/build-with-claude/thinking)和[推理档位](https://platform.claude.com/docs/en/build-with-claude/effort)定义了两组不同的设置。0.2.1 在 `output_config.effort` 下写推理强度。以下四款均支持 `low / medium / high / xhigh / max`，不填 `thinking` 时使用自适应思考。

| 官方型号 | 默认 effort | 可选 `thinking.type` |
| --- | --- | --- |
| `claude-opus-5-5` | medium | adaptive |
| `claude-sonnet-5-5` | high | adaptive，最高 high 时另可用 between_tools |
| `claude-haiku-5-5` | medium | adaptive，最高 high 时另可用 disabled |
| `claude-fable-5-2` | high | adaptive |

这几款不能使用旧式 `enabled + budget_tokens`。Sonnet 5.5 的 between_tools 只停用回答前的思考。[手动思考](https://platform.claude.com/docs/en/build-with-claude/extended-thinking)仅用于仍支持该模式的型号，如 Opus 和 Sonnet 4.6。其 `budget_tokens` 至少为 1024，普通模式要小于 `max_tokens`，交错思考有例外。客户端校验最低预算与模式，未按请求头推断交错思考或强行设定统一上限。0.2.1 没填上限时固定传 `max_tokens=4096`，包含思考与可见输出，复杂任务可能提前截断。建议按模型上限和用户预算提供选项。

### 工具、流式、文件与限制

- [工具回传](https://platform.claude.com/docs/en/agents-and-tools/tool-use/handle-tool-calls)要求先原样放回 assistant 内容块，再紧接一条 user 消息，把同批 `tool_result` 排在最前面，逐项对齐 `tool_use_id`。工具错误可用 `is_error` 标识。当前应用支持普通客户端工具，不支持异步结果、托管工具续跑和程序化工具调用。
- [流式消息](https://platform.claude.com/docs/en/build-with-claude/streaming)按块编号拼完整 `input_json_delta`。收到 `signature_delta` 后保留原签名，即使思考文本为空也需处理。等待完整停止事件，再根据停止原因决定是否执行。0.2.1 已实现本轮签名回放。
- [PDF](https://platform.claude.com/docs/en/build-with-claude/pdf-support) 可用 base64 文档块。第一方 Messages 整个请求限 128 MB，PDF 页数合计最多 600 页，上下文不足 100 万 Token 时最多 100 页。上下文可能先耗尽。0.2.1 另有本地 4 MiB 限制。可以通过 `/v1/messages/count_tokens` 预估复杂文件成本，目前未接入。
- [限流规则](https://platform.claude.com/docs/en/api/rate-limits)按组织及工作区核对每分钟请求、输入和输出 Token 等指标。对 429 尊重 retry-after。拒绝、限流、达到输出上限、服务繁忙和权限不足需要不同处理。

## Google Gemini Developer API

### 认证和模型

- [AI Studio 密钥](https://aistudio.google.com/docs/api-key)关联 Google Cloud 项目。官方从 2026 年 5 月 28 日起默认创建授权型密钥，无限制的旧标准密钥会被拒绝。不能按固定前缀猜测当前密钥的可用性。核实限制条件是否匹配目标项目和 API。Vertex AI 另有认证方式和入口。
- [原生列表](https://aistudio.google.com/api-reference/models/list-models)走 `GET https://generativelanguage.googleapis.com/v1beta/models`，应用通过 `x-goog-api-key` 鉴权。翻页使用 `pageSize`、`pageToken`、`nextPageToken`，去掉模型名开头的 `models/`。优先读取可用方法和输入输出上限，仅能向量化或生成专用媒体的型号不应自动加入通用对话。
- 推理走 [OpenAI 兼容层](https://aistudio.google.com/docs/openai)的 `POST https://generativelanguage.googleapis.com/v1beta/openai/chat/completions`，使用 Bearer。列表与推理路径不同。不要把原生 Interactions API 或 generateContent 的请求结构直接发到 Chat 地址。
- [型号变更表](https://aistudio.google.com/docs/deprecations)显示 `gemini-4-argon` 已弃用，预计从 2026 年 12 月 15 日起 API 会自动路由到 `gemini-4-carbon`。旧 `gemini-3.7-flash` 会自动路由到 `gemini-3.8-flash`。`gemini-3-pro-preview` 和 `gemini-3.1-flash-lite-preview` 已下线。应用保留原配置，调用下线型号前提示手动确认替代型号、价格与权限。服务端自动路由的旧型号可能改变行为或价格。

### 推理及签名

| 适用型号 | 兼容层 `reasoning_effort` |
| --- | --- |
| Gemini 4 Carbon、Argon | minimal、low、medium、high。minimal 映射至原生 low。 |
| Gemini 4 Neon、Hydrogen | 同上，另支持 xhigh。 |
| Gemini 3 Flash、3.1 Flash-Lite、3.5 Flash-Lite、3.6 Flash | minimal、low、medium、high |
| [Gemini 3.8 Flash](https://aistudio.google.com/docs/models/gemini-3.8-flash) | 只提供 low、medium、high。型号文档明确提示 minimal 会报错，兼容页未列该型号的特殊映射。3.7 Flash 已重定向至本型号。 |

Gemini 3 和 4 不能使用 none 关闭思考。不要在 `reasoning_effort` 外又通过 `extra_body.google.thinking_config` 指定 `thinking_level` 或 `thinking_budget`。如果只需平台默认，所有深度字段都留空。[原生思考档](https://aistudio.google.com/docs/thinking?generate-content=true#thinking-levels)与兼容别名分开校验。例如 Gemini 4 的 `reasoning_effort=minimal` 会映射到 `low`，但原生 `thinking_level` 不接受 `minimal`。传入旧预算参数和原生档位会触发 400。

- [函数签名](https://aistudio.google.com/docs/thought-signatures?generate-content=true#openai)需要按原位置回传。同批并行函数通常只有第一项带签名，连续多步要保留之前每步的签名。0.2.1 的 `ChatDecoder` 回传 `tool_calls[].extra_content.google.thought_signature`。已阅示例主要用原生结构说明语义，具体兼容层流式签名位置和拆分方式还需真实回包验证。
- [兼容层示例](https://aistudio.google.com/docs/openai)覆盖流式 Chat、函数和 base64 图片。当前模板不提供原生 PDF 文件、Live、图像输出和 Google Search 结果处理。服务商原生功能不一定通过兼容层提供。
- [配额](https://aistudio.google.com/docs/rate-limits)按项目共享。换同一项目的 Key 不会重置速率限制。除每分钟请求、每分钟 Token 和每日请求外，付费层还需检查滚动消费限制及[项目结算](https://aistudio.google.com/docs/billing)。

## 移动端密钥与验收顺序

现有 `ProfileVault` 使用 Android Keystore 加密个人输入的配置。加密保护落盘内容，运行时直连仍需使用密钥。[OpenAI 密钥安全建议](https://help.openai.com/en/articles/5112595-best-practices-for-api-key-safety)明确反对在移动客户端部署长期密钥。[Google 密钥指南](https://aistudio.google.com/docs/api-key)同样要求生产环境避免暴露客户端密钥。[Anthropic 认证方案](https://platform.claude.com/docs/en/manage-claude/authentication)将个人开发工具、服务端身份和 Apple App Attest 分开。Android 个人直连预览不能据此宣称已达到生产托管要求。

面向公众分发时应另设计服务端鉴权、用户级限额和凭证撤销。不能把开发者共用密钥装入 APK，也不能把个人密钥静默迁到新的服务器。第三方订阅若禁止中转，不能套用服务端代理方案。

1. 对每个密钥先核实服务商、目标组织或项目、账单关系和可见模型，不显示凭证原文。
2. 只用短文本测普通和流式两条路径。检查中断和 429，不自动重发可能计费的请求。
3. 用无副作用的计算工具测单次、并行、两轮串行。验证调用编号、签名或推理项回放，不能把工具未回传的结果写成已完成。
4. 用无隐私图片和小型 PDF 分别核对该模板实际开放的功能，留意模型上限与本地上限的较小者。
5. 对照用量页与账单，分别记录模型返回、计量、抵扣和现金扣费。未完成这一步前不应承诺客户具备套餐权益或零额外费用。
