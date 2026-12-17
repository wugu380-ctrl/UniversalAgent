package ai.universal.agent

import okhttp3.HttpUrl.Companion.toHttpUrl

// Paths are tied to the selected billing template. Never derive them from a model name.
// Stored profiles retain the original canonical URL. Catalog and balance use that URL.
internal val Access.messagesPath: String? get() = when (this) {
    Access.DEEPSEEK, Access.MIMO, Access.MIMO_PLAN, Access.MINIMAX, Access.MINIMAX_PLAN,
    Access.KIMI, Access.BAIDU, Access.SPARK, Access.SPARK_PLAN, Access.SPARK_CODING -> "/anthropic/v1"
    Access.QWEN, Access.QWEN_PLAN, Access.BAILIAN, Access.BAILIAN_PLAN, Access.BAILIAN_CODING -> "/apps/anthropic/v1"
    Access.GLM, Access.GLM_PLAN -> "/api/anthropic/v1"
    Access.ARK -> "/api/compatible/v1"
    Access.ARK_CODING -> "/api/coding/v1"
    Access.ARK_AGENT -> "/api/plan/v1"
    Access.KIMI_CODE -> "/coding/v1"
    Access.TENCENT_PLAN, Access.TENCENT_TEAM -> "/plan/anthropic/v1"
    Access.BAIDU_CODING -> "/anthropic/coding/v1"
    Access.BAIDU_PLAN -> "/anthropic/tokenplan/personal/v1"
    Access.BAIDU_TEAM -> "/anthropic/tokenplan/team/v1"
    Access.TOKENHUB, Access.ANTHROPIC -> "/v1"
    else -> null
}

internal fun Access.inferenceBase(protocol: Protocol): String {
    require(protocol in protocols) { "该接入方式未开放所选协议" }
    val path = when (protocol) {
        Protocol.MESSAGES -> requireNotNull(messagesPath)
        Protocol.RESPONSES -> when (this) {
            Access.SPARK, Access.SPARK_PLAN, Access.SPARK_CODING -> "/v1"
            Access.GLM, Access.GLM_PLAN -> "/api/v1"
            else -> null
        }
        Protocol.CHAT -> null
    }
    return if (path == null) url else url.toHttpUrl().newBuilder().encodedPath(path).build().toString()
}

internal val Profile.inferenceBase get() = access?.inferenceBase(protocol) ?: baseUrl.trim().trimEnd('/')
internal val Profile.catalogProtocol get() = protocol.takeIf { access == null }

internal val Profile.inferenceAuth get() = when {
    protocol != Protocol.MESSAGES -> auth
    access in setOf(Access.KIMI_CODE, Access.TOKENHUB, Access.TENCENT_PLAN, Access.BAIDU,
        Access.BAIDU_PLAN, Access.BAIDU_TEAM, Access.BAIDU_CODING, Access.TENCENT_TEAM,
        Access.SPARK, Access.SPARK_PLAN, Access.SPARK_CODING) -> Auth.API_KEY
    else -> auth
}

internal val Profile.inferenceUrl get() = inferenceBase + when (protocol) {
    Protocol.CHAT -> "/chat/completions"
    Protocol.RESPONSES -> "/responses"
    Protocol.MESSAGES -> "/messages"
}

// A developer key may authenticate against a different product even when the host matches.
internal val Access.sharedBillingPath get() = isMiniMax || isGlm

// No key or acknowledgment is written to disk. Edits invalidate only the edited configuration.
internal class PlanChecks {
    private val checked = mutableSetOf<String>()
    fun required(profile: Profile?) = profile != null && profile.access?.plan == true && profile.id !in checked
    fun accept(displayed: Profile, current: Profile?): Boolean {
        if (displayed != current || displayed.access?.plan != true) return false
        checked.add(displayed.id)
        return true
    }
    fun invalidate(id: String) { checked.remove(id) }
    fun clear() { checked.clear() }
}
internal val Access.codingOnly get() = this in setOf(Access.MIMO_PLAN, Access.TENCENT_CODING,
    Access.BAILIAN_CODING, Access.SPARK_CODING, Access.BAIDU_CODING)
internal val Access.localCatalogFirst get() = plan || this == Access.SPARK
internal val Access.requiresClientApproval get() = this == Access.GLM_PLAN || codingOnly
internal val Access.localTestOnly get() = requiresClientApproval || this == Access.QWEN_PLAN ||
    this == Access.BAILIAN_PLAN || this == Access.BAIDU_PLAN || this == Access.BAIDU_TEAM
internal val Access.noCatalogProbe get() = plan && this !in setOf(
    Access.QWEN_PLAN, Access.BAILIAN_PLAN, Access.MINIMAX_PLAN, Access.KIMI_CODE)

internal val Access.catalogNote get() = when {
    noCatalogProbe -> "从官方文档候选中选择或手填 ID。该套餐不探测在线列表。"
    localCatalogFirst -> "先显示本地参考型号。确认套餐或账户允许本应用接入后，可手动刷新在线列表。"
    else -> "可先看参考型号。粘贴密钥后自动获取列表，实际权限以账户为准。"
}

internal val Access.usageNote get() = when {
    this == Access.HUNYUAN -> "原混元平台已停服，请使用 TokenHub 并重新申请密钥。"
    this == Access.GLM_PLAN -> "当前官方工具名单未列出本应用。未获额外许可请只看参考项，使用标准 API。"
    codingOnly -> "套餐限指定编程工具和编程用途。本应用未获官方确认，日常任务请使用按量 API。"
    plan -> "订阅权限由服务商和账户决定。请确认本应用、当前任务及所选模型在许可范围内。"
    else -> "使用开发者平台的 API 额度，套餐、会员或赠送额度请在控制台核对。"
}
