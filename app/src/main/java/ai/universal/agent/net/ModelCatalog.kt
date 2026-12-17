package ai.universal.agent.net

import ai.universal.agent.Access
import ai.universal.agent.Profile
import ai.universal.agent.Protocol
import ai.universal.agent.access
import ai.universal.agent.isGlmVision
import ai.universal.agent.supportsPdfInput
import ai.universal.agent.newModelDraft
import ai.universal.agent.referenceIds
import org.json.JSONObject

/** Reuse the connection, never duplicate an existing model's settings or tool grants. */
internal fun List<CatalogModel>.chatProfiles(base: Profile): List<Profile> {
    val deepSeek = base.access == Access.DEEPSEEK
    return filter { it.bulkAllowed }.distinctBy { it.id }
        .sortedByDescending { deepSeek && it.id == "deepseek-flash" }
        .map { row ->
            val label = if (!deepSeek) row.id else when (row.id) {
                "deepseek-flash" -> "DS Flash"
                "deepseek-v4-pro" -> "DS V4 Pro"
                else -> row.name.ifBlank { row.id }
            }
            val connection = base.newModelDraft().copy(name = label)
            row.select(connection).also { row.validateChoice(it); Gateway.validate(it) }
        }
}

// Match whole ID components. Avoid accidentally treating a "vision" (image input)
// model as image generation, or "embedding"/"reranker" as a chat-family member.
private val nonChat = listOf(
    "决策" to "decision|systemone",
    "重排" to "rerank(?:er|ing)?|re-rank(?:er)?",
    "向量" to "embed(?:dings?)?|bge|e5|m3e",
    "语音" to "audio|speech|voice|tts|asr|stt|realtime|live|transcribe|whisper|cosyvoice|paraformer|music|lyria",
    "视频" to "video|happywan|seedance|veo\\d*|sora|hailuo|t2v|i2v|r2v|v2v|cogvideo(?:x)?",
    "图片" to "image(?:s|gen)?|imagen|dall-e|dalle|seedream|seededit|cogview|flux|t2i|i2i|stable-diffusion",
    "其他" to "moderation|guard|safeguard|ocr|davinci|babbage|instruct-0914"
).map { (label, pattern) -> label to Regex("(?:^|[-_.:])(?:$pattern)(?:$|[-_.:])") }

// ID-only catalogues generally lack capability metadata. Keep chat recognition
// bounded to known naming schemes and leave unrecognised IDs for manual selection.
private val chatIds = listOf(
    """qwen(?:[234](?:\.\d+)?)?-(?:max|plus|turbo|flash|long|coder(?:-plus|-flash)?|vl(?:-plus|-max)?|omni(?:-flash|-turbo)?|\d+b(?:-a\d+b)?(?:-instruct)?)""",
    """deepseek-(?:chat|reasoner|flash|[rv]\d+(?:\.\d+)?(?:-flash|-pro|-exp)?)""",
    """glm-?[45](?:\.\d+)?(?:v|-air|-plus|-flash|-turbo)?""",
    """(?:chat)?gpt-(?:3\.5-turbo|4o?|4\.\d+|5(?:\.\d+)?)(?:-turbo|-mini|-nano|-pro|-chat|-chat-latest)?|o[134](?:-mini|-pro)?""",
    """gpt-6(?:\.\d+)?-(?:luna|terra|sol|astra)""",
    """claude-(?:(?:opus|sonnet|haiku|fable)-[345](?:[.-]\d)?|[345](?:[.-]\d)?-(?:opus|sonnet|haiku|fable))""",
    """gemini-4-(?:carbon|neon|hydrogen)""",
    """gemini-[123](?:\.\d+)?-(?:flash(?:-lite)?|pro)(?:-preview)?""",
    """(?:minimax-m|mimo-v|(?:kimi-)?k)\d+(?:\.\d+)?(?:-pro|-flash|-turbo|-thinking|-instant)?|kimi-(?:latest|thinking|for-coding)|moonshot-v1-(?:8k|32k|128k)""",
    """hy[34](?:\.\d+)?(?:-flash|-pro)?|hunyuan-(?:lite|standard|turbo|pro|vision|t1|a13b)(?:-latest|-s)?""",
    """ernie-[45](?:\.\d+)?(?:-turbo|-lite|-mini)?|spark-x\d+(?:\.\d+)?|xsparkx\d+flash""",
    """doubao-(?:seed|pro|lite)-[\d.]+(?:-\d+)*(?:-pro|-lite|-mini|-flash|-thinking)?"""
).map { Regex("(?:$it)(?:-(?:latest|preview|[0-9]{4,8}|[0-9]{4}-[0-9]{2}-[0-9]{2}))?") }

private fun knownChat(key: String, access: Access?) = when (key) {
    "auto" -> access in setOf(Access.QWEN_PLAN, Access.BAILIAN_PLAN, Access.SPARK_CODING, Access.TENCENT_TEAM)
    "ark-code-latest" -> access == Access.ARK_AGENT || access == Access.ARK_CODING
    "tc-code-latest" -> access == Access.TENCENT_CODING || access == Access.TENCENT_PLAN
    else -> chatIds.any { it.matches(key) } || access?.referenceIds?.any { it.equals(key, true) } == true
}

// Only use confirmed image-input IDs when the service omitted its input list.
private fun knownVision(key: String, access: Access?) = when (access) {
    Access.GLM, Access.GLM_PLAN -> isGlmVision(key)
    Access.ARK -> key in Access.ARK.referenceIds || key == "doubao-seed-2-1-pro-260628"
    // ark-code-latest can route to a text-only model. Never infer its modalities.
    Access.ARK_AGENT, Access.ARK_CODING -> key in setOf("doubao-seed-evolving", "doubao-seed-2.1-pro",
        "doubao-seed-2.1-lite", "doubao-seed-2.0-mini", "kimi-k3.1-pro", "kimi-k2.8-preview",
        "minimax-m4", "deepseek-v4.1-flash", "glm-5.4")
    Access.KIMI -> key in Access.KIMI.referenceIds
    Access.KIMI_CODE -> key in Access.KIMI_CODE.referenceIds || key == "k3" || key == "k3-256k"
    Access.QWEN_PLAN, Access.BAILIAN_PLAN -> key in setOf("qwen3.8-flash", "qwen3.8-max", "qwen4-max",
        "qwen3.7-plus", "qwen3.6-flash", "deepseek-v4.1-flash", "deepseek-v4.1-flash-1017", "glm-5.4",
        // Team-only IDs are recognised if present. Do not add them to a personal plan's list.
        "qwen3.6-plus", "kimi-k3.1-pro", "kimi-k2.7-code", "kimi-k2.6", "kimi-k2.5")
    Access.QWEN, Access.BAILIAN -> key.startsWith("qwen-vl-") ||
        key in setOf("qwen3.8-flash", "qwen3.8-max", "qwen4-max", "qwen3.7-plus", "qwen3.6-flash")
    Access.BAILIAN_CODING -> key in setOf("qwen3.7-plus", "qwen3.6-plus", "kimi-k2.5", "qwen3.5-plus")
    Access.OPENAI -> key in Access.OPENAI.referenceIds || key in setOf("gpt-4o", "gpt-4o-mini", "gpt-4.1", "gpt-4.1-mini", "gpt-4.1-nano",
        "gpt-5", "gpt-5-mini", "gpt-5-nano")
    Access.ANTHROPIC -> key in Access.ANTHROPIC.referenceIds
    Access.GEMINI -> key.startsWith("gemini-") && knownChat(key, access)
    else -> false
}

/** Only call with IDs from a template's documented list of chat models. */
internal fun fallbackModel(id: String, access: Access): CatalogModel =
    CatalogModel(id, access = access, documented = true)

/** Keep declared metadata separate from recognition by ID or a documented fallback. */
internal data class CatalogModel(
    val id: String,
    val name: String = "",
    val context: Long? = null,
    val maxOutput: Long? = null,
    val inputs: List<String> = emptyList(),
    val outputs: List<String> = emptyList(),
    val efforts: List<String> = emptyList(),
    val defaultEffort: String = "",
    val systemUpdate: String = "",
    val toolUpdate: String = "",
    val status: String = "",
    val endpoints: List<String> = emptyList(),
    val features: List<String> = emptyList(),
    val access: Access? = null,
    val documented: Boolean = false,
    val taskType: String = "",
    val maxInput: Long? = null,
    val maxCompletion: Long? = null,
    val rpm: Long? = null,
    val tpm: Long? = null,
    val effortSupported: Boolean? = null
) {
    private val key = id.substringAfterLast('/').lowercase().replace('_', '-')
    private val textOutput get() = outputs.isEmpty() || "text" in outputs
    private val textInput get() = inputs.isEmpty() || "text" in inputs
    private val offline = status in setOf("offline", "retired", "disabled", "unavailable", "deleted", "shutdown")
    private val excluded = when (taskType) {
        "imagegeneration", "image", "text2image", "image2image" -> "图片"
        "videogeneration", "video", "text2video", "image2video" -> "视频"
        "3dgeneration" -> "三维生成"
        "nonchat" -> "其他"
        "audio", "speech", "tts", "asr", "audiogeneration", "texttospeech", "speechtotext" -> "语音"
        "embedding", "embeddings" -> "向量"
        "reranker", "rerank" -> "重排"
        else -> nonChat.firstOrNull { (_, regex) -> regex.containsMatchIn(key) }?.first
    }
    private val protocols = buildList {
        if ("/v2/chat/completions" in endpoints) add(Protocol.CHAT)
        if ("/v2/responses" in endpoints) add(Protocol.RESPONSES)
        if ("/anthropic/v1/messages" in endpoints) add(Protocol.MESSAGES)
    }
    private val declaredEndpoint = protocols.isNotEmpty()
    private val declared = ("text" in inputs && "text" in outputs) || declaredEndpoint || taskType == "chat"
    private val textOnly = access == Access.TENCENT_CODING || access == Access.SPARK ||
        (access in setOf(Access.SPARK_PLAN, Access.SPARK_CODING) && key.startsWith("spark-x"))
    private val fileUnavailable = access == Access.BAIDU_TEAM && key == "glm-5.3-flash"
    private val imageInput = !textOnly &&
        (if (inputs.isEmpty()) knownVision(key, access) else "image" in inputs)
    val chatAllowed = id.isNotBlank() && excluded == null && textInput && textOutput && !offline &&
        (endpoints.isEmpty() || declaredEndpoint)
    val bulkAllowed = chatAllowed && (declared || documented || knownChat(key, access)) &&
        (access != Access.GLM_PLAN || key in access.referenceIds)
    val kindLabel: String = when {
        excluded != null -> excluded
        !textOutput && "image" in outputs -> "图片"
        !textOutput && "audio" in outputs -> "语音"
        !textOutput && "video" in outputs -> "视频"
        !textOutput && "embedding" in outputs -> "向量"
        !textInput || !textOutput || (endpoints.isNotEmpty() && !declaredEndpoint) -> "其他"
        imageInput -> "视觉对话"
        bulkAllowed -> "对话"
        else -> "待确认"
    }
    val summary get() = buildList {
        add(kindLabel)
        if (name.isNotEmpty() && name != id) add(name)
        when {
            offline -> add("已下线或不可用")
            access == Access.ANTHROPIC && status == "deprecated" -> add("即将下线，仅限已获访问权的组织")
            access == Access.TOKENHUB && status == "online" -> add("在线，需开通模型服务")
            status in setOf("retiring", "deprecated", "pre-offline", "soon_offline") -> add("即将下线")
            status == "new" -> add("新发布")
        }
        if (!textOutput) add("非文本输出，不能用于聊天")
        else if (!textInput) add("不接收文字，不能用于聊天")
        else if (excluded != null) add("不适用于文本聊天")
        else if (chatAllowed && !bulkAllowed) add("未确认聊天能力，可单独选择测试")
        else if (bulkAllowed && !declared) add(if (documented) "文档列出" else "按模型 ID 识别")
        context?.let { add(if (access == Access.ANTHROPIC) "最大输入 $it" else "上下文 $it") }
        maxInput?.let { add("最大输入 $it") }
        maxCompletion?.let { add("思考和输出合计 $it") }
        maxOutput?.let { add("最大输出 $it") }
        rpm?.let { add("每分钟 $it 次请求") }
        tpm?.let { add("每分钟 $it Token") }
        if (inputs.isNotEmpty()) add("输入 " + inputs.joinToString(" / ", transform = ::modality))
        if (outputs.isNotEmpty()) add("输出 " + outputs.joinToString(" / ", transform = ::modality))
        if ("function_call" in features) add("工具调用")
        if ("web_search" in features) add("服务端支持搜索")
        if ("structured_output" in features) add("结构化输出")
        if ("prompt_caching" in features) add("前缀缓存")
        if ("fim_completion" in features) add("填空补全")
        if ("code_execution" in features) add("服务端支持代码执行")
        if (fileUnavailable) add("千帆企业版暂不支持文件输入")
        if ("reasoning" in features && efforts.isEmpty()) add("支持推理")
        if (endpoints.isNotEmpty()) {
            add(if (protocols.isEmpty()) "未声明受支持的聊天接口" else protocols.joinToString(" / ") {
                when (it) {
                    Protocol.CHAT -> "Chat"
                    Protocol.RESPONSES -> "Responses"
                    Protocol.MESSAGES -> "Messages"
                }
            })
        }
        if (efforts.isNotEmpty()) add("推理 " + efforts.joinToString(" / "))
        if (defaultEffort.isNotEmpty()) add("默认推理 $defaultEffort")
        if (systemUpdate.isNotEmpty() || toolUpdate.isNotEmpty()) {
            val updates = listOfNotNull(
                systemUpdate.takeIf { it.isNotEmpty() }?.let { "系统提示更新 $it" },
                toolUpdate.takeIf { it.isNotEmpty() }?.let { "工具更新 $it" }
            )
            add("Anthropic Messages 元数据 · " + updates.joinToString(" / "))
        }
    }.joinToString(" · ")

    fun select(profile: Profile): Profile {
        require(chatAllowed) { "该模型无法用于文本聊天" }
        val protocol = if (profile.access == Access.BAIDU && protocols.isNotEmpty() &&
            profile.protocol !in protocols) protocols.first() else profile.protocol
        val same = profile.model.trim() == id && profile.protocol == protocol
        val deepSeek = profile.access == Access.DEEPSEEK
        return profile.copy(
            model = id, protocol = protocol,
            vision = !textOnly && profile.access != Access.TENCENT_CODING && profile.access != Access.SPARK &&
                (imageInput || (same && inputs.isEmpty() && profile.vision)),
            pdf = !textOnly && !fileUnavailable && same && profile.pdf && profile.supportsPdfInput &&
                (inputs.isEmpty() || "file" in inputs || "pdf" in inputs),
            params = if (same) profile.params else "",
            maxTokens = profile.maxTokens.takeIf { same },
            temperature = profile.temperature.takeIf { same && protocol != Protocol.MESSAGES },
            reasoning = profile.reasoning.takeIf {
                if (deepSeek) it in efforts || (same && (it == "none" || efforts.isEmpty()))
                else same && effortSupported != false && (efforts.isEmpty() || it in efforts)
            }.orEmpty(),
            tools = same && profile.tools,
            web = same && profile.web
        )
    }

    fun validateChoice(profile: Profile) {
        require(chatAllowed) { "该模型无法用于文本聊天" }
        if (profile.access == Access.BAIDU && endpoints.isNotEmpty()) {
            require(profile.protocol in protocols) { "请切换到该模型声明的接口协议" }
        }
        require(!textOnly || (!profile.vision && !profile.pdf)) { "此模型仅支持文本输入" }
        require(!fileUnavailable || !profile.pdf) { "千帆企业版此模型暂不支持文件输入" }
        require(!profile.vision || inputs.isEmpty() || "image" in inputs) { "该模型未声明图片输入，请关闭图片理解" }
        require(!profile.pdf || inputs.isEmpty() || "file" in inputs || "pdf" in inputs) {
            "该模型未声明文件输入，请关闭 PDF 原文"
        }
        val ignoresEffort = access == Access.DEEPSEEK && (profile.tools || profile.reasoning == "none")
        require(ignoresEffort || profile.reasoning.isBlank() ||
            (effortSupported != false && (efforts.isEmpty() || profile.reasoning in efforts))) {
            "请选择模型支持的推理强度，或使用服务商默认"
        }
        if (access == Access.ANTHROPIC || access == Access.DEEPSEEK) {
            require(maxOutput == null || profile.maxTokens == null || profile.maxTokens.toLong() <= maxOutput) {
                "当前模型输出上限为 $maxOutput Token"
            }
        }
    }
}

private fun modality(value: String) = when (value) {
    "text" -> "文字"
    "image" -> "图片"
    "audio" -> "音频"
    "file" -> "文件"
    "pdf" -> "PDF"
    "video" -> "视频"
    else -> value
}

internal fun parseModelCatalog(body: JSONObject, deepSeek: Boolean, secret: String = "",
                               access: Access? = null): List<CatalogModel> {
    val google = access == Access.GEMINI && body.has("models")
    val data = body.optJSONArray(if (google) "models" else "data")
        ?: throw ModelError("服务未返回可识别的模型列表")
    // Never show reflected credentials, error payloads or arbitrary nested JSON as metadata.
    fun String.clean() = trim().takeUnless { secret.isNotBlank() && it.contains(secret) }.orEmpty()
    fun JSONObject.valuesOf(key: String): List<String> {
        val array = optJSONArray(key) ?: return emptyList()
        return (0 until array.length()).mapNotNull {
            (array.opt(it) as? String)?.clean()?.lowercase()?.takeIf(String::isNotEmpty)
        }.distinct()
    }
    // Qianfan documents strings for these fields but also returns arrays in its examples.
    fun JSONObject.labels(key: String): List<String> = if (opt(key) is String) {
        str(key).clean().lowercase().split(',', '，', ' ', '|', ';').map { it.trim() }
            .filter { it.isNotBlank() }.distinct()
    } else valuesOf(key)
    fun JSONObject?.supports(key: String): Boolean? = this?.optJSONObject(key)?.opt("supported") as? Boolean
    fun JSONObject.limit(key: String): Long? = opt(key)?.toString()?.toLongOrNull()?.takeIf { it > 0 }
    fun JSONObject.catalogType() = str("domain").clean().ifEmpty { str("type").clean() }.lowercase()
    fun JSONObject.arkType(): String {
        val domain = catalogType()
        if (domain !in setOf("", "llm", "vlm")) return domain
        val tasks = valuesOf("task_type")
        if ("textgeneration" in tasks) return "chat"
        return tasks.firstOrNull { it in setOf("imagegeneration", "videogeneration", "3dgeneration",
            "audiogeneration", "texttospeech", "speechtotext", "embedding") } ?: domain
    }
    fun JSONObject.kimiInputs(declared: List<String>): List<String> {
        val image = opt("supports_image_in") as? Boolean
        val video = opt("supports_video_in") as? Boolean
        if (image == null && video == null) return declared
        // Only a Boolean is a declaration. In particular, false overrides the
        // documented visual capability even for an existing profile.
        val inputs = declared.ifEmpty { listOf("text") }.toMutableSet()
        if (image != null) { if (image) inputs.add("image") else inputs.remove("image") }
        if (video != null) { if (video) inputs.add("video") else inputs.remove("video") }
        return inputs.toList()
    }
    return (0 until data.length()).mapNotNull { i ->
        val row = data.optJSONObject(i) ?: return@mapNotNull null
        val id = row.str(if (google) "name" else "id").clean().ifBlank { return@mapNotNull null }
        if (google) {
            val key = id.removePrefix("models/").ifBlank { return@mapNotNull null }
            val methods = row.valuesOf("supportedGenerationMethods")
            return@mapNotNull CatalogModel(key, row.str("displayName").clean(), row.limit("inputTokenLimit"),
                row.limit("outputTokenLimit"), access = access,
                taskType = when {
                    "generatecontent" in methods -> ""
                    "embedcontent" in methods -> "embedding"
                    methods.isNotEmpty() -> "nonchat"
                    else -> ""
                })
        }
        if (!deepSeek && access != Access.DEEPSEEK) return@mapNotNull when (access) {
            Access.ARK, Access.ARK_AGENT, Access.ARK_CODING -> {
                val modes = row.optJSONObject("modalities") ?: row.optJSONObject("architecture") ?: row
                val limits = row.optJSONObject("token_limits")
                val features = row.optJSONObject("features")
                val tools = features?.optJSONObject("tools")
                val effort = row.optJSONObject("effort")
                CatalogModel(id, row.str("name").clean(),
                    context = row.limit("context_window") ?: limits?.limit("context_window") ?: row.limit("context_length"),
                    maxOutput = row.limit("max_output_tokens") ?: limits?.limit("max_output_token_length"),
                    inputs = modes.valuesOf("input_modalities"), outputs = modes.valuesOf("output_modalities"),
                    efforts = effort?.valuesOf("supported_levels").orEmpty(),
                    defaultEffort = effort?.str("default_level").orEmpty().clean(),
                    features = buildList {
                        if (tools?.opt("function_calling") == true) add("function_call")
                        if (tools?.opt("web_search") == true) add("web_search")
                        if (features?.optJSONObject("thinking")?.str("type") == "enabled") add("reasoning")
                    },
                    status = row.str("status").clean().lowercase(), access = access, taskType = row.arkType())
            }
            Access.KIMI, Access.KIMI_CODE -> {
                val modes = row.optJSONObject("modalities") ?: row.optJSONObject("architecture") ?: row
                val inputs = modes.valuesOf("input_modalities").ifEmpty { modes.valuesOf("input") }
                val outputs = modes.valuesOf("output_modalities").ifEmpty { modes.valuesOf("output") }
                CatalogModel(id, row.str("name").clean(), row.limit("context_length"),
                    maxOutput = row.limit("max_output_tokens"),
                    inputs = row.kimiInputs(inputs), outputs = outputs,
                    features = if (row.opt("supports_reasoning") == true) listOf("reasoning") else emptyList(),
                    status = row.str("status").clean().lowercase(), access = access, taskType = row.catalogType())
            }
            Access.BAIDU -> {
                val arch = row.optJSONObject("architecture")
                CatalogModel(id, row.str("model_name").clean(), row.limit("context_length"),
                    row.limit("max_tokens"),
                    arch?.valuesOf("input_modalities").orEmpty(), arch?.valuesOf("output_modalities").orEmpty(),
                    status = row.str("status").clean().lowercase(), endpoints = row.labels("endpoints"),
                    features = row.labels("features"), access = access, taskType = row.str("type").clean().lowercase(),
                    maxInput = row.limit("prompt_tokens"),
                    maxCompletion = row.limit("max_completions_tokens") ?: row.limit("max_completion_tokens"),
                    rpm = row.limit("rpm"), tpm = row.limit("tpm"))
            }
            Access.ANTHROPIC -> {
                val capabilities = row.optJSONObject("capabilities")
                val effort = capabilities?.optJSONObject("effort")
                val canSetEffort = capabilities.supports("effort")
                val server = capabilities?.optJSONObject("server_tools")
                val image = capabilities.supports("image_input")
                val pdf = capabilities.supports("pdf_input")
                CatalogModel(id, row.str("display_name").clean(), row.limit("max_input_tokens"),
                    row.limit("max_tokens"),
                    inputs = if (image == null && pdf == null) emptyList() else buildList {
                        add("text")
                        if (image == true) add("image")
                        if (pdf == true) add("pdf")
                    },
                    efforts = listOf("low", "medium", "high", "xhigh", "max").filter {
                        canSetEffort != false && effort.supports(it) == true
                    },
                    effortSupported = canSetEffort,
                    features = buildList {
                        if (capabilities.supports("thinking") == true) add("reasoning")
                        if (capabilities.supports("structured_outputs") == true) add("structured_output")
                        if (capabilities.supports("server_tools") != false) {
                            if (server.supports("web_search") == true) add("web_search")
                            if (server.supports("code_execution") == true) add("code_execution")
                        }
                    },
                    status = row.str("lifecycle").clean().lowercase(), access = access)
            }
            else -> {
                val modelId = if (access == Access.GEMINI) id.removePrefix("models/") else id
                if (modelId.isBlank()) return@mapNotNull null
                // Some compatible services include architecture. A single unpaired
                // field on an otherwise opaque custom proxy is not a full declaration.
                val arch = row.optJSONObject("architecture") ?: row
                val inputs = arch.valuesOf("input_modalities")
                val outputs = arch.valuesOf("output_modalities")
                val useModalities = access != null || (inputs.isNotEmpty() && outputs.isNotEmpty())
                CatalogModel(modelId, row.str("name").clean(), row.limit("context_length"),
                    inputs = if (useModalities) inputs else emptyList(),
                    outputs = if (useModalities) outputs else emptyList(),
                    status = row.str("status").clean().lowercase(), access = access,
                    taskType = row.catalogType())
            }
        }
        val effort = row.optJSONObject("effort")
        val levels = effort?.valuesOf("supported_levels").orEmpty()
        val messages = row.optJSONObject("api_capabilities")?.optJSONObject("anthropic_messages")
        CatalogModel(
            id = id, name = row.str("name").clean(),
            context = row.limit("context_window"), maxOutput = row.limit("max_output_tokens"),
            inputs = row.valuesOf("input_modalities"), outputs = row.valuesOf("output_modalities"),
            efforts = levels,
            defaultEffort = effort?.str("default_level").orEmpty().clean().lowercase()
                .takeIf { levels.isEmpty() || it in levels }.orEmpty(),
            systemUpdate = messages?.str("system_prompt_update").orEmpty().clean(),
            toolUpdate = messages?.str("tool_update").orEmpty().clean(),
            status = row.str("status").clean().lowercase(), access = Access.DEEPSEEK
        )
    }.distinctBy { it.id }.sortedBy { it.id }
}
