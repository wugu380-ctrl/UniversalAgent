package ai.universal.agent.device

import java.security.MessageDigest
import java.text.Normalizer

/** Only id, label and actions may be presented to the model. A path is local to one scan. */
data class ScreenNode(
    val id: Int,
    val label: String,
    val actions: List<String>,
    internal val path: List<Int> = emptyList()
) {
    override fun toString() = "ScreenNode(id=$id)"
}

data class ScreenSnapshot(
    val packageName: String,
    val windowId: Int,
    val nodes: List<ScreenNode>,
    private val fingerprint: String = ""
) {
    override fun toString() = "ScreenSnapshot(windowId=$windowId)"

    internal fun target(previous: ScreenSnapshot, id: Int, action: String, text: String): ScreenNode? {
        if (this != previous || fingerprint.isEmpty()) return null
        if (action == "input") {
            if (!ScreenPolicy.acceptsInput(text)) return null
        } else if (text.isNotEmpty()) return null
        return nodes.singleOrNull { it.id == id && action in it.actions }
    }
}

/** Temporary, in-process observations. Never put these in logs, history, or network payloads. */
internal data class Observation(
    val path: List<Int>,
    val identity: String = "",
    val text: String = "",
    val description: String = "",
    val hint: String = "",
    val metadata: String = "",
    val editable: Boolean = false,
    val showingHint: Boolean = false,
    val capabilities: List<String> = emptyList()
) {
    override fun toString() = "Observation(path=$path)"
    val hasDraft get() = editable && text.isNotEmpty() && !(showingHint && text == hint)
}

internal object ScreenPolicy {
    const val MAX_VISITS = 256
    private const val MAX_LABEL = 100
    private const val MAX_OUTPUT = 48
    private val hidden = Regex("""[\p{Cc}\p{Cf}\p{Cs}\p{Zl}\p{Zp}]""")
    private val separator = Regex("""[\s\p{Z}_\-.:·]+""")
    private val sensitive = Regex(
        """密码|密碼|口令|验证码|驗證碼|动态码|安全码|密钥|助记词|身份认证|身份證|身份证|银行卡|""" +
            """登录|登入|授权|人脸识别|指纹验证|支付|付款|收款码|转账|转帐|结算|""" +
            """password|passcode|passkey|verificationcode|securitycode|onetimecode|apikey|""" +
            """authtoken|accesstoken|privatekey|bearer[a-z0-9]|login|signin|payment|checkout|""" +
            """bankcard|creditcard|debitcard|wiretransfer|biometric|authenticator|twofactor"""
    )
    private val secret = Regex(
        """(?:^|[^a-z])(?:pin|otp|cvv|cvc|2fa|totp|pwd|token)(?:$|[^a-z])|""" +
            """sk-[a-z0-9_-]{8,}|[a-z0-9_-]{40,}|[\w.+-]{1,64}@[\w.-]{1,128}\.\w+"""
    )
    private val dangerous = Regex(
        """发送|發送|提交|发布|分享|转发|删除|移除|清空|清除|重置|还原|恢复出厂|取消订阅|""" +
            """保存|确定|确认|同意|接受|允许|授权|完成|安装|卸载|下载|开通|购买|下单|订阅|""" +
            """支付|转账|充值|提现|拨打|通话|呼叫|重启|关机|注销|退出|""" +
            """send|submit|publish|share|forward|delete|remove|clear|reset|erase|save|""" +
            """confirm|accept|agree|allow|grant|authorize|install|download|purchase|buy|order|""" +
            """subscribe|checkout|transfer|withdraw|call|dial|restart|shutdown|logout|signout"""
    )
    private val shortAction = Regex("""(?:^|[^a-z])(?:ok|yes|done|pay|post)(?:$|[^a-z])""")
    private val longNumber = Regex("""\d{9,}|(?:\d[ -]?){11}""")
    private val otp = Regex("""[0-9]{6}""")

    private fun clean(value: String) =
        Normalizer.normalize(value, Normalizer.Form.NFKC).lowercase().replace(hidden, "")

    private fun privateData(value: String): Boolean {
        val plain = clean(value)
        val compact = plain.replace(separator, "")
        return sensitive.containsMatchIn(compact) || secret.containsMatchIn(plain) ||
            longNumber.containsMatchIn(plain) || otp.matches(plain.trim())
    }

    fun acceptsInput(text: String): Boolean = text.length in 1..200 && text.isNotBlank() &&
        !hidden.containsMatchIn(text) && !privateData(text)

    private fun risky(value: String): Boolean {
        val plain = clean(value)
        return dangerous.containsMatchIn(plain.replace(separator, "")) || shortAction.containsMatchIn(plain)
    }

    private fun List<Int>.under(parent: List<Int>) =
        size >= parent.size && subList(0, parent.size) == parent

    fun snapshot(pkg: String, window: Int, rows: List<Observation>): ScreenSnapshot? {
        if (window < 0 || rows.isEmpty() || rows.size > MAX_VISITS) return null
        val digest = MessageDigest.getInstance("SHA-256")
        val riskyPaths = mutableSetOf<List<Int>>()
        val editors = rows.filter { it.editable }.map { it.path }
        val drafts = rows.filter { it.hasDraft }.map { it.text }
        var remaining = 64_000
        // Check the entire page, even nodes that won't fit in the preview. Include geometry,
        // identity and hidden drafts in equality without keeping their original values.
        for (row in rows) {
            val fields = listOf(row.text, row.hint, row.description, row.metadata)
            remaining -= fields.sumOf { it.length }
            if (remaining < 0) return null
            if (fields.any { it.length > 4096 || privateData(it) }) return null
            if (fields.any(::risky)) riskyPaths.add(row.path)
            for (value in fields + listOf(row.path.toString(), row.identity, row.editable.toString(),
                row.showingHint.toString(), row.capabilities.toString())) {
                val bytes = value.toByteArray()
                digest.update(bytes.size.toString().toByteArray())
                digest.update(':'.code.toByte())
                digest.update(bytes)
            }
        }
        fun label(row: Observation): String = when {
            row.hasDraft -> "输入框（已有内容）"
            row.editable -> row.hint.ifBlank { "空白输入框" }
            drafts.any { it in row.text || it in row.description } -> ""
            else -> listOf(row.text, row.description).filter { it.isNotBlank() }.distinct().joinToString(" · ")
        }.replace(hidden, " ").trim()

        val nodes = mutableListOf<ScreenNode>()
        val merged = mutableSetOf<List<Int>>()
        for (row in rows) {
            if (row.path in merged || editors.any { row.path != it && row.path.under(it) }) continue
            val blocked = riskyPaths.any { it.under(row.path) || row.path.under(it) }
            var name = label(row)
            // A list row often handles the click while a single, non-interactive child holds
            // the title. Never infer a target from a group with multiple labels or controls.
            if (!blocked && "click" in row.capabilities && row.text.isBlank() && row.description.isBlank()) {
                val children = rows.filter { it.path != row.path && it.path.under(row.path) }
                if (children.none { it.editable || it.capabilities.isNotEmpty() }) {
                    children.singleOrNull { label(it).isNotEmpty() }?.let { title ->
                        val titleText = label(title)
                        if (titleText.length <= MAX_LABEL) {
                            name = titleText
                            merged.add(title.path)
                        }
                    }
                }
            }
            val actions = row.capabilities.filter { action ->
                when (action) {
                    "click" -> !blocked && name.length in 1..MAX_LABEL && editors.none { it.under(row.path) }
                    "input" -> !blocked && row.editable && !row.hasDraft && name.length <= MAX_LABEL
                    "scroll_forward", "scroll_backward" -> !row.editable
                    else -> false
                }
            }
            if (name.isBlank() && actions.isEmpty()) continue
            val label = when {
                name.isBlank() -> "可滚动区域"
                name.length > MAX_LABEL -> name.take(MAX_LABEL - 1).dropLastWhile { it.isHighSurrogate() } + "…"
                else -> name
            }
            nodes.add(ScreenNode(nodes.size + 1, label, actions, row.path))
            if (nodes.size == MAX_OUTPUT) break
        }
        if (nodes.isEmpty()) return null
        return ScreenSnapshot(pkg, window, nodes, java.util.Base64.getEncoder().encodeToString(digest.digest()))
    }
}
