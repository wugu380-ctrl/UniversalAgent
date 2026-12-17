package ai.universal.agent

import org.json.JSONObject

internal val Access.isArk get() = this == Access.ARK || this == Access.ARK_AGENT || this == Access.ARK_CODING
internal val Access.isKimi get() = this == Access.KIMI || this == Access.KIMI_CODE
internal val Access.isMiMo get() = this == Access.MIMO || this == Access.MIMO_PLAN
internal val Access.isQwen get() = this in setOf(Access.QWEN, Access.QWEN_PLAN, Access.BAILIAN,
    Access.BAILIAN_PLAN, Access.BAILIAN_CODING)

private val Profile.modelKey get() = model.trim().lowercase()
private val Profile.sparkX get() = access == Access.SPARK ||
    (access in setOf(Access.SPARK_PLAN, Access.SPARK_CODING) && modelKey.startsWith("spark-x"))
internal val Profile.textOnly get() = access == Access.TENCENT_CODING || sparkX
internal val Profile.usesSplitReasoning get() = protocol == Protocol.CHAT &&
    (access?.isMiniMax == true || access?.isQwen == true && modelKey.startsWith("minimax-"))
internal val Profile.binaryThinking get() = (protocol == Protocol.CHAT && sparkX) ||
    (protocol != Protocol.RESPONSES && access?.isMiMo == true)
private val Profile.fixedMiniMax get() = access?.isMiniMax == true &&
    modelKey in setOf("minimax-m4", "minimax-m3.1-flash", "minimax-internal-model")
private val Profile.kimiK3 get() = access?.isKimi == true &&
    modelKey.removePrefix("kimi-") in setOf("k3.1-pro", "k3.1-pro-highspeed", "k3", "k3-256k")
internal val Profile.omitSampling get() = when {
    protocol == Protocol.MESSAGES -> true
    access == Access.DEEPSEEK -> deepSeekEffort != "none"
    access?.isMiMo == true -> modelKey.startsWith("mimo-v2.6-") && reasoning.trim() != "none"
    else -> sparkX || fixedMiniMax || (access?.isMiniMax == true && modelKey == "minimax-m3")
}

private val qwenBudgetModels = setOf("qwen4-max", "qwen4-35b-a3b", "qwen3.8-max", "qwen3.8-flash", "qwen3.6-flash")

// A null result means that the platform has not published an exhaustive enum for this model.
internal val Profile.effortOptions: List<String>? get() = when {
    binaryThinking -> if (sparkX) listOf("none", "enabled", "auto") else listOf("none", "enabled")
    fixedMiniMax -> listOf("low", "medium", "high", "xhigh", "max")
    kimiK3 -> listOf("low", "high", "max")
    protocol == Protocol.RESPONSES && sparkX -> listOf("none", "low", "medium", "high", "max")
    protocol == Protocol.RESPONSES && access?.isMiMo == true ->
        listOf("none", "minimal", "low", "medium", "high", "xhigh", "max", "ultra")
    access?.isQwen == true && protocol == Protocol.CHAT && modelKey in qwenBudgetModels ->
        listOf("none", "minimal", "low", "medium", "high", "xhigh", "max")
    else -> globalEfforts
}

internal fun Profile.validatePlanKey() {
    val route = access ?: return
    val key = apiKey.trim()
    val matches = when {
        key.startsWith("sk-sp-") -> route in setOf(Access.QWEN_PLAN, Access.BAILIAN_PLAN,
            Access.BAILIAN_CODING, Access.TENCENT_CODING)
        key.startsWith("sk-tp-") -> route == Access.TENCENT_PLAN || route == Access.TENCENT_TEAM
        key.startsWith("tp-") || key.startsWith("ttp-") -> route == Access.MIMO_PLAN
        else -> true
    }
    require(matches) { "这类套餐密钥与当前入口不符。请核对发放平台、套餐和地域。" }
}

internal fun Profile.validateProviderOptions(params: JSONObject) {
    val route = access ?: return
    require(!textOnly || (!vision && !pdf)) { "该入口的当前模型只支持文本，请关闭图片和 PDF。" }
    require(!pdf || supportsPdfInput) { "该接口未启用内嵌 PDF 原文，请改用文本或 DOCX。" }
    require(!usesSplitReasoning || !params.has("reasoning_split")) { "应用已自动设置 reasoning_split。" }
    if (protocol == Protocol.RESPONSES) {
        require(!params.has("reasoning_effort")) { "Responses 请使用 reasoning.effort。" }
        require(!params.has("reasoning") || params.optJSONObject("reasoning") != null) { "reasoning 应为 JSON 对象。" }
        require(!params.has("max_tokens") && !params.has("max_completion_tokens")) { "Responses 请使用最大输出选项或 max_output_tokens。" }
    }
    if (protocol == Protocol.CHAT) {
        require(!params.has("max_output_tokens")) { "请在高级设置中填写 Chat 的最大输出长度。" }
    }
    if (binaryThinking) {
        require(!params.has("reasoning_effort") && params.optJSONObject("output_config")?.has("effort") != true) {
            "此接口使用 thinking.type，请使用思考模式选项。"
        }
        require(reasoning.isBlank() || !params.has("thinking")) { "请勿重复设置思考模式。" }
    }
    if (fixedMiniMax || kimiK3) {
        require(!params.has("thinking") || (!kimiK3 && params.optJSONObject("thinking")?.optString("type") != "disabled")) {
            "当前模型不能关闭思考，请移除 thinking 并使用推理强度选项。"
        }
    }
    require(!(route.isMiniMax && modelKey == "minimax-internal-model" && protocol == Protocol.CHAT)) {
        "此模型请使用 Messages 或 Responses。"
    }
    val custom = when (protocol) {
        Protocol.CHAT -> params.opt("reasoning_effort")
        Protocol.RESPONSES -> params.optJSONObject("reasoning")?.opt("effort")
        Protocol.MESSAGES -> params.optJSONObject("output_config")?.opt("effort")
    }
    require(custom == null || reasoning.isBlank()) { "请勿重复设置推理强度。" }
    if (globalEfforts == null) effortOptions?.let { choices ->
        require((custom == null && reasoning.isBlank()) || (custom ?: reasoning.trim()) in choices) {
            "请选择当前模型支持的推理档位，或恢复服务商默认。"
        }
    }
    if (route.isQwen && route.plan && modelKey == "auto") {
        require(!params.has("thinking_budget") && params.optJSONObject("thinking")?.has("budget_tokens") != true) {
            "auto 自动路由不支持指定思考预算。"
        }
    }
    if (route.isQwen && protocol == Protocol.CHAT && modelKey in qwenBudgetModels && params.has("thinking_budget")) {
        require(reasoning.isBlank() && custom == null) { "当前模型的 thinking_budget 与推理强度只能设置一项。" }
        if (modelKey.startsWith("qwen4") || modelKey.startsWith("qwen3.8")) {
            val min = if (modelKey.startsWith("qwen4")) 1 else 0
            val budget = params.opt("thinking_budget") as? Number
            require(budget?.toString()?.toIntOrNull()?.let { it in min..262144 } == true) {
                "thinking_budget 应为 $min 到 262144 的整数。"
            }
        }
    }
}
