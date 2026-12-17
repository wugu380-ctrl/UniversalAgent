package ai.universal.agent.device

import ai.universal.agent.life.MAX_SHARE_TEXT
import org.junit.Assert.*
import org.junit.Test

class AppCatalogTest {
    private fun hit(label: String, pkg: String, ability: AppAbility, uid: Int = 10001, system: Boolean = false) =
        AppEntry(label, pkg, uid, system, setOf(ability),
            if (ability == AppAbility.OPEN) LaunchTarget(label, pkg, "Main", uid, system) else null)

    @Test fun groupByPackageRetainsActualLauncherAndDeduplicatesReceivers() {
        val image = hit("分享", "demo.app", AppAbility.IMAGE)
        val open = hit("桌面名称", "demo.app", AppAbility.OPEN)
        val rows = AppCatalog.merge(listOf(image, open, image, hit("应用名", "demo.app", AppAbility.TEXT)))
        assertEquals(open.launch, rows.single().launch)
        assertEquals("桌面名称", rows.single().label)
        assertEquals(setOf(AppAbility.OPEN, AppAbility.IMAGE, AppAbility.TEXT), rows.single().abilities)
    }

    @Test fun sharedUidAndDuplicateLabelsDoNotConferOneAnothersAbilities() {
        val launcher = hit("笔记", "one", AppAbility.OPEN, system = true)
        val handler = hit("笔记", "two", AppAbility.CALENDAR, system = true)
        val rows = AppCatalog.merge(listOf(handler, launcher))
        assertEquals(listOf(launcher, handler), rows)
        assertNull(rows.last().launch)
        assertTrue(rows.all { it.system })
        assertEquals(rows, AppCatalog.matches(rows, "notes"))
        assertEquals(listOf(handler), AppCatalog.matches(rows, "two"))
    }

    @Test fun changedPackageIsSkippedUntilRefreshed() {
        val item = hit("笔记", "notes", AppAbility.TEXT)
        assertTrue(AppCatalog.merge(listOf(item, item.copy(uid = 10002))).isEmpty())
        assertTrue(AppCatalog.merge(listOf(item, item.copy(system = true))).isEmpty())
    }

    @Test fun aliasSearchIncludesNonLauncherReceiversAndNeverChoosesForTheUser() {
        val a = hit("高德地图", "maps.autonavi", AppAbility.GEO)
        val b = hit("AMap", "another.amap", AppAbility.OPEN)
        val c = hit("百度地图", "maps.baidu", AppAbility.SEARCH)
        val items = listOf(a, b, c)
        assertEquals(listOf(a, b), AppCatalog.matches(items, "高德"))
        assertEquals(listOf(b, a), AppCatalog.matches(items, "ＡＭＡＰ"))
        assertEquals(listOf(c), AppCatalog.matches(items, "MAPS.BAIDU"))
        assertTrue(AppCatalog.matches(items, "://").isEmpty())
        assertSame(items, AppCatalog.matches(items, " "))
    }

    @Test fun onlyExplicitNamesAllowManualPasteAndNoUnsupportedAppIsDispatchedDirectly() {
        val manual = hit("相册", "demo.one", AppAbility.OPEN)
        val native = hit("相册", "demo.two", AppAbility.SEARCH)
        val unsupported = hit("相册", "demo.three", AppAbility.IMAGE)
        val all = listOf(manual, native, unsupported)
        assertEquals(listOf(native), AppCatalog.destinations(all, "", AppAbility.SEARCH))
        assertEquals(listOf(manual, native), AppCatalog.destinations(all, "相册", AppAbility.SEARCH))
        assertEquals(listOf(manual), AppCatalog.destinations(all, "相册", AppAbility.TEXT))
        assertTrue(AppCatalog.destinations(all, "不存在", AppAbility.TEXT).isEmpty())
        assertTrue(AppCatalog.destinations(all, " ", AppAbility.TEXT).isEmpty())
        assertThrows(IllegalArgumentException::class.java) { AppCatalog.destinations(all, "相册", AppAbility.IMAGE) }
    }

    @Test fun textAndSearchHaveSeparateLengthAndLineLimits() {
        assertTrue(AppCatalog.validText("今晚 7 点\n记得带伞。\t🙂"))
        assertTrue(AppCatalog.validText("a".repeat(MAX_SHARE_TEXT)))
        assertFalse(AppCatalog.validText("a".repeat(MAX_SHARE_TEXT + 1)))
        assertTrue(AppCatalog.validSearch("看".repeat(200)))
        assertFalse(AppCatalog.validSearch("看".repeat(201)))
        for (bad in listOf("", "   ", "a\u0000b", "a\u202Eb", "a\u2067b")) {
            assertFalse(AppCatalog.validText(bad))
            assertFalse(AppCatalog.validSearch(bad))
        }
        for (separator in listOf('\n', '\t', '\r', '\u2028', '\u2029')) {
            assertFalse(AppCatalog.validSearch("多" + separator + "行"))
        }
    }

    @Test fun filePathIsExactlyOneSafeAttachmentInItsOwnDirectory() {
        val id = "53050d6f-9435-4f67-a833-401d66dabc27"
        val valid = listOf("attachments", id, "日程表.csv")
        assertTrue(AppCatalog.attachmentPath(valid))
        assertFalse(AppCatalog.attachmentPath(valid + "extra"))
        assertFalse(AppCatalog.attachmentPath(listOf("camera", id, "photo.jpg")))
        assertFalse(AppCatalog.attachmentPath(listOf("attachments", "not-a-uuid", "file.pdf")))
        for (name in listOf("", ".", "..", "../file", "dir\\file", "photo\u202e.png", "a\nb")) {
            assertFalse(AppCatalog.attachmentPath(listOf("attachments", id, name)))
        }
    }
}
