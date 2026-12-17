package ai.universal.agent.device

import android.text.InputType
import org.junit.Assert.*
import org.junit.Test

class ScreenPolicyTest {
    private val click = Observation(listOf(0), text = "时钟", capabilities = listOf("click"))
    private val input = Observation(listOf(1), editable = true, hint = "搜索", capabilities = listOf("input"))
    private fun page(vararg rows: Observation) = ScreenPolicy.snapshot("example.clock", 1, rows.toList())

    @Test fun blocksSystemAndProtectedTargets() {
        listOf("", "android", "ai.universal.agent", "com.android.settings", "com.android.systemui",
            "com.miui.securitycenter", "com.google.android.permissioncontroller", "org.example.wallet",
            "com.android.packageinstaller", "com.eg.android.AlipayGphone", "org.example.bank.app").forEach {
            assertFalse(it, ScreenReader.acceptsPackage(it))
        }
        assertTrue(ScreenReader.acceptsPackage("com.android.deskclock"))
        assertTrue(ScreenReader.acceptsPackage("com.miui.calculator"))
    }

    @Test fun blocksEveryPasswordVariationIncludingVisiblePasswordAndFlags() {
        listOf(InputType.TYPE_TEXT_VARIATION_PASSWORD, InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD,
            InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD).forEach {
            assertTrue(ScreenReader.passwordType(InputType.TYPE_CLASS_TEXT or it or InputType.TYPE_TEXT_FLAG_MULTI_LINE))
        }
        assertTrue(ScreenReader.passwordType(InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD))
        assertFalse(ScreenReader.passwordType(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI))
        assertFalse(ScreenReader.passwordType(InputType.TYPE_NULL))
    }

    @Test fun sensitiveDataAnywhereRejectsThePage() {
        listOf("密\u200b码", "银行卡", "验证码", "ＰＡＳＳＷＯＲＤ", "verification code", "OTP", "pin_code",
            "sk-dummy-example", "138 0000 0000", "test@example.org", "123456", "支付").forEach {
            assertNull(it, page(click, input.copy(hint = it)))
            assertNull(it, page(click.copy(metadata = it)))
            assertNull(it, page(click.copy(description = it)))
            assertFalse(it, ScreenReader.acceptsInput(it))
        }
        assertNull(page(click.copy(text = "a".repeat(4097))))
    }

    @Test fun neverOverwriteOrReturnAnExistingDraft() {
        val prefilled = input.copy(text = "私人草稿", description = "私人草稿")
        val child = click.copy(path = listOf(1, 0), text = "私人草稿")
        val summary = click.copy(description = "输入内容为私人草稿")
        val snapshot = page(summary, prefilled, child)!!
        assertEquals("输入框（已有内容）", snapshot.nodes.single().label)
        assertTrue(snapshot.nodes.single().actions.isEmpty())
        assertNull(snapshot.target(snapshot, 1, "input", "覆盖"))
        assertNull(page(input.copy(text = " "))!!.nodes.single().actions.firstOrNull())
        assertNull(page(prefilled.copy(showingHint = true))!!.nodes.single().actions.firstOrNull())
        assertFalse(snapshot.toString().contains("私人"))
        assertNotEquals(page(prefilled), page(prefilled.copy(text = "另一个草稿")))
    }

    @Test fun emptyHintFieldOnlyTakesSingleLineReviewedText() {
        val empty = page(input.copy(text = input.hint, showingHint = true))!!
        assertEquals("搜索", empty.target(empty, 1, "input", "附近的博物馆")?.label)
        listOf("", "  ", "x\ny", "x\u0000", "x\u202e", "a".repeat(201)).forEach {
            assertNull(empty.target(empty, 1, "input", it))
        }
        assertNull(empty.target(empty, 1, "click", ""))
        assertNull(empty.target(empty, 1, "input_and_submit", "abc"))
    }

    @Test fun dangerousControlsCannotBeClickedViaLabelsOrAncestors() {
        listOf("发 送", "删除", "确认", "Ｓｕｂｍｉｔ", "btn_delete", "Pay now", "ALLOW").forEach {
            val child = click.copy(path = listOf(0, 0), description = it)
            val page = page(click, child)!!
            assertTrue(it, page.nodes.all { node -> node.actions.isEmpty() })
        }
        val parent = click.copy(metadata = "send_button")
        assertTrue(page(parent, click.copy(path = listOf(0, 0)))!!.nodes.all { it.actions.isEmpty() })
        assertNull(page(click.copy(text = "")))
        assertTrue(page(click.copy(text = "词".repeat(101)))!!.nodes.single().actions.isEmpty())
    }

    @Test fun freshWindowExactPathAndActionAreRequired() {
        val first = page(click, input)!!
        val second = page(click, input)!!
        assertEquals("时钟", second.target(first, 1, "click", "")?.label)
        assertNull(second.target(first, 1, "click", "extra"))
        assertNull(second.target(first, 4, "click", ""))
        assertNull(second.target(first, 1, "long_click", ""))
        assertNull(second.target(first, 2, "click", ""))
        listOf(first.copy(windowId = 2), first.copy(packageName = "example.other"),
            page(click.copy(path = listOf(0, 0)), input)!!,
            page(click.copy(identity = "moved"), input)!!,
            page(click, input.copy(hint = "新标题"))!!).forEach {
            assertNull(it.target(first, 1, "click", ""))
        }
    }

    @Test fun exactlyOneUnambiguousChildCanNameAClickableListItem() {
        val row = click.copy(text = "")
        val title = Observation(listOf(0, 0), text = "闹钟")
        val single = page(row, title)!!.nodes.single()
        assertEquals("闹钟", single.label)
        assertEquals(row.path, single.path)
        assertEquals(listOf("click"), single.actions)
        val ambiguous = page(row, title, title.copy(path = listOf(0, 1), text = "世界时间"))!!
        assertTrue(ambiguous.nodes.all { it.actions.isEmpty() })
        assertTrue(page(row, title.copy(text = "提交"))!!.nodes.all { it.actions.isEmpty() })
    }

    @Test fun omittedNodesAreCheckedAndAffectEquality() {
        val rows = List(60) { click.copy(path = listOf(it)) }
        val snapshot = page(*rows.toTypedArray())!!
        assertEquals(48, snapshot.nodes.size)
        val changed = page(*rows.toTypedArray(), input.copy(path = listOf(60)))!!
        assertEquals(snapshot.nodes, changed.nodes)
        assertNull(changed.target(snapshot, 1, "click", ""))
        assertNull(page(*rows.toTypedArray(), input.copy(path = listOf(60), hint = "验证码")))
        assertNull(page(*Array(257) { click.copy(path = listOf(it)) }))
    }

    @Test fun scrollOnlyUsesActionsOfferedByThisNode() {
        val scroll = Observation(emptyList(), capabilities = listOf("scroll_forward", "tap"))
        val snapshot = page(scroll, click)!!
        assertEquals(listOf("scroll_forward"), snapshot.nodes.first().actions)
        assertNotNull(snapshot.target(snapshot, 1, "scroll_forward", ""))
        assertNull(snapshot.target(snapshot, 1, "scroll_backward", ""))
        assertNull(snapshot.target(snapshot, 2, "scroll_forward", ""))
    }
}
