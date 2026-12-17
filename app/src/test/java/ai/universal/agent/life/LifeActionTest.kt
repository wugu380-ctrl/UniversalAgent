package ai.universal.agent.life

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.net.URLDecoder
import java.time.Instant
import java.time.ZoneId

class LifeActionTest {
    private val shanghai = ZoneId.of("Asia/Shanghai")
    @Test fun mapDestinationIsUserChosenAndQueryCannotChangeTheRoute() {
        val place = "上海 书城 &src=other?#地铁+1"
        val card = LifeTools.prepare("prepare_map", JSONObject().put("query", place))
        val amap = card.mapUri(MapTarget.AMAP)
        val baidu = card.mapUri(MapTarget.BAIDU)
        assertEquals("com.autonavi.minimap", MapTarget.AMAP.packageName)
        assertEquals("com.baidu.BaiduMap", MapTarget.BAIDU.packageName)
        assertTrue(amap.startsWith("androidamap://poi?sourceApplication=Universal%20Agent&keywords="))
        assertTrue(baidu.startsWith("baidumap://map/place/search?query="))
        assertEquals(place, URLDecoder.decode(amap.substringAfter("keywords=").substringBefore("&"), "UTF-8"))
        assertEquals(place, URLDecoder.decode(baidu.substringAfter("query=").substringBefore("&"), "UTF-8"))
        assertTrue(baidu.endsWith("&src=andr.universal.agent"))
        assertTrue(amap.endsWith("&dev=0"))
        assertFalse(amap.contains("&src=other"))
        assertFalse(baidu.contains("&src=other"))
        assertTrue(card.mapUri().startsWith("geo:"))
        rejected("prepare_map", JSONObject().put("query", place).put("target", "amap"))
    }
    private fun calendar() = JSONObject().put("title", "复习护理学").put("start", "2027-01-06 19:30")
        .put("duration_minutes", 45).put("location", "图书馆东馆")

    private fun rejected(name: String, args: JSONObject) {
        assertThrows(IllegalArgumentException::class.java) { LifeTools.prepare(name, args) }
    }

    private fun roundTrip(action: LifeAction) {
        val raw = action.encode().toString()
        assertEquals(action, LifeAction.decode(JSONObject(raw)))
        assertFalse(action.toString().contains(action.text))
    }

    @Test fun onlyClosedSchemasAreExposed() {
        val names = setOf("prepare_map", "prepare_calendar", "prepare_share", "prepare_app", "prepare_settings",
            "prepare_alarm", "prepare_timer")
        assertEquals(names, LifeTools.specs.map { it.name }.toSet())
        assertEquals(names.size, LifeTools.specs.size)
        LifeTools.specs.forEach {
            val schema = JSONObject(it.schema)
            assertFalse(schema.getBoolean("additionalProperties"))
            assertEquals("object", schema.getString("type"))
            val required = schema.getJSONArray("required")
            for (i in 0 until required.length()) {
                assertTrue(schema.getJSONObject("properties").has(required.getString(i)))
            }
        }
        rejected("open_url", JSONObject().put("url", "https://example.org"))
        rejected("prepare_map", JSONObject().put("query", "西湖").put("package", "other.app"))
        rejected("prepare_share", JSONObject().put("text", "你好").put("recipient", "某人"))
        rejected("prepare_calendar", calendar().put("intent", "ACTION_INSERT"))
    }

    @Test fun mapAlwaysContainsOneEncodedSearchQuery() {
        val query = "北京 西站 + A&B？% #南门?q=2&x=3"
        val action = LifeTools.prepare("prepare_map", JSONObject().put("query", query))
        assertEquals(LifeAction.Kind.MAP, action.kind)
        val prefix = "geo:0,0?q="
        assertTrue(action.mapUri().startsWith(prefix))
        val encoded = action.mapUri().removePrefix(prefix)
        assertFalse(encoded.any { it in "#/?&=+ " })
        assertEquals(query, URLDecoder.decode(encoded, "UTF-8"))
        roundTrip(action)
        val fake = LifeTools.prepare("prepare_map", JSONObject().put("query", "intent://demo#Intent;end"))
        assertTrue(fake.mapUri().startsWith(prefix + "intent%3A%2F%2F"))
    }

    @Test fun calendarKeepsOriginalZoneAndExactTimesAcrossStorageAndMidnight() {
        val action = LifeTools.prepareInZone("prepare_calendar", calendar(), shanghai)
        val event = requireNotNull(action.event)
        assertEquals(Instant.parse("2027-01-06T11:30:00Z"), event.begin.toInstant())
        assertEquals(Instant.parse("2027-01-06T12:15:00Z"), event.end.toInstant())
        assertEquals("2027-01-06 20:15", event.endText)
        assertTrue(event.timingHint(Instant.parse("2027-01-05T15:59:00Z")).startsWith("明天"))
        assertTrue(event.timingHint(Instant.parse("2027-01-05T16:00:00Z")).startsWith("今天"))
        assertTrue(event.timingHint(Instant.parse("2027-01-06T11:31:00Z")).contains("已过"))
        assertTrue(action.copyText().contains("Asia/Shanghai"))
        assertTrue(action.copyText().contains("图书馆东馆"))
        roundTrip(action)

        val overnight = calendar().put("start", "2028-02-29 23:40").apply { remove("location") }
        val second = LifeTools.prepareInZone("prepare_calendar", overnight, shanghai)
        assertEquals("2028-03-01 00:25", second.event?.endText)
        assertEquals("", second.event?.location)
        roundTrip(second)
    }

    @Test fun ambiguousInvalidAndRelativeTimesAreNotSilentlyAdjusted() {
        listOf("明天晚上八点", "2026-02-29 18:00", "2027-01-02 24:00", "2027-1-2 09:00",
            "2027-01-02T18:00Z", "2027-01-02 18:00:00").forEach {
            rejected("prepare_calendar", calendar().put("start", it))
        }
        val zone = ZoneId.of("America/New_York")
        for (local in listOf("2026-03-08 02:30", "2026-11-01 01:30")) {
            assertThrows(IllegalArgumentException::class.java) {
                LifeTools.prepareInZone("prepare_calendar", calendar().put("start", local), zone)
            }
        }
    }

    @Test fun durationRejectsTypeCoercionAndIntegerOverflow() {
        listOf("30", 0, -1, 30.5, true, JSONObject.NULL, 10081, Long.MAX_VALUE, 4294967297L).forEach {
            rejected("prepare_calendar", calendar().put("duration_minutes", it))
        }
        rejected("prepare_calendar", calendar().put("location", JSONObject.NULL))
        rejected("prepare_calendar", calendar().apply { remove("title") })
        rejected("prepare_calendar", calendar().put("title", "复".repeat(121)))
        rejected("prepare_calendar", calendar().put("location", "图".repeat(201)))
        assertEquals(10080, LifeTools.prepare("prepare_calendar", calendar().put("duration_minutes", 10080))
            .event?.durationMinutes)
    }

    @Test fun shareContainsOnlyLiteralPlainTextAndPreservesFormatting() {
        val value = "  本周读书会 📚\n时间\t周六 14:00\nhttps://example.org/activity  "
        val share = LifeTools.prepare("prepare_share", JSONObject().put("text", value))
        assertEquals(LifeAction.Kind.SHARE, share.kind)
        assertEquals(value, share.copyText())
        assertNull(share.event)
        assertEquals(1, share.encode().getJSONObject("args").length())
        assertThrows(IllegalArgumentException::class.java) { share.mapUri() }
        roundTrip(share)
        assertEquals(MAX_SHARE_TEXT, LifeTools.prepare("prepare_share",
            JSONObject().put("text", "甲".repeat(MAX_SHARE_TEXT))).text.length)
        rejected("prepare_share", JSONObject().put("text", "甲".repeat(MAX_SHARE_TEXT + 1)))
    }

    @Test fun requiredFieldsRejectHiddenControlsAndWrongTypes() {
        listOf(" ", "\n", "甲\u0000乙", "甲\u202E乙", "甲\u2069乙", JSONObject.NULL, 123, false).forEach {
            rejected("prepare_share", JSONObject().put("text", it))
            rejected("prepare_map", JSONObject().put("query", it))
        }
        rejected("prepare_map", JSONObject().put("query", "甲\n乙"))
        rejected("prepare_map", JSONObject().put("query", "甲".repeat(201)))
    }

    @Test fun malformedOrFutureStorageIsIgnoredInsteadOfLaunchingAnything() {
        fun raw() = LifeTools.prepareInZone("prepare_calendar", calendar(), shanghai).encode()
        assertNull(LifeAction.decode(JSONObject()))
        assertNull(LifeAction.decode(raw().put("tool", "open_url")))
        assertNull(LifeAction.decode(raw().put("args", "text")))
        assertNull(LifeAction.decode(raw().put("zone", "unknown/zone")))
        assertNull(LifeAction.decode(raw().apply { remove("zone") }))
        assertNull(LifeAction.decode(raw().put("extra", "other")))
        assertNull(LifeAction.decode(raw().apply { getJSONObject("args").put("duration_minutes", 0) }))
        assertNull(LifeAction.decode(raw().apply { getJSONObject("args").put("package", "external") }))
    }
}
