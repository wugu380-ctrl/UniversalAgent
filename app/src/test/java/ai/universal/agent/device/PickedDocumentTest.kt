package ai.universal.agent.device

import org.junit.Assert.*
import org.junit.Test

class PickedDocumentTest {
    private fun entry(vararg abilities: AppAbility) =
        AppEntry("接收应用", "demo.app", 10123, false, abilities.toSet(), null)

    @Test fun pickerOmitsNonFileAbilitiesAndWildcards() {
        val app = entry(AppAbility.OPEN, AppAbility.GEO, AppAbility.WEB, AppAbility.SEARCH, AppAbility.CALENDAR)
        assertTrue(AppCatalog.pickTypes(app).isEmpty())
        val types = AppCatalog.pickTypes(entry(AppAbility.EXCEL, AppAbility.AUDIO, AppAbility.VIDEO))
        assertEquals(setOf("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
            "audio/mpeg", "video/mp4"), types.toSet())
        assertTrue(AppCatalog.pickTypes(entry(*AppAbility.entries.toTypedArray())).none { '*' in it })
    }

    @Test fun pickerKeepsOnlyTheExactMatchedImageTypes() {
        val jpeg = entry(AppAbility.IMAGE).copy(shareTypes = setOf("image/jpeg"))
        val png = jpeg.copy(shareTypes = setOf("image/png"))
        assertArrayEquals(arrayOf("image/jpeg"), AppCatalog.pickTypes(jpeg))
        val combined = AppCatalog.merge(listOf(png, jpeg, jpeg)).single()
        assertEquals(setOf("image/png", "image/jpeg"), AppCatalog.pickTypes(combined).toSet())
        assertTrue(AppCatalog.pickTypes(jpeg.copy(shareTypes = setOf("text/plain", "*/*"))).isEmpty())
    }

    @Test fun documentViewDoesNotImplyFileSharingOrTextDelivery() {
        val view = entry(AppAbility.VIEW).copy(viewTypes = setOf("application/pdf", "text/plain"))
        assertEquals(setOf("application/pdf", "text/plain"), AppCatalog.pickTypes(view, DocumentUse.VIEW).toSet())
        assertTrue(AppCatalog.pickTypes(view, DocumentUse.SHARE).isEmpty())
        assertTrue(AppCatalog.destinations(listOf(view), "", AppAbility.TEXT).isEmpty())
        val send = entry(AppAbility.PDF).copy(shareTypes = setOf("application/pdf"))
        assertTrue(AppCatalog.pickTypes(send, DocumentUse.VIEW).isEmpty())
    }

    @Test fun mergeKeepsExactMimeTypesSeparateForViewAndShare() {
        val view = entry(AppAbility.VIEW).copy(viewTypes = setOf("image/gif", "image/webp"))
        val other = view.copy(viewTypes = setOf("application/pdf", "image/gif"))
        val send = entry(AppAbility.IMAGE).copy(shareTypes = setOf("image/png"))
        val merged = AppCatalog.merge(listOf(view, other, send, view)).single()
        assertEquals(setOf("image/gif", "image/webp", "application/pdf"),
            AppCatalog.pickTypes(merged, DocumentUse.VIEW).toSet())
        assertArrayEquals(arrayOf("image/png"), AppCatalog.pickTypes(merged, DocumentUse.SHARE))
        assertEquals(setOf("图片", "PDF"), AppCatalog.formats(merged, DocumentUse.VIEW).split("、").toSet())
        assertEquals("图片", AppCatalog.formats(merged, DocumentUse.SHARE))
        assertTrue(AppCatalog.merge(listOf(view, send.copy(uid = 12345))).isEmpty())
    }

    @Test fun viewPickerRequiresViewCapabilityAndConcreteSupportedTypes() {
        val rejected = setOf("*/*", "image/*", "application/octet-stream", "text/plain; charset=utf-8",
            "application/vnd.android.package-archive", "text/html", "application/zip")
        val view = entry(AppAbility.VIEW)
        assertTrue(AppCatalog.pickTypes(view, DocumentUse.VIEW).isEmpty())
        assertTrue(AppCatalog.pickTypes(view.copy(viewTypes = rejected), DocumentUse.VIEW).isEmpty())
        val webOnly = entry(AppAbility.WEB).copy(viewTypes = setOf("application/pdf"))
        assertTrue(AppCatalog.pickTypes(webOnly, DocumentUse.VIEW).isEmpty())
    }

    @Test fun singleSafDocumentAllowsOpaqueEscapedIds() {
        assertTrue(singleDocumentUri("content://files.example/document/primary%3ADownload%2Fa%20b.xlsx", "demo.app"))
        assertTrue(singleDocumentUri("content://downloads.example/document/287", "demo.app"))
    }

    @Test fun pickerRejectsForeignUsersOwnProvidersTreesAndOrdinaryPaths() {
        for (raw in listOf(
            "file:///tmp/document/1", "content://demo.app.files/document/1",
            "content://10@other/document/1", "content://10%40other/document/1",
            "content://other:8080/document/1", "content://other/tree/1/document/2",
            "content://other/document/1/children", "content://other/document/",
            "content://other/image/1", "content://other/document/..",
            "content://other/document/1?x=2", "content://other/document/1#extra",
            "content://other/document/1%00", "content://other/document/1%ZZ",
            "content://other/document/1\n", "content://other/document/" + "x".repeat(8192)
        )) assertFalse(raw, singleDocumentUri(raw, "demo.app"))
    }

    @Test fun grantMustReadOnlyTheExactUri() {
        assertTrue(exactReadGrant { descendant -> !descendant })
        assertFalse(exactReadGrant { true })
        assertFalse(exactReadGrant { false })
        assertFalse(exactReadGrant { descendant -> descendant })
    }

    @Test fun displayNameCannotAlterTheReviewLayout() {
        assertNull(pickedDisplayName(null))
        assertNull(pickedDisplayName("   "))
        assertEquals("旅程.xlsx", pickedDisplayName("../旅程.xlsx"))
        assertEquals("a_b_c_d", pickedDisplayName("a\nb\u202ec\u2028d"))
        assertTrue(requireNotNull(pickedDisplayName("字".repeat(180) + ".mp4")).endsWith(".mp4"))
    }
}
