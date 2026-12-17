package ai.universal.agent.life

import ai.universal.agent.device.AppCatalog
import java.time.LocalDate
import java.time.LocalDateTime
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** Only reviewed fields cross into another app. No component names or raw intents in commands. */
internal enum class Daily(val title: String, val example: String, val field: String? = null) {
    ALARM("设置闹钟", "设早上七点半的闹钟", "时间（24 小时制，时:分）"),
    TIMER("开始倒计时", "倒计时 10 分钟", "时长（时:分:秒）"),
    ALARMS("闹钟列表", "打开闹钟列表"),
    TIMERS("计时器列表", "打开计时器列表"),
    MAP("地图查找", "地图查找 西湖博物馆", "地点或地址"),
    CALENDAR("新建日程", "新建日程：周末看展", "日程标题"),
    SEARCH("网页搜索", "网页搜索 附近的展览", "搜索词"),
    WEB("打开网页", "打开网页 https://example.org/", "HTTPS 网址"),
    PHOTO("相机拍照", "打开拍照模式"),
    VIDEO("相机录像", "打开录像模式"),
    GALLERY("相册", "打开系统相册"),
    FILES("文件管理", "打开系统文件管理"),
    DOWNLOADS("下载记录", "打开下载记录"),
    CALCULATOR("计算器", "打开系统计算器"),
    CONTACT("新建联系人", "新建联系人：小王", "姓名"),
    DIAL("拨号盘", "拨号 10086", "电话号码"),
    SMS("短信草稿", "短信草稿：稍后见", "短信正文"),
    EMAIL("邮件草稿", "邮件草稿：请查收会议记录", "邮件正文"),
    WALLPAPER("选择壁纸", "打开壁纸选择");

    val hint: String get() = when (this) {
        ALARM -> "只设下一次响铃。确认后时钟可能立即创建闹钟，请在时钟内核对。"
        TIMER -> "支持 1 秒到 24 小时。确认后时钟可能立即开始计时。"
        DIAL -> "只填入号码，是否拨出由你决定。"
        SMS, EMAIL -> "只交给你选择的应用。收件人由你填写，发送前请核对正文。"
        CONTACT, CALENDAR -> "只打开编辑页，请在应用里补全资料并保存。"
        SEARCH, MAP, WEB -> "仅传入下方内容，所选应用可能联网。"
        PHOTO, VIDEO -> "只打开相机模式，由你操作快门。不会把影像交给模型。"
        else -> "只打开所选页面，不携带对话内容。"
    }

    fun error(value: String): String? = when (this) {
        ALARM -> if (ClockInput.alarm(value) == null) "请填写有效时间，例如 07:30" else null
        TIMER -> if (ClockInput.seconds(value) == null) "请填写有效时长，例如 00:10:00" else null
        SMS, EMAIL -> if (!AppCatalog.validText(value) || value.length > 4000) "请填写 1 至 4000 个字符" else null
        DIAL -> if (Regex("""\+?[0-9]{3,15}""").matches(value)) null else "请填写 3 至 15 位数字，可带国际区号"
        WEB -> if (webAddress(value) != null) null else "请填写完整 HTTPS 网址，不含账号或密码"
        SEARCH, MAP, CONTACT, CALENDAR -> if (!AppCatalog.validSearch(value)) "请填写 1 至 200 个字符的单行内容" else null
        else -> if (value.isEmpty()) null else "此入口不接收参数"
    }

    companion object {
        fun webAddress(value: String): String? {
            if (value.length !in 9..2048 || !value.startsWith("https://") ||
                value.any { it.isWhitespace() || it.isISOControl() || it == '\\' || it.category == CharCategory.FORMAT } ||
                '@' in value.removePrefix("https://").substringBefore('/').substringBefore('?').substringBefore('#')
            ) return null
            return value.toHttpUrlOrNull()?.takeIf { it.isHttps && it.username.isEmpty() && it.password.isEmpty() }?.toString()
        }
    }
}

internal data class DailyRequest(val action: Daily, val value: String = "", val day: LocalDate? = null) {
    fun error(now: LocalDateTime): String? = action.error(value) ?: when {
        day != null && (action != Daily.ALARM || ClockInput.next(value, now) != day) ->
            "时钟只支持下一次响铃，无法指定这一天。请更改时间或改用日历。"
        else -> null
    }

    override fun toString() = "DailyRequest($action)"

    companion object {
        private val entries = mapOf(
            "打开闹钟" to Daily.ALARMS, "打开计时器" to Daily.TIMERS, "打开下载管理" to Daily.DOWNLOADS,
            "打开拨号盘" to Daily.DIAL, "打开录像" to Daily.VIDEO, "打开拍照" to Daily.PHOTO,
            "打开短信草稿" to Daily.SMS, "打开邮件草稿" to Daily.EMAIL, "新建短信" to Daily.SMS,
            "新建邮件" to Daily.EMAIL, "打开壁纸" to Daily.WALLPAPER, "打开倒计时" to Daily.TIMERS
        ) + Daily.entries.filter { it.field == null }.associateBy { it.example }

        fun parse(raw: String): DailyRequest? {
            val s = raw.removePrefix("请").removePrefix("帮我").trimStart()
            entries[s.trimEnd('。', '！', '!')]?.let { return DailyRequest(it) }
            ClockInput.parse(s)?.let { return it }
            for (task in Daily.entries) {
                if (task.field == null || task == Daily.ALARM || task == Daily.TIMER) continue
                val keyword = if (task == Daily.DIAL) "拨号" else task.title
                if (s == keyword) return DailyRequest(task)
                if (!s.startsWith(keyword)) continue
                val after = s.removePrefix(keyword)
                val direct = when (task) {
                    Daily.DIAL -> after.first() in "+#*0123456789（("
                    Daily.WEB -> "://" in after || after.startsWith("www.")
                    else -> false
                }
                if (!after.first().isWhitespace() && after.first() !in "：:，," && !direct) continue
                val rest = after.trimStart()
                val value = if (rest.firstOrNull() in listOf('：', ':', '，', ',')) rest.drop(1).trimStart() else rest
                val error = task.error(value)
                require(error == null) { error.orEmpty() }
                return DailyRequest(task, value)
            }
            return null
        }
    }
}
