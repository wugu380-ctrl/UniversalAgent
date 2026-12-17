package ai.universal.agent.life

import ai.universal.agent.Draft
import java.util.Locale

/** Only the user's standalone, plain composer text may request a local preview. */
internal data class LocalCommand(
    val action: LifeAction? = null, val error: String? = null,
    val daily: DailyRequest? = null, val showDaily: Boolean = false, val viewFileIn: String? = null
) {
    companion object {
        private const val NAME = """([\p{L}\p{N}·+&_ -]{1,40}?)"""
        private val open = Regex("""^(?:(?:请)?(?:帮我)?(?:打开|启动|调起)\s*|/open\s+)$NAME[。！!]?$""")
        private val viewFile = Regex("""^(?:请)?(?:帮我)?用\s*(.*?)\s*打开文件[。！!]?$""", RegexOption.DOT_MATCHES_ALL)
        private val search = Regex("""^(?:(?:请)?(?:帮我)?(?:用|在)\s*$NAME\s*(?:中|里)?(?:搜索|查找|搜一下|搜)\s*[：:]?\s*|/search\s+(\S+)\s+)(.+)$""", RegexOption.DOT_MATCHES_ALL)
        private val share = Regex("""^(?:请)?(?:帮我)?(?:分享给|分享到|发到)\s*$NAME\s*[:：]\s*(.+)$""", RegexOption.DOT_MATCHES_ALL)
        private val aliases = mapOf(
            "nfc" to "nfc", "vpn" to "vpn", "wifiip" to "wifi_ip", "免打扰" to "do_not_disturb",
            "屏保" to "screensaver", "流量" to "data_usage", "旋转屏幕" to "auto_rotate", "键盘" to "hardware_keyboard",
            "wifi" to "wifi", "wlan" to "wifi", "无线网络" to "wifi",
            "蓝牙" to "bluetooth", "网络" to "network", "亮度" to "display", "显示" to "display",
            "护眼模式" to "night_display", "声音" to "sound", "音量" to "sound",
            "存储" to "storage", "电池" to "battery", "通知" to "notifications",
            "定位" to "location", "位置" to "location", "隐私" to "privacy", "语言" to "language",
            "日期" to "date_time", "投屏" to "cast", "关于本机" to "device_info",
            "关于平板" to "device_info", "关于手机" to "device_info", "设置" to "settings"
        )

        fun pageFor(name: String): SystemPages.Page? {
            val key = name.lowercase(Locale.ROOT).replace(Regex("""[\s-]"""), "")
            val short = key.removeSuffix("设置")
            return SystemPages.pages.firstOrNull { it.label == key || it.label == short }
                ?: (aliases[key] ?: aliases[short])?.let(SystemPages::find)
        }

        fun parse(draft: Draft): LocalCommand? {
            if (draft.forkAt != null || draft.files.isNotEmpty() || draft.sharedText.isNotEmpty()) return null
            val raw = draft.text.trim()
            if (raw in setOf("打开日常工具", "日常工具", "打开生活工具", "/daily")) return LocalCommand(showDaily = true)
            if (raw in setOf("应用连接", "打开应用连接", "应用列表", "打开应用列表", "查看应用列表",
                    "有哪些应用", "有哪些应用？", "/apps")) return LocalCommand()
            return try {
                DailyRequest.parse(raw)?.let { return LocalCommand(daily = it) }
                viewFile.matchEntire(raw)?.let {
                    val app = LifeAction(LifeAction.Kind.APP, it.groupValues[1].trim())
                    return LocalCommand(viewFileIn = app.text)
                }
                val action = when {
                    share.matches(raw) -> {
                        val (_, app, text) = requireNotNull(share.matchEntire(raw)).groupValues
                        LifeAction(LifeAction.Kind.APP, app.trim(), share = text)
                    }
                    search.matches(raw) -> {
                        val (_, app, alt, query) = requireNotNull(search.matchEntire(raw)).groupValues
                        LifeAction(LifeAction.Kind.APP, app.ifBlank { alt }.trim(), search = query)
                    }
                    open.matches(raw) -> {
                        val name = requireNotNull(open.matchEntire(raw)).groupValues[1].trim()
                        if (listOf("然后", "并", "之后", "如何", "怎么", "能否", "帮我", "一下再", "再帮", "给我", "搜索")
                                .any { it in name }) return null
                        pageFor(name)?.let { LifeAction(LifeAction.Kind.SETTINGS, it.id) }
                            ?: LifeAction(LifeAction.Kind.APP, name)
                    }
                    else -> return null
                }
                LocalCommand(action)
            } catch (error: IllegalArgumentException) {
                // A malformed local handoff must not fall through to the model.
                LocalCommand(error = error.message ?: "请检查应用名或内容")
            }
        }
    }
}
