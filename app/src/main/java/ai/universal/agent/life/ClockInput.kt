package ai.universal.agent.life

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.ResolverStyle
import java.util.Locale

/** The public clock contract supports the next occurrence, not an arbitrary date. */
internal object ClockInput {
    private val hhmm = DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT).withResolverStyle(ResolverStyle.STRICT)
    fun alarm(value: String): LocalTime? = runCatching { LocalTime.parse(value, hhmm) }.getOrNull()
    fun next(value: String, now: LocalDateTime): LocalDate? = alarm(value)?.let {
        if (it.isAfter(now.toLocalTime())) now.toLocalDate() else now.toLocalDate().plusDays(1)
    }

    fun duration(seconds: Int): String {
        require(seconds in 1..86400)
        return "%02d:%02d:%02d".format(Locale.ROOT, seconds / 3600, seconds / 60 % 60, seconds % 60)
    }

    fun seconds(value: String): Int? {
        if (!Regex("""[0-9]{2}:[0-5][0-9]:[0-5][0-9]""").matches(value)) return null
        val (h, m, s) = value.split(':').map(String::toInt)
        return (h * 3600 + m * 60 + s).takeIf { it in 1..86400 }
    }

    private const val NUM = """[0-9零〇一二两三四五六七八九十百]{1,5}"""
    private const val NUMBER_HINT = "请用数字写清时间，例如 07:30 或 15 分钟。"
    private fun number(raw: String): Int {
        raw.toIntOrNull()?.let { return it }
        val s = raw.replace('两', '二').replace('〇', '零')
        val digits = "零一二三四五六七八九"
        if ('百' in s) {
            require(Regex("""[一二三四五六七八九]百(?:零[一二三四五六七八九]|[一二三四五六七八九]十[一二三四五六七八九]?)?""").matches(s)) { NUMBER_HINT }
            return digits.indexOf(s.first()) * 100 + if (s.length == 2) 0 else number(s.drop(2))
        }
        require(s.all { it in digits || it == '十' }) { NUMBER_HINT }
        if ('十' !in s) return s.map { digits.indexOf(it) }.joinToString("").toInt()
        require(Regex("""[一二三四五六七八九]?十[一二三四五六七八九]?""").matches(s)) { NUMBER_HINT }
        return (if (s.first() == '十') 1 else digits.indexOf(s.first())) * 10 +
            (if (s.last() == '十') 0 else digits.indexOf(s.last()))
    }

    private val timer = Regex("""(?:($NUM)个?小时)?(?:($NUM)分(?:钟)?)?(?:($NUM)秒(?:钟)?)?""")
    private val time = Regex("""(明天|今天)?(凌晨|早上|早晨|清晨|上午|中午|下午|傍晚|晚上)?($NUM)(?:[:：]($NUM)|[点时](?:($NUM)分?|(半|一刻|三刻)|整|钟)?)""")
    private val prefix = Regex("""^(?:请)?(?:帮我|给我|替我)?(设置|设定|设|定|订|加|开始|开|启动|新建|添加)?(?:一下)?(?:一个(?!半?小时)|个)?""")
    private val temporal = Regex("""^(?:$NUM|[-+.:：半负]|今天|明天|今早|今晚|明早|明晚|后天|每|工作日|周|星期|凌晨|早上|早晨|清晨|上午|中午|下午|傍晚|晚上)""")
    private val question = Regex("""[？?]|如何|怎么|什么|能否|几点|多少|哪里|[吗呢]$""")
    private val durationWords = listOf("倒计时", "计时器")
    private val clockWords = listOf("闹钟", "闹铃")
    private fun value(s: String, words: List<String>): String? {
        for (word in words) {
            if (s.startsWith(word)) return s.removePrefix(word).trimStart('：', ':')
            if (s.endsWith(word)) return s.removeSuffix(word).removeSuffix("的")
        }
        return null
    }

    fun parse(raw: String, today: LocalDate = LocalDate.now()): DailyRequest? {
        val text = raw.trim().trimEnd('。', '！', '!').replace(" ", "").replace("　", "")
        val start = requireNotNull(prefix.find(text))
        val s = text.drop(start.value.length)
        val countdown = value(s, durationWords)
        val input = countdown ?: value(s, clockWords) ?: return null
        // A mention of a clock in a question or an unrelated sentence isn't a command.
        if (question.containsMatchIn(text)) return null
        if (input.isNotEmpty() && !temporal.containsMatchIn(input) &&
            (start.groups[1] == null || s.startsWith(input))) return null
        require(raw.length <= 80) { NUMBER_HINT }
        if (countdown != null) {
            if (input.isEmpty()) return DailyRequest(Daily.TIMER)
            seconds(input)?.let { return DailyRequest(Daily.TIMER, input) }
            val length = when (input) {
                "半个小时", "半小时" -> "30分钟"
                "半分钟" -> "30秒"
                "一刻钟" -> "15分钟"
                else -> input.replace("个半小时", "小时30分钟").replace("小时半", "小时30分钟")
                    .replace("分钟半", "分30秒").replace("分半", "分30秒")
            }
            val parts = timer.matchEntire(length)?.groupValues
            require(parts != null) { "请写清倒计时时长，例如「倒计时 3 分 20 秒」。" }
            val (h, m, sec) = parts.drop(1).map { if (it.isEmpty()) 0 else number(it) }
            val total = h * 3600 + m * 60 + sec
            require(total in 1..86400) { "倒计时支持 1 秒至 24 小时。" }
            return DailyRequest(Daily.TIMER, duration(total))
        }
        if (input.isEmpty()) return DailyRequest(Daily.ALARM)
        val fields = time.matchEntire(input.replace("明早", "明天早上").replace("明晚", "明天晚上")
            .replace("今早", "今天早上").replace("今晚", "今天晚上"))?.groupValues
        require(fields != null) { "闹钟只支持下一次响铃，请输入「设闹钟 07:30」这样的时间。" }
        val (date, period, hour, colon, minute) = fields.drop(1)
        val h = number(hour)
        val normalized = when (period) {
            "下午", "傍晚", "晚上" -> if (h in 1..11) h + 12 else -1
            "中午" -> when (h) {
                11, 12 -> h
                1, 2 -> h + 12
                else -> -1
            }
            "凌晨", "上午", "早上", "早晨", "清晨" -> if (h in 0..11) h else -1
            else -> h
        }
        val m = when (fields.last()) {
            "半" -> 30
            "一刻" -> 15
            "三刻" -> 45
            else -> (colon + minute).takeIf { it.isNotEmpty() }?.let(::number) ?: 0
        }
        require(normalized in 0..23 && m in 0..59) { "请用 24 小时制填写闹钟时间，例如 07:30。" }
        val day = when (date) {
            "今天" -> today
            "明天" -> today.plusDays(1)
            else -> null
        }
        return DailyRequest(Daily.ALARM, LocalTime.of(normalized, m).format(hhmm), day)
    }
}
