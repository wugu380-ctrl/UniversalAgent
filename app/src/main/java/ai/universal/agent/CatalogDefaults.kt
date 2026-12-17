package ai.universal.agent

import ai.universal.agent.net.fallbackModel

// Reference choices as of 2026-12-13. See docs/provider-audit-0.2.1.md. Never merge
// these into an account's returned list, or create profiles on first launch.
internal val Access.referenceIds: List<String> get() = when (this) {
    Access.QWEN_PLAN -> listOf("auto", "qwen3.8-flash", "qwen4-max", "qwen3.8-max", "qwen3.7-max",
        "qwen3.7-plus", "qwen3.6-flash", "deepseek-v4.1-flash", "deepseek-v4.1-flash-1017",
        "deepseek-v4-pro", "deepseek-v4-pro-0813", "deepseek-v4-flash-0731", "glm-5.4", "glm-5.3", "glm-5.2")
    Access.QWEN -> listOf("qwen3.8-flash", "qwen3.8-max", "qwen4-max", "qwen3.7-plus")
    Access.BAILIAN -> listOf("qwen3.8-flash", "qwen4-max", "qwen3.8-max", "qwen3.7-plus")
    Access.BAILIAN_PLAN -> listOf("auto", "qwen4-max", "qwen3.8-max", "qwen3.8-flash", "qwen3.7-max",
        "qwen3.7-plus", "qwen3.6-flash", "deepseek-v4.1-flash", "deepseek-v4.1-flash-1017",
        "deepseek-v4-pro", "deepseek-v4-pro-0813", "deepseek-v4-flash-0731", "glm-5.4", "glm-5.3", "glm-5.2")
    Access.BAILIAN_CODING -> listOf("qwen3.7-plus", "qwen3.6-plus", "kimi-k2.5", "glm-5", "MiniMax-M2.5", "qwen3.5-plus")
    Access.GLM_PLAN -> listOf("glm-5.4", "glm-5.3", "glm-5.3-flash")
    Access.GLM -> listOf("glm-5.4", "glm-5.3", "glm-5.3-flash", "glm-5.3-flashx", "glm-5.3-flashx-legal",
        "glm-5.2", "glm-5.1", "glm-5-turbo", "glm-5", "glm-5v-turbo", "glm-4.7", "glm-4.7-flash",
        "glm-4.7-flashx", "glm-4.6", "glm-4.6v", "glm-4.6v-flash", "glm-4.6v-flashx", "glm-4.5-air",
        "glm-4.5-airx", "glm-4.5-flash", "glm-4.1v-thinking-flashx", "glm-4.1v-thinking-flash",
        "glm-4v-flash", "glm-4-flash-250414", "glm-4-flashx-250414")
    Access.DEEPSEEK -> listOf("deepseek-flash", "deepseek-v4-pro")
    Access.ARK -> listOf("doubao-seed-2-1-pro-260915", "doubao-seed-2-1-lite-260915", "doubao-seed-evolving",
        "doubao-seed-2-1-turbo-260628", "doubao-seed-2-0-mini-260428", "doubao-seed-2-0-lite-260428")
    Access.ARK_AGENT -> listOf("ark-code-latest", "doubao-seed-2.1-pro", "doubao-seed-2.1-lite",
        "doubao-seed-evolving", "doubao-seed-2.0-mini", "minimax-m4", "kimi-k3.1-pro", "kimi-k2.8-preview")
    Access.ARK_CODING -> listOf("ark-code-latest", "doubao-seed-2.1-pro", "doubao-seed-2.1-lite",
        "doubao-seed-evolving", "doubao-seed-2.0-mini", "deepseek-v4.1-flash", "glm-5.4",
        "kimi-k3.1-pro", "kimi-k2.8-preview")
    Access.MINIMAX -> listOf("MiniMax-M4", "MiniMax-M3.1-Flash", "MiniMax-M3")
    Access.MINIMAX_PLAN -> listOf("MiniMax-M4", "MiniMax-M3.1-Flash")
    Access.MIMO, Access.MIMO_PLAN -> listOf("mimo-v2.6-flash", "mimo-v2.6-pro", "mimo-v2.6-pro-ultraspeed")
    Access.KIMI -> listOf("kimi-k3.1-pro", "kimi-k3.1-pro-highspeed", "kimi-k3")
    Access.KIMI_CODE -> listOf("k3.1-pro", "k3.1-pro-highspeed", "kimi-for-coding", "kimi-for-coding-highspeed")
    Access.TENCENT_CODING -> listOf("tc-code-latest")
    Access.TENCENT_PLAN -> listOf("hy4-flash", "hy4", "tc-code-latest", "deepseek-v4.1-flash-1017",
        "deepseek-v4-pro-0813", "deepseek/deepseek-flash", "glm-5.4", "glm-5.3", "glm-5.3-flash",
        "kimi-k3.1-pro", "kimi-k3", "minimax-m4")
    // Only auto is available on Lite. Pro availability is configurable per key in Guangzhou.
    Access.TENCENT_TEAM -> listOf("auto", "hy4-flash", "hy4", "glm-5.4", "glm-5.3-flashx", "glm-5.3-flash",
        "glm-5.3", "glm-5.2", "kimi-k3.1-pro", "kimi-k3.1-pro-highspeed", "kimi-k3", "kimi-k2.7-code",
        "kimi-k2.7-code-highspeed", "kimi-k2.6", "minimax-m3.1-flash", "minimax-m4", "minimax-m3",
        "deepseek-v4.1-flash-1017", "deepseek-v4.1-flash", "deepseek-v4-pro", "deepseek-v4-pro-0813",
        "deepseek/deepseek-flash", "deepseek/deepseek-v4-pro-0813", "mimo-v2.6-pro", "mimo-v2.6-flash", "step-5")
    Access.TOKENHUB -> listOf("hy4-flash", "hy4", "deepseek-v4.1-flash-1017")
    Access.HUNYUAN -> emptyList()
    Access.SPARK_PLAN -> listOf("spark-x2.6", "xopglm52", "xopglm51", "xopglm5", "xopkimik26",
        "xopkimik25", "xopqwen35397b", "xopqwen36v35b", "xopqwen35v35b", "xop3qwencodernext", "xopglmv47flash")
    Access.SPARK_CODING -> listOf("astron-code-latest", "xsparkx2agent", "xsparkx2", "xsparkx2flash", "auto",
        "xopglm52", "xopglm51", "xopglm5", "xopdeepseekv4pro", "xopdeepseekv4flash", "xopdeepseekv32",
        "xopkimik26", "xopkimik25", "xminimaxm25", "xopqwen35397b", "xopqwen36v35b", "xopqwen35v35b",
        "xop3qwencodernext", "xopglmv47flash", "xopkimi27code")
    Access.SPARK -> listOf("spark-x2.6", "spark-x2.6-4b", "spark-x2.6-preview")
    Access.BAIDU_PLAN -> listOf("qianfan-code-latest", "glm-5.3", "glm-5.3-flash",
        "ernie-5.5-flash-preview", "ernie-light-dt-1.0", "deepseek-v4.1-flash-1017")
    Access.BAIDU_TEAM -> listOf("ernie-5.5-flash-preview", "ernie-light-dt-1.0", "deepseek-v4.1-flash-1017",
        "deepseek-v4-pro-0813", "glm-5.3", "glm-5.3-flash")
    Access.BAIDU_CODING -> listOf("qianfan-code-latest", "deepseek-v4-pro", "glm-5.1")
    Access.BAIDU -> listOf("ernie-5.1", "ernie-5.5-flash-preview", "deepseek-v4-pro")
    Access.OPENAI -> listOf("gpt-6-luna", "gpt-6.3-astra", "gpt-6.2-sol", "gpt-6.1-terra")
    Access.ANTHROPIC -> listOf("claude-sonnet-5-5", "claude-opus-5-5", "claude-haiku-5-5", "claude-fable-5-2")
    Access.GEMINI -> listOf("gemini-4-carbon", "gemini-4-neon", "gemini-4-hydrogen", "gemini-3.8-flash")
}

internal fun Access.referenceModels() = referenceIds.map { fallbackModel(it, this) }

// Keep templates and accounts separate even when providers share a hostname.
// Do not use Profile.id (one per model) or compare API keys alone.
internal fun Profile.sameAccount(other: Profile): Boolean =
    accessId == other.accessId && auth == other.auth &&
        baseUrl.trim().trimEnd('/') == other.baseUrl.trim().trimEnd('/') &&
        apiKey.trim() == other.apiKey.trim() && headers.trim() == other.headers.trim()

internal fun Profile.newModelDraft() = Profile(provider = provider, baseUrl = baseUrl,
    apiKey = apiKey, protocol = protocol, auth = auth, headers = headers,
    accessId = accessId, timeout = timeout)

internal fun List<Profile>.newModels(imports: List<Profile>): List<Profile> {
    val additions = mutableListOf<Profile>()
    for (profile in imports) {
        fun duplicate(other: Profile) = profile.model == other.model && profile.sameAccount(other)
        if (none(::duplicate) && additions.none(::duplicate)) additions.add(profile)
    }
    return additions
}
