package ai.universal.agent

// BigModel China has separate Chat Completions endpoints. Never infer the
// account's entitlement from a key prefix, a generic GLM ID, or another vendor.
private val glmVisual = setOf(
    "glm-5.4", "glm-5.3-flash", "glm-5.3-flashx", "glm-5v-turbo", "glm-4.6v",
    "glm-4.6v-flash", "glm-4.6v-flashx", "glm-4.1v-thinking-flashx", "glm-4.1v-thinking-flash", "glm-4v-flash"
)
private val glmFileModels = setOf("glm-5.4", "glm-5.3-flash", "glm-5.3-flashx")
private val glmAlwaysThinking = glmFileModels + setOf("glm-5.3", "glm-5.3-flashx-legal")
private val effortLevels = linkedMapOf("" to "服务商默认", "low" to "低", "high" to "高", "max" to "最高")
private val glm52Levels = linkedMapOf("" to "服务商默认", "none" to "关闭", "high" to "高", "max" to "最高")

internal fun isGlmVision(id: String) = id.lowercase() in glmVisual

internal val Profile.glmThinkingRequired get() =
    access?.isGlm == true && model.trim().lowercase() in glmAlwaysThinking

internal val Profile.glmEfforts: Map<String, String> get() = when {
    glmThinkingRequired -> effortLevels
    access?.isGlm == true && model.trim().equals("glm-5.2", true) -> glm52Levels
    else -> emptyMap()
}

internal val Profile.supportsPdfInput get() = when {
    access == Access.DEEPSEEK -> false
    access?.isGlm == true -> protocol == Protocol.CHAT && model.trim().lowercase() in glmFileModels
    access == null -> protocol != Protocol.CHAT
    access == Access.ANTHROPIC -> protocol == Protocol.MESSAGES
    access == Access.OPENAI || access == Access.TOKENHUB -> protocol == Protocol.RESPONSES
    else -> false
}

// The subscription is restricted to approved clients. Show documented IDs
// locally. No plan key is sent to a standard catalogue endpoint.
internal val Profile.previewGlmCatalog get() =
    access == Access.GLM_PLAN || (access == Access.GLM && apiKey.isBlank())
