# DeepSeek 与小米 MiMo

2026 年 12 月 13 日核对。两家都提供多种兼容协议。选择服务商、产品和集群后，才能选用该产品的模型 ID。下列配置针对 Android 0.2.1 的对话和本地工具。未在本轮调用付费推理。

## DeepSeek 开放平台

### 入口、密钥和模型

使用[开放平台](https://api-docs.deepseek.com/zh-cn/)的开发者密钥。模板主机固定为 `https://api.deepseek.com`，用 Bearer 认证。旧名或其他平台提供的同名模型不能拿来确定付款账户。此处不接受第三方网关的套餐密钥。

| 操作 | 请求路径 | 处理办法 |
| --- | --- | --- |
| [查询可用模型](https://api-docs.deepseek.com/zh-cn/api/list-models/) | GET `/models` | 依据 `data[].id` 建立列表，读取输入输出模态、上下文、输出上限、可用推理档和默认档。没有返回的字段保留未知。 |
| 余额状态 | GET `/user/balance` | 单独读取 `is_available`，失败不影响选择模型。不从余额推算本轮精确成本。 |
| [Chat](https://api-docs.deepseek.com/zh-cn/guides/thinking_mode/) | POST `/chat/completions` | `messages`、`max_tokens` 和 `thinking.type`。打开推理时可用 `reasoning_effort`。 |
| [Responses](https://api-docs.deepseek.com/zh-cn/guides/responses_api/) | POST `/responses` | `input`、`max_output_tokens`、`reasoning.effort`。本地组织历史，不发 `previous_response_id` 或强塞加密字段。 |
| [Messages](https://api-docs.deepseek.com/zh-cn/guides/anthropic_api/) | POST `/anthropic/v1/messages` | 系统提示独立，`max_tokens` 必填。用 `thinking.type` 切换，`output_config.effort` 调档。这里采用兼容接口的版本头。 |

[模型与价格表](https://api-docs.deepseek.com/zh-cn/quick_start/pricing/)本次列出 `deepseek-flash` 和 `deepseek-v4-pro`，分别是 V4.1 Flash 1017 和 V4 Pro 0813。旧的 `deepseek-v4-flash` 和 `deepseek-v4-flash-vision-exp` 由当前 Flash 承接。选择器用新名，本机已有名称不做强制迁移。官方列出的 1M 上下文不代表手机会把所有聊天和附件都发出。应用还受保留轮数、附件数量和文件大小限制。

### 工具、推理和历史

- [推理指南](https://api-docs.deepseek.com/zh-cn/guides/thinking_mode/)给出 `low`、`high`、`max`。未指定时按服务端默认执行。列表的 `supported_levels` 不包含关闭开关。关闭思考在 Chat 和 Messages 下通过 `disabled` 表达，在 Responses 下发送 `none`。
- 需要思考历史的工具交互必须保留对应的协议字段。此版聊天历史仅保留可见问答，为避免后续回放不完整，**在 DeepSeek 配置中打开工具调用，会对该配置的三种协议关闭思考**。这项取舍在模型设置中可见。其他服务商的普通工具调用不套用此规则。
- Responses 当前是无状态接口。返回的推理数据可能在 `content` 而非 `summary`。不依赖服务端保存、不把推理内容当作用户可见回答。客户端函数以调用 ID 回填，Messages 并行调用把所有结果放在紧随其后的同一条用户消息中。
- [网页搜索和抓取](https://api-docs.deepseek.com/zh-cn/guides/search/)对应独立的 `/v1/tools/search`、`/v1/tools/fetch`。在应用里同时开启工具和网页功能才会提供给模型，每个任务合计最多调用三次。成功请求与后续上下文可以分别计费。Responses 文档把内置 `web_search` 列给 V4 Pro，本版没有通过这个字段代替独立工具。各协议的内置搜索范围不能互推。
- [图像理解](https://api-docs.deepseek.com/zh-cn/guides/vision/)明确支持 Flash。Chat 与 Responses 的字段分别为 `image_url` 和 `input_image`。本地图片处理后以内联数据发送。服务商允许的内联图片和整个请求大小还受各协议约束。PDF 需要先走文件上传并取得文件标识，本版未代为上传。DOCX、PPTX 可在本地提取文字后发给模型。

### 计量与失败

缓存命中、未命中和生成输出的单价不同，且官方表有峰谷差异。用户看到的一条回答可包含多次推理，不能只数可见汉字。[限速与隔离](https://api-docs.deepseek.com/zh-cn/quick_start/rate_limit/)按账号和模型控制并发，多把 Key 不会叠加额度。遇到 429 查并发、配额与余额，客户端不自动重复付费 POST。推理、余额、图片、网页工具应分别验收。

## 小米 MiMo

### 先定产品和集群

| 产品 | 密钥与模型 | 地区与作用域 |
| --- | --- | --- |
| [开放平台按量](https://mimo.mi.com/docs/zh-CN/quick-start/summary/first-api-call) | 使用开放平台 API Key。本版采用 Bearer。 | 中国站主机 `https://api.xiaomimimo.com`，适合按开发者服务规则接入自研应用。 |
| [个人 Token Plan](https://mimo.mi.com/docs/zh-CN/tokenplan/Token%20Plan/subscription) | 使用 `tp-` 专属密钥。当前套餐包含 2.6 Flash、Pro，Pro 和 Max 档另含 Pro Ultraspeed。 | 本版套餐主机 `https://token-plan-cn.xiaomimimo.com`，只用于获准的交互式编程场景。 |
| [团队 Token Plan](https://mimo.mi.com/docs/zh-CN/tokenplan/Token%20Plan/team) | 成员获分配席位后，使用本人 `ttp-` 密钥。 | 使用团队控制台给出的集群。不能让多人复用个人密钥，也不把团队席位当作应用后端余额。 |

[官方快速接入](https://mimo.mi.com/docs/zh-CN/tokenplan/Token%20Plan/quick-access)还列出新加坡 `token-plan-sgp.xiaomimimo.com` 和欧洲 `token-plan-ams.xiaomimimo.com`。这两个主机没有做成中国站的自动备用地址。不同集群的密钥不要交叉试探。仅有中国模板时，异地用户需按所属站点官方指引另外配置。

[支持工具](https://mimo.mi.com/docs/zh-CN/tokenplan/integration/tools-overview)和套餐约束需同时满足。本应用未取得厂商为通用手机助手提供的专项许可。套餐入口不主动列模型、没有远程连通性探针、不提供通用设备操作。需要聊天、日常文件分析或控制手机时，优先使用开发者按量入口。订阅编程工具的权限仍由小米决定。

### 兼容协议与默认参数

下表路径接在所属产品的主机后。套餐支持范围还要核对客户端、集群及档位。不同协议的 `max_*` 参数只发一个。

| 协议 | 路径 | 0.2.1 的请求与续接 |
| --- | --- | --- |
| [Chat](https://mimo.mi.com/docs/zh-CN/api/chat/openai-api-post) | `/v1/chat/completions` | 使用 `max_completion_tokens`。`thinking.type` 取 `enabled` 或 `disabled`，不把档位字符串当成开关发出。工具调用期间复用本轮返回的 `reasoning_content` 与函数信息。 |
| [Responses](https://mimo.mi.com/docs/zh-CN/api/chat/responses-post) | `/v1/responses` | `max_output_tokens`、`reasoning.effort`。`none` 关闭，其他受支持档当前在模型端均表示开启，不能承诺更高档会产生更深入的推理。 |
| [Messages](https://mimo.mi.com/docs/zh-CN/api/chat/anthropic-api-post) | `/anthropic/v1/messages` | `max_tokens`、`thinking.type`。保持 thinking、tool_use、tool_result 的顺序。避免强制指定函数。 |
| [列出模型](https://mimo.mi.com/docs/zh-CN/api/model/list-models-get) | GET `/v1/models` | 开放平台用于查看账号模型。套餐先展示参考型号，不拿按量目录推断授权。 |

[深度思考](https://mimo.mi.com/docs/zh-CN/quick-start/usage-guide/text-generation/deep-thinking)默认在 2.6 Flash、Pro、Pro Ultraspeed 上开启。思考时模型固定使用温度 1 和 top_p 0.95，应用省略这两个可选字段，避免无效调参。输出上限要给思考留空间。含工具调用的原始助手消息要配套回传其推理字段。应用只在当前工具循环中保留中间信息，后续新问题不会重建已结束的工具轨迹。

### 额度与核验

个人版按 Credits 折算，缓存输入、未缓存输入和输出权重不同。语音识别按时长折算，语音生成的优惠另看控制台。个人套餐说明写明当月总量耗尽会停止服务。不要在失败后悄悄改用按量密钥。团队额度按所分配席位与组织规则核对。语音模型不会作为聊天候选批量导入，应用现有 Android 系统语音输入也不能证明已接入 MiMo 语音接口。

### 离线验收与剩余工作

验证过两种套餐前缀、错误入口拒绝、三个协议的主机和请求头、开关字段、工具循环和本地配置检查。尚未用真实账号核对每个套餐的模型权限、流量扣减、实际限速和跨区域可达性。使用者需在获得相应授权的前提下，在服务商控制台分别验证。
