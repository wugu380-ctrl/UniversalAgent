package ai.universal.agent

import org.json.JSONObject

// Official templates only. A similar ID on a proxy does not establish its capabilities.
// See docs/providers/openai-anthropic-google.md for the protocol and model references.
private val standard = listOf("low", "medium", "high")
private val extended = standard + listOf("xhigh", "max")
private val chatToolsWithoutThinking = setOf("gpt-6-luna", "gpt-6-sol")
private val claudeAdaptiveOnly = setOf(
    "claude-opus-5-5", "claude-fable-5-2", "claude-fable-5-1", "claude-fable-5",
    "claude-mythos-5-2", "claude-mythos-5-1", "claude-mythos-5"
)

/** null means unknown. The editor adds its own entry for the provider default. */
internal val Profile.globalEfforts: List<String>? get() {
    val id = model.trim()
    return when (access) {
        Access.OPENAI -> when (id) {
            in chatToolsWithoutThinking, "gpt-6.1-terra" -> listOf("none") + extended
            "gpt-6-astra", "gpt-6.1-sol", "gpt-6.2-astra", "gpt-6.2-sol", "gpt-6.3-astra" -> extended
            else -> null
        }
        Access.ANTHROPIC -> when (id) {
            in claudeAdaptiveOnly, "claude-sonnet-5-5", "claude-haiku-5-5", "claude-opus-5", "claude-sonnet-5",
            "claude-opus-4-8", "claude-opus-4-7" -> extended
            "claude-opus-4-6", "claude-sonnet-4-6", "claude-mythos-preview" -> standard + "max"
            else -> null
        }
        Access.GEMINI -> when (id) {
            "gemini-4-neon", "gemini-4-hydrogen" -> listOf("minimal") + standard + "xhigh"
            "gemini-4-carbon", "gemini-4-argon", "gemini-3-flash", "gemini-3-flash-preview",
            "gemini-3.1-flash-lite", "gemini-3.5-flash-lite", "gemini-3.5-flash", "gemini-3.6-flash" ->
                listOf("minimal") + standard
            "gemini-3.7-flash", "gemini-3.8-flash", "gemini-3.1-pro-preview" -> standard
            else -> null
        }
        else -> null
    }
}

internal fun Profile.validateGlobalModel(params: JSONObject) {
    val id = model.trim()
    if (access == Access.GEMINI) {
        require(id != "gemini-3-pro-preview") { "该预览模型已下线，请在列表中确认 gemini-3.1-pro-preview 的权限和费用" }
        require(id != "gemini-3.1-flash-lite-preview") { "该预览模型已下线，请在列表中确认 gemini-3.1-flash-lite 的权限和费用" }
    }
    val choices = globalEfforts ?: return
    val custom = when (protocol) {
        Protocol.CHAT -> {
            require(!params.has("reasoning")) { "Chat Completions 的推理强度请使用 reasoning_effort" }
            params.opt("reasoning_effort")
        }
        Protocol.RESPONSES -> {
            require(!params.has("reasoning_effort")) { "Responses 的推理强度请使用 reasoning.effort" }
            require(!params.has("reasoning") || params.optJSONObject("reasoning") != null) {
                "Responses 的 reasoning 应为 JSON 对象"
            }
            params.optJSONObject("reasoning")?.opt("effort")
        }
        Protocol.MESSAGES -> params.optJSONObject("output_config")?.opt("effort")
    }
    require(custom == null || reasoning.isBlank()) { "请勿在表单和自定义参数中重复填写推理强度" }
    require(custom == null || custom is String && custom.isNotBlank()) { "推理强度需填写有效的字符串" }
    val effort = custom as? String ?: reasoning.trim()
    require(effort.isEmpty() || effort in choices) {
        "当前模型的推理强度可留空，或选择 ${choices.joinToString("、")}"
    }

    when (access) {
        Access.OPENAI -> validateGpt6(id, effort, params)
        Access.ANTHROPIC -> validateClaude(id, effort, params)
        Access.GEMINI -> validateGemini(id, effort, choices, params)
        else -> Unit
    }
}

private fun Profile.validateGpt6(id: String, effort: String, params: JSONObject) {
    val chat = protocol == Protocol.CHAT
    if (chat && tools) {
        require(id in chatToolsWithoutThinking) { "当前模型调用工具需要 Responses，请切换接口协议" }
        require(effort == "none") { "请切换到 Responses，或把 Chat 工具调用的推理强度设为 none" }
    }
    if (effort != "none") {
        val include = params.optJSONArray("include")
        val logprobs = if (chat) params.has("logprobs") else include != null &&
            (0 until include.length()).any { include.opt(it) == "message.output_text.logprobs" }
        require(temperature == null && !logprobs &&
            listOf("temperature", "top_p", "top_logprobs").none(params::has)) {
            "此推理档不支持采样设置，请清空温度并移除 top_p、top_logprobs 和对数概率选项"
        }
    }
    if (id == "gpt-6.2-astra" || id == "gpt-6.2-sol") {
        require(params.opt("service_tier") != "flex") { "当前模型不支持 Flex，请移除 service_tier 中的 flex" }
    }
    if (id == "gpt-6.3-astra") {
        val config = params.optJSONObject("reasoning")
        require(params.opt("service_tier") != "ultrafast") { "当前模型不支持 Ultrafast，请移除 service_tier 中的 ultrafast" }
        require(config?.opt("mode") != "pro") { "当前模型不支持 Pro 模式，请移除 reasoning.mode 中的 pro" }
        require(config?.optJSONObject("experimental")?.has("persistent") != true) {
            "持久推理需要托管时钟工具和长任务支持，本版暂不支持"
        }
    }
}

private fun validateClaude(id: String, effort: String, params: JSONObject) {
    require(!params.has("reasoning")) { "Claude Messages 的推理强度请使用 output_config.effort" }
    if (!params.has("thinking")) return
    val thinking = requireNotNull(params.optJSONObject("thinking")) { "Claude 的 thinking 应为 JSON 对象" }
    val type = thinking.opt("type")
    val upToHigh = effort.isEmpty() || effort in standard
    val available = when (id) {
        in claudeAdaptiveOnly -> type == "adaptive"
        "claude-sonnet-5-5" -> type == "adaptive" || (type == "between_tools" && upToHigh)
        "claude-haiku-5-5", "claude-opus-5" -> type == "adaptive" || (type == "disabled" && upToHigh)
        "claude-sonnet-5", "claude-opus-4-8", "claude-opus-4-7" -> type == "adaptive" || type == "disabled"
        "claude-mythos-preview" -> type == "adaptive" || type == "enabled"
        "claude-opus-4-6", "claude-sonnet-4-6" -> type == "adaptive" || type == "enabled" || type == "disabled"
        else -> return
    }
    require(available) { "当前 Claude 型号或推理档不支持此 thinking.type，请移除 thinking 并使用默认设置" }
    if (type == "enabled") {
        val budget = (thinking.opt("budget_tokens") as? Number)?.toString()?.toLongOrNull()
        require(budget != null && budget >= 1024) { "Claude 手动思考需要至少 1024 的整数 budget_tokens" }
    } else {
        require(!thinking.has("budget_tokens")) { "只有手动思考模式 enabled 可以指定 budget_tokens" }
    }
}

private fun validateGemini(id: String, effort: String, choices: List<String>, params: JSONObject) {
    val google = params.optJSONObject("extra_body")?.optJSONObject("google") ?: return
    val thinking = google.optJSONObject("thinking_config") ?: return
    val level = thinking.opt("thinking_level")
    val budget = thinking.has("thinking_budget")
    require(effort.isEmpty() || (level == null && !budget)) {
        "请勿同时设置 Gemini 推理强度和 thinking_level 或 thinking_budget"
    }
    if (level != null) {
        require(!budget) { "Gemini 的 thinking_level 和 thinking_budget 只能设置一项" }
        // Gemini 4 maps OpenAI minimal to low. Its native thinking_level has no minimal value.
        val native = if (id.startsWith("gemini-4-")) choices - "minimal" else choices
        require(level is String && level.lowercase() in native) {
            "当前 Gemini 型号的 thinking_level 可选 ${native.joinToString("、")}"
        }
    }
}
