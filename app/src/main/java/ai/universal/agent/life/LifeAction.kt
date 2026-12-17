package ai.universal.agent.life

import ai.universal.agent.ToolSpec
import org.json.JSONObject
import java.net.URLEncoder
import java.time.DateTimeException
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.format.ResolverStyle
import java.time.format.TextStyle
import java.util.Locale

private const val MAX_QUERY = 200
private const val MAX_TITLE = 120
private const val MAX_LOCATION = 200
internal const val MAX_SHARE_TEXT = 64_000
private const val MAX_MINUTES = 10_080

// Only the person reviewing a card may choose a destination. A model supplies just the query.
internal enum class MapTarget(val title: String, val packageName: String?) {
    SYSTEM("系统地图", null),
    AMAP("高德地图", "com.autonavi.minimap"),
    BAIDU("百度地图", "com.baidu.BaiduMap")
}

private val localFormat = DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm", Locale.ROOT)
    .withResolverStyle(ResolverStyle.STRICT)

private fun checkText(value: String, field: String, limit: Int, multiline: Boolean = false) {
    require(value.isNotBlank()) { "请填写$field" }
    require(value.length <= limit) { "${field}最多 $limit 个字符" }
    require(value.none { c ->
        c in '\u202A'..'\u202E' || c in '\u2066'..'\u2069' ||
            (c.isISOControl() && !(multiline && c in "\r\n\t")) ||
            (!multiline && (c == '\u2028' || c == '\u2029'))
    }) { "请移除${field}中的特殊控制字符" }
}

/** A draft contains data only. No package, component, Android action or arbitrary URI is accepted. */
data class LifeAction(
    val kind: Kind,
    val text: String,
    val event: Event? = null,
    val search: String? = null,
    val share: String? = null
) {
    enum class Kind(val tool: String, val label: String) {
        MAP("prepare_map", "地图查找"),
        CALENDAR("prepare_calendar", "日历草稿"),
        SHARE("prepare_share", "分享草稿"),
        APP("prepare_app", "选择应用"),
        SETTINGS("prepare_settings", "系统设置"),
        ALARM("prepare_alarm", "闹钟预览"),
        TIMER("prepare_timer", "倒计时预览")
    }

    /** Persist the original zone so opening history during travel does not move the event. */
    data class Event(
        val start: String,
        val durationMinutes: Int,
        val location: String,
        val zone: ZoneId
    ) {
        val begin: ZonedDateTime
        val end: ZonedDateTime

        init {
            if (location.isNotEmpty()) checkText(location, "地点", MAX_LOCATION)
            require(durationMinutes in 1..MAX_MINUTES) { "时长应为 1 至 10080 分钟的整数" }
            val local = try {
                LocalDateTime.parse(start, localFormat)
            } catch (_: DateTimeException) {
                throw IllegalArgumentException("请填写有效的日期和时间，格式为 年-月-日 时:分")
            }
            require(start.length == 16 && local.year in 1..9999) { "请使用四位年份与两位月、日、时、分" }
            val offsets = zone.rules.getValidOffsets(local)
            require(offsets.size == 1) { "此时间处于时区切换时段，请另选明确的时间" }
            begin = ZonedDateTime.ofStrict(local, offsets.single(), zone)
            end = begin.plusMinutes(durationMinutes.toLong())
            require(end.year <= 9999) { "结束时间超出日历范围" }
        }

        internal val endText: String get() = end.format(localFormat)
        internal fun timingHint(now: Instant): String {
            val today = now.atZone(zone).toLocalDate()
            val weekday = begin.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.CHINA)
            return when {
                begin.toInstant().isBefore(now) -> "$weekday · 开始时间已过，请核对日期。"
                begin.toLocalDate() == today -> "今天 · $weekday"
                begin.toLocalDate() == today.plusDays(1) -> "明天 · $weekday"
                else -> weekday
            }
        }
        override fun toString(): String = "Event()"
    }

    init {
        require((kind == Kind.CALENDAR) == (event != null))
        require(search == null && share == null || kind == Kind.APP && (search == null || share == null))
        when (kind) {
            Kind.MAP -> checkText(text, "搜索地点", MAX_QUERY)
            Kind.CALENDAR -> checkText(text, "日程名称", MAX_TITLE)
            Kind.SHARE -> checkText(text, "分享内容", MAX_SHARE_TEXT, multiline = true)
            Kind.APP -> {
                checkText(text, "应用名", 60)
                require(text.any(Char::isLetterOrDigit) &&
                    text.none { it in ":/\\#?=;@" || it.category == CharCategory.FORMAT } &&
                    !Regex("""[A-Za-z][A-Za-z0-9_]*(\.[A-Za-z0-9_]+)+""").matches(text.trim())
                ) { "请使用应用的显示名称" }
                search?.let { checkText(it, "关键词", MAX_QUERY) }
                share?.let { checkText(it, "分享内容", MAX_SHARE_TEXT, multiline = true) }
            }
            Kind.SETTINGS -> requireNotNull(SystemPages.find(text)) { "不支持此设置页面" }
            Kind.ALARM -> requireNotNull(ClockInput.alarm(text))
            Kind.TIMER -> requireNotNull(ClockInput.seconds(text))
        }
    }

    val label: String get() = when {
        search != null -> "应用内搜索"
        share != null -> "指定应用分享"
        else -> kind.label
    }

    val headline: String get() = when (kind) {
        Kind.SETTINGS -> requireNotNull(SystemPages.find(text)).label
        Kind.APP -> when {
            search != null -> "$text · $search"
            share != null -> "$text · $share"
            else -> text
        }
        else -> text
    }

    internal fun mapUri(target: MapTarget = MapTarget.SYSTEM): String {
        require(kind == Kind.MAP)
        val query = URLEncoder.encode(text, "UTF-8").replace("+", "%20")
        return when (target) {
            MapTarget.SYSTEM -> "geo:0,0?q=$query"
            MapTarget.AMAP -> "androidamap://poi?sourceApplication=Universal%20Agent&keywords=$query&dev=0"
            MapTarget.BAIDU -> "baidumap://map/place/search?query=$query&src=andr.universal.agent"
        }
    }

    internal fun copyText(): String = if (event == null) text else buildString {
        appendLine(text)
        append(event.start).append(" 至 ").append(event.endText).append("（").append(event.zone.id).append("）")
        if (event.location.isNotEmpty()) append('\n').append(event.location)
    }

    fun encode(): JSONObject {
        val args = JSONObject()
        when (kind) {
            Kind.MAP -> args.put("query", text)
            Kind.SHARE -> args.put("text", text)
            Kind.SETTINGS -> args.put("page", text)
            Kind.ALARM -> args.put("time", text)
            Kind.TIMER -> args.put("seconds", requireNotNull(ClockInput.seconds(text)))
            Kind.APP -> {
                args.put("app", text)
                search?.let { args.put("query", it) }
                share?.let { args.put("share_text", it) }
            }
            Kind.CALENDAR -> with(requireNotNull(event)) {
                args.put("title", text).put("start", start).put("duration_minutes", durationMinutes)
                if (location.isNotEmpty()) args.put("location", location)
            }
        }
        return JSONObject().put("tool", kind.tool).put("args", args).apply {
            event?.let { put("zone", it.zone.id) }
        }
    }

    companion object {
        fun decode(obj: JSONObject): LifeAction? = runCatching {
            val tool = obj.stringField("tool")
            val zone = if (tool == Kind.CALENDAR.tool) {
                obj.onlyKeys("tool", "args", "zone")
                ZoneId.of(obj.stringField("zone"))
            } else {
                obj.onlyKeys("tool", "args")
                ZoneId.systemDefault()
            }
            LifeTools.prepareInZone(tool, requireNotNull(obj.optJSONObject("args")), zone)
        }.getOrNull()
    }

    override fun toString(): String = "LifeAction($kind)"
}

private fun JSONObject.stringField(key: String) = requireNotNull(opt(key) as? String)
private fun JSONObject.onlyKeys(vararg allowed: String) = require(keys().asSequence().all { it in allowed })

/** No external side effects. Only the user's explicit confirmation in the editor can launch an app. */
internal object LifeTools {
    val specs = listOf(
        ToolSpec(LifeAction.Kind.MAP.tool,
            "Prepare an editable place search card when the user asks to find a location on a map. " +
                "Use a place name or street address. No lookup, routing or location access occurs.",
            """{"type":"object","properties":{"query":{"type":"string","minLength":1,"maxLength":$MAX_QUERY}},"required":["query"],"additionalProperties":false}"""),
        ToolSpec(LifeAction.Kind.CALENDAR.tool,
            "Prepare an editable calendar draft only when requested. Use local_time for relative dates. " +
                "Use device local time in yyyy-MM-dd HH:mm, duration in minutes. Ask for missing or ambiguous times. " +
                "The user must review and save in their calendar. Never claim it was added.",
            """{"type":"object","properties":{"title":{"type":"string","minLength":1,"maxLength":$MAX_TITLE},"start":{"type":"string","description":"Device local yyyy-MM-dd HH:mm"},"duration_minutes":{"type":"integer","minimum":1,"maximum":$MAX_MINUTES},"location":{"type":"string","maxLength":$MAX_LOCATION}},"required":["title","start","duration_minutes"],"additionalProperties":false}"""),
        ToolSpec(LifeAction.Kind.SHARE.tool,
            "Prepare editable plain text for the Android share sheet only when the user asks to share. " +
                "Include only the requested text. The user picks the recipient. Nothing has been sent.",
            """{"type":"object","properties":{"text":{"type":"string","minLength":1,"maxLength":$MAX_SHARE_TEXT}},"required":["text"],"additionalProperties":false}"""),
        ToolSpec(LifeAction.Kind.APP.tool,
            "Prepare a local picker for a requested app by display name, never a package or URL. " +
                "Omit both optional fields to launch only, or provide just query for in-app search, " +
                "or just share_text for sharing the requested text. Never specify a recipient. " +
                "No app list, result or delivery status is available. User reviews and selects the actual target. " +
                "For step-by-step screen interaction use open_app instead if enabled.",
            """{"type":"object","properties":{"app":{"type":"string","minLength":1,"maxLength":60},"query":{"type":"string","minLength":1,"maxLength":$MAX_QUERY},"share_text":{"type":"string","minLength":1,"maxLength":$MAX_SHARE_TEXT}},"required":["app"],"additionalProperties":false}"""),
        settings(SystemPages.pages.map { it.id }),
        ToolSpec(LifeAction.Kind.ALARM.tool,
            "Preview the NEXT occurrence of a local 24-hour alarm on explicit request. Use local_time first. " +
                "No repeating or later dates. Ask if ambiguous. Only the user may confirm, nothing has been set.",
            """{"type":"object","properties":{"time":{"type":"string","description":"24-hour HH:mm"}},"required":["time"],"additionalProperties":false}"""),
        ToolSpec(LifeAction.Kind.TIMER.tool,
            "Preview a countdown only on user request. Duration in whole seconds. Nothing has started.",
            """{"type":"object","properties":{"seconds":{"type":"integer","minimum":1,"maximum":86400}},"required":["seconds"],"additionalProperties":false}""")
    )

    private fun settings(pages: List<String>) = ToolSpec(LifeAction.Kind.SETTINGS.tool,
        "Offer a review card to open an Android settings page on request. Cannot read or change settings.",
        """{"type":"object","properties":{"page":{"type":"string","enum":${org.json.JSONArray(pages)}}},"required":["page"],"additionalProperties":false}""")

    fun available(capabilities: LifeCapabilities): List<ToolSpec> = specs.mapNotNull { spec ->
        when (spec.name) {
            LifeAction.Kind.SETTINGS.tool -> capabilities.pages.takeIf { it.isNotEmpty() }?.let(::settings)
            else -> spec.takeIf { spec.name in capabilities.tools }
        }
    }

    fun prepare(name: String, args: JSONObject): LifeAction = prepareInZone(name, args, ZoneId.systemDefault())

    internal fun prepareInZone(name: String, args: JSONObject, zone: ZoneId): LifeAction {
        val kind = requireNotNull(LifeAction.Kind.entries.find { it.tool == name })
        return when (kind) {
            LifeAction.Kind.ALARM -> {
                args.onlyKeys("time")
                LifeAction(kind, args.stringField("time"))
            }
            LifeAction.Kind.TIMER -> {
                args.onlyKeys("seconds")
                val seconds = args.opt("seconds")
                require(seconds is Int || seconds is Long)
                val duration = (seconds as Number).toLong()
                require(duration in 1L..86400L)
                LifeAction(kind, ClockInput.duration(duration.toInt()))
            }
            LifeAction.Kind.APP -> {
                args.onlyKeys("app", "query", "share_text")
                LifeAction(kind, args.stringField("app"),
                    search = if (args.has("query")) args.stringField("query") else null,
                    share = if (args.has("share_text")) args.stringField("share_text") else null)
            }
            LifeAction.Kind.SETTINGS -> {
                args.onlyKeys("page")
                LifeAction(kind, args.stringField("page"))
            }
            LifeAction.Kind.MAP -> {
                args.onlyKeys("query")
                LifeAction(kind, args.stringField("query"))
            }
            LifeAction.Kind.SHARE -> {
                args.onlyKeys("text")
                LifeAction(kind, args.stringField("text"))
            }
            LifeAction.Kind.CALENDAR -> {
                args.onlyKeys("title", "start", "duration_minutes", "location")
                val minutes = args.opt("duration_minutes")
                require(minutes is Int || minutes is Long)
                val duration = (minutes as Number).toLong()
                require(duration in 1L..MAX_MINUTES.toLong())
                val location = if (args.has("location")) args.stringField("location") else ""
                LifeAction(kind, args.stringField("title"),
                    LifeAction.Event(args.stringField("start"), duration.toInt(), location, zone))
            }
        }
    }
}
