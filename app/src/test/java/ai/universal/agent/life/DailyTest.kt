package ai.universal.agent.life

import ai.universal.agent.Draft
import ai.universal.agent.life.LifeAction.Kind
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDateTime

class DailyTest {
    private fun command(text: String) = requireNotNull(LocalCommand.parse(Draft(text))) { text }

    @Test fun examplesAreRecognizedLocallyAndNeverTakeOverExternalMaterials() {
        assertTrue(command("打开日常工具").showDaily)
        for (task in Daily.entries) {
            val request = requireNotNull(command(task.example).daily) { task.name }
            assertEquals(task, request.action)
            assertNull(task.name, request.error(LocalDateTime.of(2026, 6, 1, 8, 0)))
            assertNull(LocalCommand.parse(Draft(task.example, sharedText = "只需总结")))
            assertNull(LocalCommand.parse(Draft(task.example, forkAt = 1)))
        }
        assertEquals("WPS Office", command("用 WPS Office 打开文件").viewFileIn)
        assertEquals("日用联调台", command("用日用联调台打开文件").viewFileIn)
        assertEquals("vpn", command("打开 VPN 设置").action?.text)
        assertEquals("do_not_disturb", command("打开免打扰设置").action?.text)
        assertNull(LocalCommand.parse(Draft("闹钟如何设置？")))
    }

    @Test fun malformedCommandsStayLocalWithoutImplicitCallingOrRecipients() {
        for (text in listOf("拨号 123#","拨号 +8612345;678","拨号 123,456","倒计时0秒","设闹钟 25:00",
            "短信草稿：\u202E隐藏","新建联系人：小王\n手机号","打开网页 intent://example.org",
            "打开网页 https://alice@example.org","用com.example.other打开文件")) {
            assertNotNull(text, command(text).error)
        }
        assertEquals("+8612345678901", command("拨号 +8612345678901").daily?.value)
        assertEquals("10086", command("拨号，10086").daily?.value)
        assertEquals("明早出发", command("短信草稿\n明早出发").daily?.value)
        assertEquals("明早出发", command("邮件草稿　明早出发").daily?.value)
        assertEquals("https://example.org", command("打开网页https://example.org").daily?.value)
        assertNotNull(command("打开网页http://example.org").error)
        assertNotNull(command("拨号*10086#").error)
        assertNull(LocalCommand.parse(Draft("短信草稿怎么写？")))
        assertEquals("明天见！\n早点到", command("短信草稿：明天见！\n早点到").daily?.value)
        assertFalse(command("短信草稿：明天见").toString().contains("明天见"))
        assertNotNull(Daily.EMAIL.error("a".repeat(4001)))
        assertNotNull(Daily.ALARMS.error("arbitrary"))
        assertNull(Daily.webAddress("file:///example.org"))
        assertNull(Daily.webAddress("https://one.example.org\\@another.example.org"))
        assertNull(Daily.webAddress("https://local\u0000.example.org"))
        assertEquals("https://example.org/", Daily.webAddress("https://example.org"))
    }

    @Test fun filtersToolsAndSettingIdsEvenIfTheModelIgnoresItsSchema() {
        val restricted = LifeCapabilities(setOf(Kind.TIMER.tool, Kind.APP.tool), listOf("wifi"))
        val tools = LifeTools.available(restricted)
        assertEquals(setOf("prepare_timer", "prepare_settings", "prepare_app"), tools.map { it.name }.toSet())
        val schema = JSONObject(tools.single { it.name == "prepare_settings" }.schema)
        assertEquals("""["wifi"]""", schema.getJSONObject("properties").getJSONObject("page").getJSONArray("enum").toString())
        assertFalse(restricted.allows(LifeAction(Kind.SETTINGS, "bluetooth")))
        assertTrue(restricted.allows(LifeAction(Kind.SETTINGS, "wifi")))
        assertFalse(restricted.allows(LifeAction(Kind.ALARM, "08:00")))
        assertTrue(LifeTools.available(LifeCapabilities(emptySet(), emptyList())).isEmpty())
    }

    @Test fun clockToolsProduceOnlyClosedReviewedCards() {
        val alarm = LifeTools.prepare("prepare_alarm", JSONObject().put("time", "07:30"))
        val timer = LifeTools.prepare("prepare_timer", JSONObject().put("seconds", 86400))
        assertEquals("24:00:00", timer.text)
        for (card in listOf(alarm, timer)) assertEquals(card, LifeAction.decode(card.encode()))
        for (seconds in listOf(0, -1, 86401, 4294967297L, 5.5, "123", true)) {
            assertThrows(IllegalArgumentException::class.java) {
                LifeTools.prepare("prepare_timer", JSONObject().put("seconds", seconds))
            }
        }
        for (time in listOf("24:00", "9:00", "00:60", "明天", "07:00:00")) {
            assertThrows(IllegalArgumentException::class.java) { LifeAction(Kind.ALARM, time) }
        }
        for (key in listOf("package", "recipient", "skip_ui", "date", "repeat", "action")) {
            val data = alarm.encode()
            data.getJSONObject("args").put(key, true)
            assertNull(LifeAction.decode(data))
        }
    }
}
