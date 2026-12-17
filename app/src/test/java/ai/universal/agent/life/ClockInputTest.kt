package ai.universal.agent.life

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class ClockInputTest {
    private val today = LocalDate.of(2028, 2, 28)
    private val tomorrow = today.plusDays(1)
    private fun parse(raw: String) = ClockInput.parse(raw, today)

    @Test fun conversationalAlarmsRetainExplicitDaysAndMinutes() {
        assertEquals(DailyRequest(Daily.ALARM), parse("设个闹钟"))
        for ((raw, expected) in mapOf(
            "请帮我定一个明早七点半的闹钟！" to DailyRequest(Daily.ALARM, "07:30", tomorrow),
            "给我设定明晚十点三刻的闹铃" to DailyRequest(Daily.ALARM, "22:45", tomorrow),
            "闹钟：今早六点零五分" to DailyRequest(Daily.ALARM, "06:05", today),
            "设置一个今晚八点钟的闹钟" to DailyRequest(Daily.ALARM, "20:00", today),
            "下午两点一刻闹钟" to DailyRequest(Daily.ALARM, "14:15"),
            "闹钟 中午十二点整" to DailyRequest(Daily.ALARM, "12:00"),
            "闹铃 7：09" to DailyRequest(Daily.ALARM, "07:09"),
            "设闹钟 00:00" to DailyRequest(Daily.ALARM, "00:00")
        )) assertEquals(raw, expected, parse(raw))
    }

    @Test fun onlyTheNextOccurrenceCanMatchAnExplicitDate() {
        val now = today.atTime(7, 30)
        assertEquals(today, ClockInput.next("07:31", now))
        assertEquals(tomorrow, ClockInput.next("07:30", now))
        assertEquals(tomorrow, ClockInput.next("00:00", now))
        for (invalid in listOf("24:00", "12:60", "-1:01", "7:05", "00:00:01", "七点"))
            assertNull(invalid, ClockInput.next(invalid, now))
        assertNotNull(requireNotNull(parse("今天七点闹钟")).error(now))
        assertNotNull(requireNotNull(parse("明早八点闹钟")).error(now))
        assertNull(requireNotNull(parse("明早七点闹钟")).error(now))
    }

    @Test fun durationsAcceptCommonSpeechWithoutDroppingTheHourInOneAndAHalfHours() {
        assertEquals(DailyRequest(Daily.TIMER), parse("倒计时"))
        for ((raw, expected) in mapOf(
            "倒计时 3 分 20 秒" to "00:03:20",
            "开始一个半小时的倒计时" to "01:30:00",
            "一个小时计时器" to "01:00:00",
            "倒计时两小时半" to "02:30:00",
            "设个半小时的计时器" to "00:30:00",
            "倒计时半个小时" to "00:30:00",
            "倒计时一刻钟" to "00:15:00",
            "倒计时一百二十分钟" to "02:00:00",
            "两分半倒计时" to "00:02:30",
            "请开始倒计时一小时三十五分零五秒" to "01:35:05",
            "倒计时 00:00:01" to "00:00:01",
            "计时器：86400秒" to "24:00:00"
        )) assertEquals(raw, DailyRequest(Daily.TIMER, expected), parse(raw))
    }

    @Test fun timerBoundariesAndCanonicalFormat() {
        for (seconds in listOf(1, 59, 60, 3600, 86399, 86400))
            assertEquals(seconds, ClockInput.seconds(ClockInput.duration(seconds)))
        for (invalid in listOf("00:00:00", "24:00:01", "00:60:00", "00:00:60", "1:2:3", "05:30"))
            assertNull(invalid, ClockInput.seconds(invalid))
        for (invalid in listOf(0, -1, 86401))
            assertThrows(IllegalArgumentException::class.java) { ClockInput.duration(invalid) }
    }

    @Test fun malformedLocalCommandsStopWithAnExplanation() {
        for (raw in listOf("倒计时0秒", "倒计时-1分钟", "倒计时1半小时", "倒计时二十四小时一秒",
            "倒计时十十秒", "倒计时 1二 分钟", "倒计时" + "1".repeat(100) + "秒",
            "设个后天八点的闹钟", "每天上午八点的闹钟", "闹钟25:00", "设闹钟 19:60", "定下午十五点闹钟")) {
            val error = assertThrows(raw, IllegalArgumentException::class.java) { parse(raw) }
            assertTrue(raw, error.message.orEmpty().any { it in '一'..'龥' })
        }
    }

    @Test fun otherRequestsAndQuestionsDoNotBecomeClockDrafts() {
        for (raw in listOf("什么是闹钟", "如何设置闹钟", "请问怎么设置一个倒计时", "闹钟为什么没响？",
            "闹钟的原理", "设置闹钟会收费吗", "倒计时怎么取消", "打开闹钟", "取消闹钟", "查看计时器",
            "网页搜索 闹钟", "新建日程：测试闹钟", "短信草稿：记得关闹钟", "打开应用列表", ""))
            assertNull(raw, parse(raw))
    }
}
