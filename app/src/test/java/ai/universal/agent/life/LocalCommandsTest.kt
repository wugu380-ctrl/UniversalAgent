package ai.universal.agent.life

import ai.universal.agent.Attachment
import ai.universal.agent.Draft
import ai.universal.agent.data.Entry
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class LocalCommandsTest {
    private fun action(text: String) = requireNotNull(LocalCommand.parse(Draft(text))?.action)

    @Test fun localCommandsRequireStandaloneTextAndDoNotConsumeMaterials() {
        assertEquals(LocalCommand(), LocalCommand.parse(Draft("打开应用列表")))
        val open = Draft("打开微信")
        assertEquals(LifeAction(LifeAction.Kind.APP, "微信"), LocalCommand.parse(open)?.action)
        assertNull(LocalCommand.parse(open.copy(sharedText = "用其他应用搜索我的资料")))
        assertNull(LocalCommand.parse(open.copy(forkAt = 0)))
        assertNull(LocalCommand.parse(open.copy(files = listOf(Attachment("a", "x.txt", "text/plain", 32)))))
        for (text in listOf("打开相机后怎么调曝光？", "请告诉我怎么打开天气", "打开日历然后帮我安排行程",
                "打开微信并给朋友发消息", "你能打开应用吗", "帮我写一段话", "打开", " ")) {
            assertNull(text, LocalCommand.parse(Draft(text)))
        }
    }

    @Test fun settingsUseOnlyKnownPagesAndNeverBecomeSwitchCommands() {
        for ((text, page) in mapOf("打开 Wi-Fi 设置" to "wifi", "打开蓝牙设置" to "bluetooth",
                "打开系统设置" to "settings", "打开输入法设置" to "input_method", "打开关于平板" to "device_info")) {
            assertEquals(LifeAction(LifeAction.Kind.SETTINGS, page), action(text))
        }
        assertNull(LocalCommand.parse(Draft("关闭蓝牙")))
        assertEquals("相机", action("启动相机").text)
        assertEquals("WPS Office", action("打开 WPS Office").text)
    }

    @Test fun searchAndShareOnlyPrepareOneExplicitAction() {
        assertEquals(LifeAction(LifeAction.Kind.APP, "哔哩哔哩", search = "西湖博物馆"),
            action("在哔哩哔哩里搜索西湖博物馆"))
        assertEquals(LifeAction(LifeAction.Kind.APP, "应用联调台", search = "西湖博物馆"),
            action("用应用联调台搜索西湖博物馆"))
        assertEquals("奶茶", action("帮我用美团搜一下 奶茶").search)
        assertEquals(LifeAction(LifeAction.Kind.APP, "微信", share = "周六见！\n记得带伞。"),
            action("分享给微信：周六见！\n记得带伞。"))
        assertEquals("应用联调台", action("分享给应用联调台：周六在午门见！").text)
        assertNotNull(LocalCommand.parse(Draft("用美团搜索" + "西".repeat(201)))?.error)
        assertNotNull(LocalCommand.parse(Draft("用美团搜索多\n行"))?.error)
    }

    @Test fun oldAndNewCardsRoundTripAndNeverStoreAChosenComponent() {
        val actions = listOf(action("用高德地图搜索西站"), action("分享到微信：晚点到"),
            action("打开相册"), action("打开蓝牙设置"), LifeAction(LifeAction.Kind.MAP, "西站"))
        val entry = Entry("assistant", "预览", actions = actions)
        assertEquals(entry, Entry.decode(JSONObject(entry.encode().toString())))
        assertEquals("蓝牙", actions[3].headline)
        assertFalse(actions[0].toString().contains("西站"))
        for (action in actions) {
            val encoded = action.encode()
            encoded.getJSONObject("args").put("package", "com.example")
            assertNull(LifeAction.decode(encoded))
        }
    }

    @Test fun appRequestsAreClosedAndCantSelectRecipientsComponentsOrSettingsActions() {
        for (arguments in listOf(
            """{"app":"相册","query":"春天","share_text":"几点到"}""",
            """{"app":"相册","recipient":"小王"}""",
            """{"app":"微信","package":"com.target"}""",
            """{"app":"intent://custom"}""",
            """{"app":"com.target.pkg"}""",
            """{"app":"app","query":false}""",
            """{"app":"app","share_text":null}""",
            """{"app":"app","action":"SEND"}""",
            """{"app":"app","query":""}""",
            """{"app":"app","query":"\u202e"}""",
            """{"app":"app","query":"多\n行"}"""
        )) assertThrows(IllegalArgumentException::class.java) {
            LifeTools.prepare("prepare_app", JSONObject(arguments))
        }
        for (args in listOf("""{"page":"wifi","toggle":true}""", """{"page":"android.settings.SETTINGS"}""",
                """{"page":"install"}""", """{"page":"accessibility"}""")) {
            assertThrows(IllegalArgumentException::class.java) {
                LifeTools.prepare("prepare_settings", JSONObject(args))
            }
        }
        val schema = JSONObject(LifeTools.specs.single { it.name == "prepare_settings" }.schema)
        val values = schema.getJSONObject("properties").getJSONObject("page").getJSONArray("enum")
        assertEquals(SystemPages.pages.map { it.id }, (0 until values.length()).map(values::getString))
    }
}
