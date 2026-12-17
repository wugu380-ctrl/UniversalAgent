# 千问与百炼、火山方舟、Kimi、MiniMax 接入核对

2026-12-13（中国时间）查阅各家公开文档。工程差距以 Universal Agent 0.2.0 的代码为基线，后续版本是否修复应以测试记录为准。本次没有使用用户密钥，没有发起推理、查余额或验证套餐扣费。

## 怎样读下面的地址

- 表中与行内写的是发 HTTP 请求时的前缀。OpenAI 兼容 Chat 在前缀后加 `/chat/completions`，Responses 加 `/responses`，通常使用 `Authorization: Bearer <KEY>`。支持 Chat 的模型未必支持 Responses。
- Messages 列**已经含 `/v1`**，应用只需追加 `/messages`。使用自动追加 `/v1/messages` 的 Anthropic SDK 时应删掉末尾 `/v1`。建议发送 `Content-Type: application/json`、`anthropic-version: 2023-06-01` 和各节指定的单一鉴权头。依据官方 SDK 配置推导的头与原始 HTTP 示例分开说明。
- 区分四个结果。地址和凭证能通过验证、账户可以调用某模型、订阅覆盖这次调用、条款允许这款客户端及本次用途，各需单独确认。以下资料没有给 Universal Agent 这个安卓客户端逐名授权。套餐不得冒充厂商列举的客户端。明确不允许的用途应使用另行配置的按量账户，任何 401、403、404、429 都不能触发跨域、跨套餐或按量回退。
- 表内不同地区应分别保存配置。调整协议只在内置官方地址之间映射。用户自填反向代理、网关和专属业务空间时，保留其明确选择的域名，切勿把该凭证发往推测出的其他主机。
- 对手机智能体，语音转写、截图发往视觉模型、生成图片或视频是独立能力。仅当用户明确选择且该模型、协议、套餐同时允许时才发送。流式显示的摘要和下一轮协议要求回传的原始字段应分别处理，签名、密文和凭证均不应进入日志或聊天正文。

## 1. 千问 AI 平台和阿里云百炼

### 地址和身份

| 入口 | OpenAI 前缀 | Messages 前缀 |
|---|---|---|
| 千问按量 | `https://maas.qianwenaiapi.com/compatible-mode/v1` | `https://maas.qianwenaiapi.com/apps/anthropic/v1` |
| 千问 Token Plan 个人或团队席位 | `https://token-plan.maas.qianwenaiapi.com/compatible-mode/v1` | `https://token-plan.maas.qianwenaiapi.com/apps/anthropic/v1` |
| 百炼按量，北京共享域名 | `https://dashscope.aliyuncs.com/compatible-mode/v1` | `https://dashscope.aliyuncs.com/apps/anthropic/v1` |
| 百炼 Token Plan，北京 | `https://token-plan.cn-beijing.maas.aliyuncs.com/compatible-mode/v1` | `https://token-plan.cn-beijing.maas.aliyuncs.com/apps/anthropic/v1` |
| 百炼 Coding Plan，北京 | `https://coding.dashscope.aliyuncs.com/v1` | `https://coding.dashscope.aliyuncs.com/apps/anthropic/v1` |
| 百炼 Token Plan，新加坡 | `https://token-plan.ap-southeast-1.maas.aliyuncs.com/compatible-mode/v1` | `https://token-plan.ap-southeast-1.maas.aliyuncs.com/apps/anthropic/v1` |
| 百炼 Coding Plan，新加坡 | `https://coding-intl.dashscope.aliyuncs.com/v1` | `https://coding-intl.dashscope.aliyuncs.com/apps/anthropic/v1` |

千问按量新密钥以 `sk-ws-` 开头，早期有 `sk-`。Token Plan 专属密钥以 `sk-sp-` 开头，百炼旧 Coding Plan 也使用这个前缀。仅看前缀无法判断入口。千问 Messages 支持 `x-api-key` 或 Bearer，二选一。千问明确说 Anthropic 端没有模型列表，跳过该端 `/models` 探测。[千问第三方工具](https://platform.qianwenai.com/docs/developer-guides/clients-and-developer-tools/other-tools.md) · [密钥](https://platform.qianwenai.com/docs/api-reference/preparation/api-key.md) · [Messages](https://platform.qianwenai.com/docs/api-reference/chat/anthropic.md)

百炼按量的其他共享主机有新加坡 `dashscope-intl.aliyuncs.com`、弗吉尼亚 `dashscope-us.aliyuncs.com`、香港 `cn-hongkong.dashscope.aliyuncs.com`，路径与北京共享域名相同。生产可选控制台给出的业务空间专属地址，格式为 `{WorkspaceId}.{region}.maas.aliyuncs.com`，只能搭配该空间的密钥。区域标识有北京 `cn-beijing`、新加坡 `ap-southeast-1`、东京 `ap-northeast-1`、法兰克福 `eu-central-1`、弗吉尼亚 `us-east-1`、香港 `cn-hongkong`。试用主机 `trial.{region}.maas.aliyuncs.com` 只列出北京、新加坡、香港，限额较低。百炼原生 DashScope 使用 `/api/v1`，不能拼上 OpenAI 路由。上述表格不保证百炼所有套餐均开放 Responses。[阿里云中国站地址总览](https://help.aliyun.com/zh/model-studio/base-url) · [国际站地址总览](https://www.alibabacloud.com/help/en/model-studio/base-url)

### 套餐选择会改变哪些行为

- 千问个人和团队密钥、额度独立。个人可在本人多台设备配置用作交互式编程或智能体工具。支持用户触发的 Skill 场景，排除脚本批处理、自建应用后端、自动化工作流和直接用 API 测试工具调用。个人输入输出有服务优化授权，团队数据规则不同，发送截图前尤其要提示用户。抵扣当月 Credits 后再用加油包，耗尽时应显示额度问题。[使用权限与数据规则](https://platform.qianwenai.com/docs/token-plan/token-plan-permissions-and-usage.md) · [额度与消耗](https://platform.qianwenai.com/docs/token-plan/token-plan-usage-quota.md)
- 千问个人文本目录含 `auto`、`qwen4-max`、`qwen3.8-max`、`qwen3.8-flash`、`deepseek-v4.1-flash`、`glm-5.4` 等 15 项。团队还列出 `qwen3.6-plus`、`kimi-k3.1-pro`、`kimi-k2.7-code`、`kimi-k2.6`、`kimi-k2.5`、`glm-5.1`、`glm-5`、`MiniMax-M2.5`。保留大小写。`qwen4-max-preview` 于 11 月 25 日下线，旧请求实际路由至 `qwen4-max` 并按正式价计算。`auto` 不传 `tool_choice`、`thinking_budget` 或 `thinking.budget_tokens`。[个人版目录](https://platform.qianwenai.com/docs/token-plan/personal/token-plan-personal-overview.md) · [团队版目录](https://platform.qianwenai.com/docs/token-plan/team/token-plan-team-overview.md)
- 千问个人 Standard、Pro 附赠的 Harness 工具权益使用按量密钥，有独立免费额及后付费折扣。不要为消耗该权益自动借用按量密钥。套餐的图片生成、视频、语音和实时会话须按能力走对应原生地址，不能全发给 Chat。[Harness 权益](https://platform.qianwenai.com/docs/token-plan/personal/token-plan-harness-benefits.md) · [多模态接口总览](https://platform.qianwenai.com/docs/token-plan/best-practices/integration-overview.md)
- 百炼也分别维护 [Token Plan](https://help.aliyun.com/zh/model-studio/token-plan-overview) 和 [旧 Coding Plan](https://help.aliyun.com/zh/model-studio/coding-plan)。旧 Coding Plan Lite 已在 2026 年 3 月停止新购，4 月停止续费和升级。旧套餐模型示例有 `qwen3.7-plus`，不要直接复制千问团队模型目录。两类计划均限定交互工具，选错按量密钥及其匹配地址可能产生额外账单。

### 推理和工具

1. [Chat 参数表](https://platform.qianwenai.com/docs/api-reference/chat/openai-chat.md) 中 `qwen4-max` 可用 `low/high/xhigh`，`qwen3.8-max` 和 `qwen3.8-flash` 可用 `low/medium/xhigh`。两组均把 `minimal` 映射到 `low`、`max` 映射到 `xhigh`。前一组将 `medium` 映射至默认的 `high`，后一组将 `high` 映射至默认的 `xhigh`。可切换模型能用 `none` 关闭，纯思考模型另行处理。`qwen4-max`、`qwen4-35b-a3b`、Qwen3.8 系列、`qwen3.6-flash` 不应同时发送 `reasoning_effort` 与 `thinking_budget`。`max_tokens` 在 `qwen4-max`、`glm-5.3` 包含思考开销，过小可能没有最终正文。
2. [思考模式](https://platform.qianwenai.com/docs/developer-guides/text-generation/thinking.md) 与 [函数调用](https://platform.qianwenai.com/docs/developer-guides/tool-calling/function-calling.md) 要求区分模型。对开启 `preserve_thinking` 的模型，保留完整 assistant 历史。流式分别聚合同一轮 `reasoning_content`、文本与各索引的 `tool_calls`，再用相应 `tool_call_id` 回填工具结果。Qwen 家族不要统一强制 `required`，思考开启时优先省略工具选择或用 `auto`。
3. [Responses 参考](https://platform.qianwenai.com/docs/api-reference/chat/openai-responses.md) 的新路径是 `/compatible-mode/v1/responses`。使用 `reasoning.effort` 和 `max_output_tokens`，先检查模型清单。默认 `store:true`，需要本地回放时显式传 `false`，此时不能依赖 `previous_response_id`。图片、视频理解及文件输入范围按协议和具体模型确认。

**0.2.0 差距**　`QWEN` 与 `QWEN_PLAN` 已提供 Chat、Responses，未提供 Messages 或独立的百炼旧入口。`CatalogDefaults.kt` 个人文本列表与此次查询相符，团队需另列。千问 OpenAI 侧在本次查阅的资料中未找到覆盖各套餐的统一模型发现承诺。离线候选与账号实得列表应分开显示。

## 2. 火山方舟与豆包

### 个人和企业凭证

以下是中国北京站，主机固定为 `https://ark.cn-beijing.volces.com`。OpenAI 和 Messages 均可选 Bearer。方舟官方给出按量的 [鉴权方式](https://docs.volcengine.com/docs/ark/base-url-and-authentication?lang=zh)、[Chat](https://docs.volcengine.com/docs/ark/chat-api?lang=zh)、[Responses](https://docs.volcengine.com/docs/ark/create-model-responses-api?lang=zh) 和 [Messages](https://docs.volcengine.com/docs/ark/messages-api?lang=zh)。套餐 Messages 头根据 [Agent Plan 配置](https://docs.volcengine.com/docs/ark/agent-plan-personal-claude-code?lang=zh) 和 [Coding Plan 配置](https://docs.volcengine.com/docs/ark/coding-plan-personal-ai-claude-code?lang=zh) 的 `ANTHROPIC_AUTH_TOKEN` 选择。

| 入口 | OpenAI 前缀路径 | Messages 前缀路径 | 密钥来源 |
|---|---|---|---|
| 按量 | `/api/v3` | `/api/compatible/v1` | 方舟平台 API Key |
| [Agent Plan 个人](https://docs.volcengine.com/docs/ark/agent-plan-personal-other-tools?lang=zh) | `/api/plan/v3` | `/api/plan/v1` | 套餐专属 Key |
| [Agent Plan 企业](https://docs.volcengine.com/docs/ark/agent-plan-enterprise-other-tools?lang=zh) | `/api/plan/v3` | `/api/plan/v1` | 企业本人席位专属 Key |
| [Coding Plan 个人](https://docs.volcengine.com/docs/ark/coding-plan-personal-ai-other-tools?lang=zh) | `/api/coding/v3` | `/api/coding/v1` | 方舟平台 API Key，靠专属路径区分账单 |
| [Coding Plan 企业](https://docs.volcengine.com/docs/ark/coding-plan-enterprise-ai-codex?lang=zh) | `/api/coding/v3` | `/api/coding/v1` | 企业套餐专属 Key |

**避免误扣费**　个人 Coding Plan 换成 `/api/v3` 仍可能鉴权成功并产生按量账单。即使调用路径正确，用户若在控制台启用了 [Agent Plan 超额后付费](https://docs.volcengine.com/docs/ark/agent-plan-personal-over-quota-postpaid-rules?lang=zh)，额度用尽后，部分模型或 Harness 也会自动生成后付费账单。Auto 模式不支持该项超额使用。客户端无法从 HTTP 成功状态判断用了哪种额度。

- [个人 Agent Plan](https://docs.volcengine.com/docs/ark/agent-plan-personal-plan-overview?lang=zh) 用 AFP 抵扣。文本、向量化限 AI 工具使用，不能作为任意应用的通用 API。文本关注 5 小时、周、月限额及 TPM。图像、视频、语音和 Harness 另有日、月限制。Small、Medium 不含视频生成。
- [个人 Coding Plan](https://docs.volcengine.com/docs/ark/coding-plan-personal-plan-overview?lang=zh) 限受支持的 AI 编程、智能体工具，按调用规则折算，受 5 小时、周、月窗口约束。一次用户任务可以触发多次模型请求。两种套餐都有 Responses 配置依据，见 [Agent Plan 的 Codex 示例](https://docs.volcengine.com/docs/ark/agent-plan-personal-codex?lang=zh) 和 [Coding Plan 的 Codex 示例](https://docs.volcengine.com/docs/ark/coding-plan-personal-ai-codex?lang=zh)。

### 模型目录和回放

- 按量的 [GET /api/v3/models](https://docs.volcengine.com/docs/ark/models-api?lang=zh) 以 Bearer 获取。保留 `id`、`status`、`domain`、`api_supported`、`modalities.input_modalities`、`features.tools.function_calling`、`effort.supported_levels`、`token_limits`。过滤非生成类，提示 `Retiring`，不把可列出解释为已开通。推理可用如 `doubao-seed-2-1-pro-260915` 或控制台接入点 ID。
- 两类个人套餐接入示例均包含 `doubao-seed-evolving`、`doubao-seed-2.1-pro`、`doubao-seed-2.1-lite`、`doubao-seed-2.0-mini`、`deepseek-v4.1-flash`、`deepseek-v4.1-flash-economy`、`deepseek-v4-flash`、`deepseek-v4-pro`、`glm-5.3`（别名 `glm-latest`）、`glm-5.4`、`glm-5.3-flash`、`kimi-k3.1-pro`、`kimi-k2.8-preview`。`ark-code-latest` 跟随控制台选择，不能保证视觉、工具和思考能力固定。Agent Plan 另列 `minimax-m4`。见 [Agent Plan 的 Pi 示例](https://docs.volcengine.com/docs/ark/agent-plan-personal-pi?lang=zh) 和 [Coding Plan 通用接入](https://docs.volcengine.com/docs/ark/coding-plan-personal-ai-other-tools?lang=zh)。
- [ListArkAgentPlanModel](https://docs.volcengine.com/docs/ark/list-ark-agent-plan-model-api?lang=zh) 和 [ListArkCodingPlanModel](https://docs.volcengine.com/docs/ark/list-ark-coding-plan-model-api?lang=zh) 是控制面接口，走 `ark.cn-beijing.volcengineapi.com` 的 Action 签名请求，要求 Access Key。不能用推理 Key 直接替代，也不建议为发现模型向手机引入云主账号访问密钥。缺少套餐专属 GET 列表证据时使用离线目录及手动 ID。
- [官方 Agent 调用规范](https://docs.volcengine.com/docs/ark/agent-model-invocation-practice?lang=zh) 要求对支持密文的模型完整回放。Chat 中 `delta.encrypted_content` 可能单独成帧且没有正文，应拼入 assistant 的 `encrypted_content`，仅回填 `reasoning_content` 摘要会丢失信息。Responses 按输出项 ID 合并 `response.output_item.added`、`done` 和 `response.completed` 中的密文，回填完整 reasoning、function_call、function_call_output。Messages 将 `signature_delta` 按块索引拼接，完整保留 thinking 块及其签名，维持在 tool_use 之前。不能跨模型、跨协议复用签名。
- Chat 的 `reasoning_effort`、Responses 的 `reasoning.effort`、Messages 的 `output_config.effort` 要按模型支持档位填写。使用 `store:false` 时按原序保留同一用户任务中的中间项。改用 `store:true` 和 `previous_response_id` 会引入服务端存储，应告知用户。不要无条件套用示例中的超长输出或超时时间。

**0.2.0 差距**　`ARK` 提供 Chat、Responses，`ARK_AGENT` 与 `ARK_CODING` 只提供 Chat。目录缺少部分经济版模型，模型解析没有完整使用 `api_supported`。`net/Decoder.kt` 对 Chat 的摘要已有处理，独立密文帧和无正文工具轮需要测试。

## 3. 月之暗面 Kimi

| 入口 | OpenAI 前缀 | Messages 前缀 | Messages 鉴权 |
|---|---|---|---|
| 开放平台国内 | `https://api.moonshot.cn/v1` | `https://api.moonshot.cn/anthropic/v1` | Bearer |
| 开放平台国际 | `https://api.moonshot.ai/v1` | `https://api.moonshot.ai/anthropic/v1` | [Bearer](https://platform.kimi.ai/docs/api/messages.md) |
| Kimi Code 国内 | `https://api.kimi.com/coding/v1` | `https://api.kimi.com/coding/v1` | 建议 `x-api-key` |
| Kimi Code 国际 | `https://api.kimi.ai/coding/v1` | `https://api.kimi.ai/coding/v1` | 建议 `x-api-key` |

开放平台和 Kimi Code 独立配置，国内、国际各从对应站点取得凭证。Code 支持 Chat、Responses 和 Messages，官方推荐优先 Responses。Code 的 Messages 鉴权依据 Claude Code 示例设置 `ANTHROPIC_API_KEY`，不能由此推断开放平台也用同一头。[国内开放平台](https://platform.kimi.com/docs/api/chat.md) · [国际开放平台](https://platform.kimi.ai/docs/api/chat.md) · [Kimi Code 三协议](https://www.kimi.com/code/docs/) · [Claude Code 接入](https://www.kimi.com/code/docs/third-party-tools/claude-code.html)

### 按量 API

- [模型列表](https://platform.kimi.com/docs/api/list-models.md) 通过 GET `/v1/models` 读取 `context_length`、`supports_image_in`、`supports_video_in`、`supports_reasoning`。此文档未保证 Code 订阅域名有同样的模型列表。
- [Chat](https://platform.kimi.com/docs/api/chat.md) 优先 `max_completion_tokens`。`stream_options.include_usage=true` 时，末尾可能只有用量且 `choices` 为空。图片、视频分别走 `image_url`、`video_url`。按 [思考指南](https://platform.kimi.com/docs/guide/use-thinking-models.md)，`kimi-k3.1-pro` 和 `kimi-k3` 保留思考，不传 `thinking`，`reasoning_effort` 可用 `low/high/max`。保留工具轮和后续用户轮的完整 assistant，含返回的 `reasoning_content`。
- [Responses](https://platform.kimi.com/docs/api/responses.md) 和 [Messages](https://platform.kimi.com/docs/api/messages.md) 当前均列出 `kimi-k3.1-pro`、`kimi-k3.1-pro-highspeed`、`kimi-k3`。前者用 `reasoning.effort`，`include` 只列出网络搜索结果和来源，勿注入 `reasoning.encrypted_content`。即使 `encrypted_content` 为空，仍要回填 reasoning 摘要和工具调用项，将 `function_call_output.call_id` 对应到原调用。`input_image` 采用数据 URL。后者用 `output_config.effort`，原样回填 thinking 块及签名、tool_use、tool_result。

### Code 订阅

- [模型及权限](https://www.kimi.com/code/docs/kimi-code/models.html) 使用无 `kimi-` 前缀的 `k3.1-pro`（Moderato / Plus 及以上）、`k3.1-pro-highspeed`（Allegretto / Pro 及以上，额度消耗约翻倍）。`kimi-for-coding` 指向 K2.8 Preview，`kimi-for-coding-highspeed` 对应 K2.7 Code Highspeed。模型 ID 写错可能静默转到 K2.8 Preview 非思考版本，须显示实际返回的模型名。
- 官方预告 **2026-12-18 20:00（UTC+8）** 下线 Code 的 `k3`、`k3-256k`，范围不含按量 `kimi-k3`。K3.1 Pro 禁止关闭思考。Code 首页与模型页的默认档位说明有差异，未选择时可不发档位，明确选择时只用该版本列出的值。
- [会员规则](https://www.kimi.com/code/docs/kimi-code/membership.html) 中新会员保留滚动 5 小时限制，取消周额度，Go 档无编程额度。老会员还有 7 天额度。开启加油包时，触限后可继续扣包内余额。[社区规范](https://www.kimi.com/help/kimi-code/community-guidelines) 限个人交互，排除脚本批量、共享转售、伪造客户端身份。普通手机后台任务不能据此获得 Code 套餐授权。

**0.2.0 差距**　`KIMI` 只有 Chat，`KIMI_CODE` 有 Chat 和 Responses。订阅默认列表已避开即将下线的两个 ID。`net/Adapters.kt` 为无状态 Responses 工具请求自动追加加密字段会与开放平台冲突，`net/Decoder.kt` 只在有密文时回放 reasoning 会漏掉 Kimi 的摘要。

## 4. MiniMax

### 同地址的两种计费方式

中国站按量密钥和 M Plan 订阅密钥共享 `https://api.minimax.cn/v1` 与 `https://api.minimax.cn/anthropic/v1` 两个前缀。国际站分别为 `https://api.minimax.io/v1` 与 `https://api.minimax.io/anthropic/v1`。Messages 可选 Bearer，按量 HTTP 示例直接给出该头，订阅示例使用 `ANTHROPIC_AUTH_TOKEN`。即使 URL 完全一致，也要区分订阅和按量凭证。[中国站工具设置](https://platform.minimax.cn/docs/m-plan/other-tools.md) · [国际站工具设置](https://platform.minimax.io/docs/m-plan/other-tools.md) · [Messages HTTP 示例](https://platform.minimax.cn/docs/api-reference/text-anthropic-api.md)

- [M Plan 概览](https://platform.minimax.cn/docs/m-plan/intro.md) 和 [FAQ](https://platform.minimax.cn/docs/m-plan/faq.md) 面向个人交互使用，生产环境宜使用按量。Go、Explore、Build、Scale 都列出 M4、M3.1 Flash、DeepSeek V4.1 Flash。前两项兼容 ID 为 `MiniMax-M4`、`MiniMax-M3.1-Flash`。本次未在通用第三方配置中核实 DeepSeek 的准确模型 ID，避免猜测。Go 不含 H3 视频生成。
- 全部模型共享周额度，Scale 只看周额度。其余三档的 M4、DeepSeek V4.1 Flash、图片和视频只用周额度，其他模型还受 5 小时窗口约束。达到上限后默认可扣已购积分包，用户可在设置关闭。GET `https://api.minimax.cn/backend/account/token_plan/remains_percent` 使用订阅 Bearer，只在用户查看时请求。`current_interval_used_percent` 表示**已用**百分比，窗口状态 `3` 表示无该项限制，时间戳按毫秒处理。[用量规则与查询](https://platform.minimax.cn/docs/m-plan/usage-rules.md)
- [老用户安排](https://platform.minimax.cn/docs/m-plan/token-plan-notice.md) 明确 Token Plan 已停售。存量自动续订用户可按原权益续期，转 M Plan 后不能退回原套餐，部分历史优惠会失效。界面应保留旧用户身份，切勿代为升级或照搬 M Plan 限额。

### 协议和实际可用模型

| 能力 | 官方行为与接入选择 |
|---|---|
| 发现模型 | [OpenAI 列表](https://platform.minimax.cn/docs/api-reference/models/openai/list-models.md) 走 GET `/v1/models` 和 Bearer。[Anthropic 列表](https://platform.minimax.cn/docs/api-reference/models/anthropic/list-models.md) 走 GET `/anthropic/v1/models` 和 `x-api-key`。两份列表文档未保证每种订阅密钥能读取全部目录。 |
| [Chat](https://platform.minimax.cn/docs/api-reference/text-openai-api.md) | M4、M3.1 Flash 始终思考，`reasoning_split:true`，`reasoning_effort` 为 `low/medium/high/xhigh/max`，默认 `max`。不要传 `none` 或 `thinking.type:disabled`。M3 默认开启，允许关闭，调档无效。温度固定为 1。优先 `max_completion_tokens`，为思考预留输出。多轮函数调用带回完整 assistant、`reasoning_content` 和 `tool_calls`。 |
| [Responses](https://platform.minimax.cn/docs/api-reference/responses-create.md) | M4、M3.1 Flash、M3 和 `MiniMax-Internal-Model` 有记录。`reasoning.effort` 按版本选取。M3 默认关，非 `none` 只表示启用。`tool_choice` 仅用 `auto`。`store` 和 `previous_response_id` 即使传入也被忽略，响应固定为 `false`、`null`。按原顺序回填输出项，内部模型的推理密文应保留。[M Plan 的 Codex 示例](https://platform.minimax.cn/docs/m-plan/codex.md) 证实 M4 使用 Responses，不能据此外推所有按量模型都包含在套餐。 |
| [Messages](https://platform.minimax.cn/docs/api-reference/text-anthropic-api.md) | `output_config.effort` 控制强度。M3 默认关，可用 `thinking.type:adaptive` 开启。M4、M3.1 Flash 与内部模型不能关闭。工具选择仅 `auto`。内部模型回传带签名的 thinking 块，须保留签名。可用 `/anthropic/v1/messages/count_tokens` 估算输入。 |

流式 Chat 将推理字段和正文分开累加，避免在回答中二次展示思考内容。原生多模态 Chat 的 `image_url`、`video_url` 支持按模型设置 `detail`、`max_long_side_pixel`。视频 `fps` 默认 2，区间 0.2 至 5。图片理解、视频理解所需输入预算与生成视频的订阅权益分别判断。

**0.2.0 差距**　`MINIMAX` 和 `MINIMAX_PLAN` 只提供 Chat，已经正确发送 `reasoning_split:true` 和 `max_completion_tokens`。需要区分三种协议下 M3 的默认值，在 M4 等强制思考模型上过滤关闭选项，并区分按量、老 Token、M Plan 三种权益。

## 可复现的验收办法

回归应先用本地 HTTP 桩和脱敏固定响应，无需用订阅密钥进行批量测试。0.2.0 的 `Access.kt`、`CatalogDefaults.kt` 负责入口与候选，`net/ModelCatalog.kt` 解析列表，`net/Adapters.kt` 构造请求，`net/Decoder.kt` 合并回复，`runtime/Agent.kt` 处理工具轮和跨轮历史。后者的简单文本历史无法替代厂商要求的完整结构。

| 用例 | 通过条件 |
|---|---|
| 地址和凭证隔离 | 每个入口分别断言完整路径、唯一鉴权头及无重复 `/v1`。切换地区、计费或自定义域名后，旧凭证不随地址自动迁移。 |
| 费用与发现 | 模拟列表 404、鉴权 401、无权限 403、限流 429。区分「列表不可用」「密钥无效」「权限或额度不足」「稍后重试」。不自动换成按量，不隐式触发第二次推理。 |
| 模型差异 | 验证千问 auto、不支持双思考参数的模型、Kimi 强制思考和错误 ID、MiniMax M3 与 M4 不同协议的默认值。校验未知能力是否仍保持未知。 |
| 流式和多轮 | 同一任务连续两次并行工具轮，再发一次用户追问。覆盖方舟仅含密文的帧、Messages 签名分片、Kimi 仅摘要的 reasoning、流尾空 choices 和用量。比对回放顺序、ID、工具实参及调用次数。 |
| 手机输入 | 文本模型不发送截图，视觉模型只发送用户选中的内容。切换模型后重新检查历史媒体兼容性，禁止把签名或密文复制到另一家。 |
| 真实验收边界 | 如具备合规交互工具和测试账户，分别记录模型实际返回名、账单抵扣来源、工具往返、首字及结束事件。生产授权、延迟、流式稳定性和实际扣费需要单独验证。 |
