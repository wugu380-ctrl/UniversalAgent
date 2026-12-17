package ai.universal.agent

/** Connections, never accounts or models. Every selection starts from a fresh, empty form. */
enum class Access(
    val company: String,
    val product: String,
    val url: String,
    val keyLabel: String,
    val note: String,
    val docs: String,
    val modelHint: String,
    val plan: Boolean = false,
    val responses: Boolean = false,
) {
    MINIMAX_PLAN("MiniMax", "M Plan", "https://api.minimax.cn/v1", "M Plan 订阅 Key",
        "限个人交互使用。套餐和按量 API 共用地址，实际扣费由密钥决定。套餐额度用完后可能继续消耗已购积分。",
        "https://platform.minimax.cn/docs/m-plan/faq", "例如 MiniMax-M4", plan = true, responses = true),
    QWEN_PLAN("千问", "Token Plan", "https://token-plan.maas.qianwenaiapi.com/compatible-mode/v1",
        "套餐密钥（sk-sp-）", "仅限本人或本人席位在适用的编程或智能体工具内交互使用。禁止脚本、后端、非交互批量和 API 测试工具。个人版输入与输出将用于服务改进和模型优化。团队版按独立条款处理。",
        "https://platform.qianwenai.com/docs/token-plan/token-plan-faq", "例如 auto", plan = true, responses = true),
    BAILIAN_PLAN("阿里云百炼", "Token Plan", "https://token-plan.cn-beijing.maas.aliyuncs.com/compatible-mode/v1",
        "百炼 Token Plan 专属密钥（sk-sp-）",
        "北京站。限本人或本人席位在编程或智能体工具中交互使用，禁止脚本、后端及非交互批量调用。个人版输入与输出用于模型优化，团队版不使用对话训练。勿混用 Coding Plan 或千问平台密钥。",
        "https://help.aliyun.com/zh/model-studio/token-plan-faq", "例如 auto 或 qwen4-max", plan = true, responses = true),
    BAILIAN_CODING("阿里云百炼", "Coding Plan", "https://coding.dashscope.aliyuncs.com/v1",
        "百炼 Coding Plan 专属密钥（sk-sp-）",
        "北京站。仅限支持的编程工具交互使用，禁止脚本、后端及非交互批量调用。输入与输出用于服务改进和模型优化。与 Token Plan 密钥前缀相同，不能混用。",
        "https://help.aliyun.com/zh/model-studio/coding-plan", "例如 qwen3.7-plus", plan = true),
    GLM_PLAN("智谱 GLM", "Coding Plan", "https://open.bigmodel.cn/api/coding/paas/v4",
        "个人或团队套餐 API Key",
        "智谱仅允许指定工具使用套餐，当前名单未包含本应用。请先核对授权。新建标准密钥即使填在这里也可能按量扣费。自建应用请使用智谱按量 API。",
        "https://docs.bigmodel.cn/cn/coding-plan/tool/others", "例如 glm-5.4", plan = true, responses = true),
    ARK_AGENT("火山方舟", "Agent Plan", "https://ark.cn-beijing.volces.com/api/plan/v3",
        "Agent Plan 专属密钥", "限支持的智能体工具。此密钥与 Coding Plan 和按量 API 不通用。若已在控制台开启超额后付费，套餐用尽后仍可能产生额外账单。",
        "https://docs.volcengine.com/docs/ark/agent-plan-personal-other-tools?lang=zh",
        "控制台模型名称或 ark-code-latest", plan = true, responses = true),
    ARK_CODING("火山方舟", "Coding Plan", "https://ark.cn-beijing.volces.com/api/coding/v3",
        "方舟控制台指定的 API Key", "仅限套餐支持的编程或智能体工具。个人版使用方舟 API Key，企业版使用专属密钥。使用普通 /api/v3 地址可能产生按量费用。",
        "https://docs.volcengine.com/docs/ark/coding-plan-personal-plan-overview?lang=zh",
        "控制台模型名称或 ark-code-latest", plan = true, responses = true),
    KIMI_CODE("Kimi", "Kimi Code", "https://api.kimi.com/coding/v1",
        "Kimi Code 密钥", "限个人交互式编程及支持的智能体工具。请确认客户端和会员档位适用。会员额度与开放平台余额独立。",
        "https://www.kimi.com/code/docs/",
        "按会员档位填写，例如 k3.1-pro", plan = true, responses = true),
    MIMO_PLAN("小米 MiMo", "Token Plan", "https://token-plan-cn.xiaomimimo.com/v1",
        "中国集群套餐密钥（tp- 或 ttp-）", "仅限编程工具中的编程场景。此通用助手未获官方确认。日常聊天、设备操作及文档处理请选按量 API。",
        "https://mimo.mi.com/docs/zh-CN/tokenplan/Token%20Plan/subscription", "套餐支持的编程模型 ID", plan = true, responses = true),
    TENCENT_CODING("腾讯混元", "Coding Plan", "https://api.lkeap.cloud.tencent.com/coding/v3",
        "Coding Plan 专属密钥（sk-sp-）",
        "限本人在受支持的编程工具中使用，不适用于通用聊天、脚本或应用后端。请先确认本客户端符合套餐要求。与 Token Plan 的密钥和额度独立。",
        "https://cloud.tencent.com/document/product/1823/130092", "例如 tc-code-latest", plan = true),
    TENCENT_PLAN("腾讯混元", "Token Plan 个人版", "https://tokenhub.tencentmaas.com/plan/v3",
        "个人版专属密钥（sk-tp-）",
        "广州站。通用与 Hy 套餐共享此地址，按模型抵扣。个人版限支持的 AI 工具内交互使用，禁止脚本、后端或批量调用。请先确认本客户端适用。",
        "https://cloud.tencent.com/document/product/1823/130060", "例如 hy4-flash 或 hy4",
        plan = true, responses = true),
    TENCENT_TEAM("腾讯混元", "Token Plan 企业版", "https://tokenhub.tencentmaas.com/plan/v3",
        "TokenHub 企业版套餐专属 API Key",
        "广州站。轻享套餐仅可填写 auto，按 Token 抵扣。专业套餐按积分抵扣，候选含专业版型号。仅选择管理员为这把密钥开通的模型。与个人版共用地址，请核对密钥归属、配额和速率限制。",
        "https://cloud.tencent.com/document/product/1823/130660", "轻享版仅 auto，专业版按授权填写",
        plan = true, responses = true),
    SPARK_PLAN("讯飞星火", "Token Plan", "https://maas-token-api.cn-huabei-1.xf-yun.com/v2",
        "星辰 MaaS 套餐专属 API Key", "使用 Astron Token Plan 对应的独立密钥与模型 ID，按套餐积分结算。请核对可用客户端与席位权限。",
        "https://maas.xfyun.cn/document/guide/5%E3%80%81%E5%A5%97%E9%A4%90%E8%AE%A2%E9%98%85/5.2%20Tokenplan.html", "例如 spark-x2.6", plan = true, responses = true),
    SPARK_CODING("讯飞星火", "Coding Plan", "https://maas-coding-api.cn-huabei-1.xf-yun.com/v2",
        "星辰 MaaS Coding Plan 专属 API Key",
        "仅限受支持编程工具中的交互式编码。禁止脚本、批量任务、自建后端和非编程场景。可指定模型 ID，或填写 astron-code-latest 跟随控制台配置。",
        "https://maas.xfyun.cn/document/guide/5%E3%80%81%E5%A5%97%E9%A4%90%E8%AE%A2%E9%98%85/5.1%20Codingplan",
        "例如 xsparkx2agent 或 astron-code-latest", plan = true, responses = true),
    BAIDU_PLAN("百度千帆", "Token Plan 个人版", "https://qianfan.baidubce.com/v2/tokenplan/personal",
        "千帆个人版套餐专属 API Key", "仅限支持的龙虾类智能体及编程工具。禁止脚本、自建后端及非交互批量调用。企业和按量密钥不可混用。",
        "https://cloud.baidu.com/doc/qianfan/s/Dmrabu8b6", "复制个人版控制台的模型 ID", plan = true),
    BAIDU_TEAM("百度千帆", "Token Plan 企业版", "https://qianfan.baidubce.com/v2/tokenplan/team",
        "千帆企业版席位专属 API Key",
        "仅限获分配席位的成员本人在兼容的编程或智能体工具中交互使用。禁止共享密钥、脚本或后端调用。先扣席位积分，再扣共享积分包。勿混用个人版或按量密钥。",
        "https://cloud.baidu.com/doc/qianfan/s/ymq8wwch2", "例如 glm-5.3 或 ernie-5.5-flash-preview", plan = true),
    BAIDU_CODING("百度千帆", "Coding Plan（存量）", "https://qianfan.baidubce.com/v2/coding",
        "千帆旧版 Coding Plan 专属 API Key",
        "已停售，仅限仍在有效期内且尚未迁移的老用户。仅供支持的工具交互使用，禁止脚本、后台或批量调用。填 qianfan-code-latest 跟随控制台配置，迁移后请改选 Token Plan 并核对密钥。",
        "https://cloud.baidu.com/doc/qianfan/s/imlg0beiu", "qianfan-code-latest 或套餐可选模型", plan = true),

    DEEPSEEK("DeepSeek", "按量 API", "https://api.deepseek.com",
        "DeepSeek API Key", "使用 DeepSeek 开放平台余额。填入密钥后可获取模型列表，或手动填写模型 ID。",
        "https://api-docs.deepseek.com/zh-cn/", "deepseek-flash 或 deepseek-v4-pro",
        responses = true),
    GLM("智谱 GLM", "按量 API", "https://open.bigmodel.cn/api/paas/v4",
        "智谱标准 API Key", "中国大陆 BigModel 标准接口，使用按量余额或资源包。历史兼容密钥在此地址按标准 API 计费，请勿填入套餐密钥。",
        "https://docs.bigmodel.cn/cn/guide/develop/openai/introduction", "例如 glm-5.3-flash", responses = true),
    MIMO("小米 MiMo", "按量 API", "https://api.xiaomimimo.com/v1",
        "开放平台 API Key", "使用小米 MiMo 普通 API 余额，不能使用 Token Plan 密钥。",
        "https://mimo.mi.com/docs/zh-CN/quick-start/summary/first-api-call", "例如 mimo-v2.6-flash", responses = true),
    QWEN("千问", "按量 API", "https://maas.qianwenaiapi.com/compatible-mode/v1",
        "千问 AI 平台 API Key", "使用千问 AI 平台按量密钥。百炼账户请选「阿里云百炼」。",
        "https://platform.qianwenai.com/docs/developer-guides/clients-and-developer-tools/other-tools",
        "填写控制台模型 ID", responses = true),
    BAILIAN("阿里云百炼", "按量 API", "https://dashscope.aliyuncs.com/compatible-mode/v1",
        "百炼北京站通用 API Key",
        "北京站 DashScope 共享域名，使用百炼按量密钥。勿填套餐或千问平台密钥。业务空间专属域名可通过自定义接口配置。",
        "https://help.aliyun.com/zh/model-studio/base-url", "例如 qwen3.8-flash 或 qwen4-max", responses = true),
    ARK("火山方舟", "按量 API", "https://ark.cn-beijing.volces.com/api/v3",
        "方舟普通 API Key", "使用北京站按量额度。从列表选择模型，也可填写推理接入点 ID，不能使用套餐路由名。",
        "https://docs.volcengine.com/docs/ark/integrate-third-party-tools?lang=zh",
        "Model ID 或 Endpoint ID", responses = true),
    MINIMAX("MiniMax", "按量 API", "https://api.minimax.cn/v1",
        "普通开放平台 API Key", "与 M Plan 共用地址，实际扣费由密钥决定。使用普通密钥会消耗按量余额。",
        "https://platform.minimax.cn/docs/api-reference/text-openai-api", "例如 MiniMax-M4", responses = true),
    KIMI("Kimi", "按量 API", "https://api.moonshot.cn/v1",
        "Kimi 开放平台密钥", "使用国内开放平台按量余额。Kimi Code 密钥及会员额度不能用于此处。",
        "https://platform.kimi.com/docs/get-api-key", "例如 kimi-k3.1-pro", responses = true),
    TOKENHUB("腾讯混元 · TokenHub", "按量 API", "https://tokenhub.tencentmaas.com/v1",
        "TokenHub 普通 API Key", "腾讯云广州站。使用大模型服务平台普通 API Key，模型名称按控制台或列表填写。套餐密钥请使用订阅入口。",
        "https://cloud.tencent.com/document/product/1823/130078", "例如 hy4-flash 或 hy4",
        responses = true),
    HUNYUAN("腾讯混元 · 原平台", "按量 API", "https://api.hunyuan.cloud.tencent.com/v1",
        "原混元平台 API Key", "原平台已停服。请新建「腾讯混元 · TokenHub」配置并使用新平台密钥，原密钥不会自动迁移。",
        "https://cloud.tencent.com/document/product/1729/131925", "填写原平台已开通的模型 ID"),
    SPARK("讯飞星火", "按量 API", "https://maas-api.cn-huabei-1.xf-yun.com/v2",
        "星辰 MaaS API Key", "星辰 MaaS 星火模型的通用密钥。不要填写套餐专属密钥、APPID 或旧版 WebSocket 鉴权组合。",
        "https://maas.xfyun.cn/document/guide/3%E3%80%81API%20%E6%8E%A5%E5%8F%A3/3.1%20%E6%98%9F%E7%81%AB%E6%A8%A1%E5%9E%8B%20API/3.1.1%20Chat", "例如 spark-x2.6", responses = true),
    BAIDU("百度千帆", "按量 API", "https://qianfan.baidubce.com/v2",
        "千帆通用 API Key", "文心及千帆平台模型。请使用通用 API Key，套餐密钥请使用订阅入口。实际可用协议取决于模型。",
        "https://cloud.baidu.com/doc/qianfan-api/s/Amwbl43sp", "例如 ernie-5.1", responses = true),
    OPENAI("OpenAI", "按量 API", "https://api.openai.com/v1",
        "OpenAI API Key", "使用开发者平台密钥。API 账单与 ChatGPT 订阅分开，符合条件的 API 赠额需先关联组织。默认使用 Responses，可按模型切换 Chat Completions。",
        "https://developers.openai.com/api/docs/quickstart", "选择支持当前协议的文本模型", responses = true),
    ANTHROPIC("Anthropic · Claude", "按量 API", "https://api.anthropic.com/v1",
        "Claude Developer API Key", "用开发者平台密钥连接 Messages。组织级密钥还需添加 anthropic-workspace-id 请求头。订阅赠额需先关联 Console 组织，请勿填写订阅登录令牌。",
        "https://platform.claude.com/docs/en/api/overview", "从列表选择 Claude 模型"),
    GEMINI("Google · Gemini", "按量 API", "https://generativelanguage.googleapis.com/v1beta/openai",
        "Gemini API Key", "使用 Google AI Studio 创建的 Gemini API 密钥。走官方 OpenAI 兼容接口，额度与费用按关联项目计算。请勿填入 Vertex AI 凭据。",
        "https://ai.google.dev/gemini-api/docs/openai", "选择支持聊天的 Gemini 模型");

    val title get() = if (product.startsWith(company)) product else "$company · $product"
    val entryName get() = when (this) {
        ARK -> "豆包 · 火山方舟"
        KIMI -> "Kimi · 月之暗面"
        else -> if (plan) title else company
    }
    // The old Hunyuan route is retained only to read previously saved profiles.
    val listModels get() = this != HUNYUAN
    val isGlm get() = this == GLM || this == GLM_PLAN
    val isMiniMax get() = this == MINIMAX || this == MINIMAX_PLAN
    val usesMaxTokens get() = when (this) {
        DEEPSEEK, GLM, GLM_PLAN, ARK_AGENT, ARK_CODING, ARK, QWEN_PLAN, QWEN, TENCENT_CODING,
        BAILIAN, BAILIAN_PLAN, BAILIAN_CODING, TENCENT_PLAN, TENCENT_TEAM, TOKENHUB, HUNYUAN,
        BAIDU_PLAN, BAIDU_TEAM, BAIDU_CODING, BAIDU, GEMINI -> true
        else -> false
    }

    val protocols get() = buildList {
        if (this@Access == OPENAI) add(Protocol.RESPONSES)
        if (this@Access != ANTHROPIC) add(Protocol.CHAT)
        if (responses && this@Access != OPENAI) add(Protocol.RESPONSES)
        if (this@Access.messagesPath != null) add(Protocol.MESSAGES)
    }
    val credential get() = if (this == ANTHROPIC) Auth.API_KEY else Auth.BEARER
    fun matches(query: String): Boolean {
        val aliases = when (this) {
            TENCENT_CODING, TENCENT_PLAN, TENCENT_TEAM, TOKENHUB, HUNYUAN -> "腾讯云 混元 Tencent HY Hunyuan TokenHub" +
                if (this == TENCENT_TEAM) " 团队版 轻享版 专业版 Team Enterprise" else ""
            SPARK_CODING, SPARK_PLAN, SPARK -> "科大讯飞 星辰 Astron Spark xfyun"
            BAIDU_PLAN, BAIDU_TEAM, BAIDU_CODING, BAIDU -> "百度 飞桨 文心 千帆 Baidu PaddlePaddle ERNIE Qianfan" +
                when (this) {
                    BAIDU_TEAM -> " 团队版 席位 Team Enterprise"
                    BAIDU_CODING -> " 旧版 已停售"
                    else -> ""
                }
            ANTHROPIC -> "克劳德"
            OPENAI -> "ChatGPT GPT"
            GEMINI -> "谷歌 双子座"
            QWEN_PLAN, QWEN -> "通义 阿里 Qwen"
            BAILIAN, BAILIAN_PLAN, BAILIAN_CODING -> "北京 通义 千问 Qwen Aliyun Alibaba Cloud Bailian DashScope Model Studio"
            ARK_AGENT, ARK_CODING, ARK -> "豆包 字节 火山引擎 Doubao Ark Seed"
            DEEPSEEK -> "深度求索"
            GLM, GLM_PLAN -> "智谱AI 智谱清言 Zhipu ZhipuAI BigModel ChatGLM" +
                if (this == GLM_PLAN) " Token Plan 编程套餐" else " 标准 API"
            KIMI_CODE, KIMI -> "月之暗面 Moonshot"
            MINIMAX, MINIMAX_PLAN -> "稀宇"
            else -> ""
        }
        val text = "$title $aliases $url".lowercase().replace(" ", "")
        return query.lowercase().trim().split(Regex("\\s+")).all { it in text }
    }
    val consoleUrl get() = when (this) {
        GLM_PLAN -> "https://bigmodel.cn/coding-plan/personal/overview"
        GLM -> "https://bigmodel.cn/usercenter/proj-mgmt/apikeys"
        TENCENT_CODING -> "https://console.cloud.tencent.com/tokenhub/codingplan?regionId=1"
        TENCENT_PLAN -> "https://console.cloud.tencent.com/tokenhub/tokenplan"
        TENCENT_TEAM -> "https://console.cloud.tencent.com/tokenhub/tokenplan-e"
        SPARK_PLAN -> "https://maas.xfyun.cn/tokenPlan"
        SPARK_CODING -> "https://maas.xfyun.cn/packageSubscription"
        BAIDU_PLAN -> "https://console.bce.baidu.com/qianfan/resource/token-plan"
        BAIDU_TEAM -> "https://console.bce.baidu.com/qianfan/resource/token-plan-enterprise/my-subscription"
        else -> null
    }
    fun fresh() = Profile(provider = title, baseUrl = url, accessId = name, auth = credential, protocol = protocols.first())

    fun validate(profile: Profile) {
        require(profile.baseUrl.trim().trimEnd('/') == url && profile.auth == credential) {
            "服务地址或认证方式与所选方案不符，请重新选择接入方式"
        }
        require(profile.protocol in protocols) { "此模板不支持所选接口协议" }
        val key = profile.apiKey.trim()
        when (this) {
            TENCENT_CODING -> {
                require(key.startsWith("sk-sp-") && key.length > 6) { "请使用腾讯 Coding Plan 专属密钥（sk-sp-）" }
                require(!profile.vision && !profile.pdf) { "腾讯 Coding Plan 仅支持文本" }
            }
            TENCENT_PLAN -> {
                require(key.startsWith("sk-tp-") && key.length > 6) { "请使用腾讯 Token Plan 专属密钥（sk-tp-）" }
            }
            TOKENHUB, HUNYUAN -> {
                require(!key.startsWith("sk-sp-") && !key.startsWith("sk-tp-")) { "这是套餐密钥，请使用对应的腾讯订阅入口" }
                require(profile.model.trim() != "tc-code-latest") { "tc-code-latest 仅供支持此路由的订阅套餐使用" }
            }
            GLM, GLM_PLAN -> {
                require(profile.temperature == null || (profile.temperature in 0.0..1.0 &&
                    profile.temperature.toBigDecimal().stripTrailingZeros().scale() <= 2)) {
                    "智谱温度范围为 0 到 1，最多两位小数"
                }
                require(profile.maxTokens == null || profile.maxTokens <= 131072) { "智谱最大输出不能超过 131072 Token" }
                require(profile.reasoning.isBlank() || profile.reasoning in profile.glmEfforts) {
                    "请选择当前 GLM 模型支持的推理强度"
                }
            }
            DEEPSEEK -> {
                require(!profile.pdf) { "DeepSeek 需先上传 PDF 获取文件 ID，本版暂不支持。可改用文本或 DOCX。" }
                require(profile.reasoning in deepSeekEfforts) { "请从 DeepSeek 的推理强度选项中选择" }
                require(!key.startsWith("sk-sp-") && !key.startsWith("tp-")) { "请填写 DeepSeek 开放平台密钥，不能使用其他平台的套餐密钥" }
            }
            QWEN_PLAN -> require(key.startsWith("sk-sp-") && key.length > 6) { "请填写千问 Token Plan 专属密钥（sk-sp- 开头）" }
            QWEN -> require(!key.startsWith("sk-sp-")) { "此密钥属于千问 Token Plan，请切换到订阅套餐" }
            BAILIAN_PLAN, BAILIAN_CODING -> require(key.startsWith("sk-sp-") && key.length > 6) {
                "请填写百炼 $product 专属密钥（sk-sp- 开头）"
            }
            BAILIAN -> require(!key.startsWith("sk-sp-")) { "请填写百炼北京站通用 API Key，套餐密钥请使用对应的订阅入口" }
            MIMO -> require(!key.startsWith("tp-") && !key.startsWith("ttp-")) { "请为套餐密钥选择 MiMo Token Plan" }
            MIMO_PLAN -> require(Regex("t{1,2}p-.+").matches(key)) { "小米个人版使用 tp-，团队版使用 ttp- 专属密钥" }
            ARK -> require(profile.model.trim() != "ark-code-latest") { "此名称是套餐路由，请填写普通模型 ID 或推理接入点 ID" }
            else -> Unit
        }
    }
}
val Profile.access: Access? get() = Access.entries.firstOrNull { it.name == accessId }
val Profile.serviceLabel: String get() = access?.title ?: provider

// Keep the exact request ID visible in model management and leave user aliases intact.
internal fun modelTitle(id: String): String = when (id) {
    "doubao-seed-2-1-pro-260915", "doubao-seed-2.1-pro" -> "豆包 Seed 2.1 Pro"
    "doubao-seed-2-1-lite-260915", "doubao-seed-2.1-lite" -> "豆包 Seed 2.1 Lite"
    "doubao-seed-2-0-mini-260428", "doubao-seed-2.0-mini" -> "豆包 Seed 2.0 Mini"
    "doubao-seed-evolving" -> "豆包 Seed Evolving"
    "kimi-k3.1-pro", "kimi-k3-1-pro-261024" -> "Kimi K3.1 Pro"
    "kimi-k3.1-pro-highspeed" -> "Kimi K3.1 Pro 高速版"
    "kimi-k3" -> "Kimi K3"
    else -> id
}

internal val deepSeekEfforts = linkedMapOf(
    "" to "服务商默认", "none" to "关闭", "low" to "低", "high" to "高", "max" to "最高"
)

// Tool-enabled thinking requires private previous-turn data that the app deliberately never stores.
internal val Profile.deepSeekEffort: String get() = if (tools) "none" else reasoning.trim()
