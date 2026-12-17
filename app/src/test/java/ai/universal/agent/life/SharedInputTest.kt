package ai.universal.agent.life

import ai.universal.agent.files.DocumentText
import org.junit.Assert.*
import org.junit.Test

class SharedInputTest {
    private val pkg = "ai.universal.agent"
    private val one = "content://photos.example/picture/1"
    private val two = "content://10@docs.example/document/%E6%B1%89%E5%AD%97"
    private val three = "content://docs.example/document/3?source=picker"

    private fun parse(
        mime: String? = "text/plain", texts: List<String> = emptyList(), streams: List<String> = emptyList(),
        clipText: List<String> = emptyList(), clipUris: List<String> = emptyList(),
        multiple: Boolean = false, read: Boolean = true, granted: (String) -> Boolean = { true }
    ) = selectSharedContent(mime, multiple, pkg, texts, streams, clipText, clipUris, read, granted)

    private fun reject(block: () -> Unit) = assertThrows(IllegalArgumentException::class.java) { block() }

    @Test fun textPreservesEmojiSpacingAndLineBreaksAndDoesNotReadTheLinkPreview() {
        val text = "  明天去哪儿 🗺️\r\nhttps://example.org/path?tag=南山  "
        val result = parse("Text/Plain; charset=UTF-8", listOf(text), clipText = listOf(text), clipUris = listOf(one),
            read = false) { error("preview should not be read") }
        assertEquals(text, result.first)
        assertTrue(result.second.isEmpty())
        assertEquals(text, parse("text/html", clipText = listOf(text)).first)
    }

    @Test fun webLinksAreOnlyTextAndNeverFileInputs() {
        val link = "https://example.org/路线"
        assertEquals(link, parse("text/uri-list", clipUris = listOf(link), read = false).first)
        assertEquals(link, parse(texts = listOf(link), clipUris = listOf(link)).first)
        reject { parse("image/jpeg", streams = listOf(link)) }
        reject { parse(streams = listOf(link)) }
    }

    @Test fun mixedShareKeepsCaptionOrderAndChecksEachUniqueGrantOnce() {
        val checked = mutableListOf<String>()
        val result = parse("*/*", listOf("车票", "会议材料"), listOf(two, one, three),
            clipText = listOf("车票", "会议材料"), clipUris = listOf(one, two, three, three), multiple = true) {
            checked.add(it)
            true
        }
        assertEquals("车票\n会议材料", result.first)
        assertEquals(listOf(two, one, three), result.second)
        assertEquals(result.second, checked)
        assertEquals(listOf(two), parse("application/pdf", clipUris = listOf(two)).second)
    }

    @Test fun fileTypesAreBoundedAndFileOnlyMimeCannotMasqueradeAsText() {
        for (type in listOf("image/jpeg", "image/png", "image/gif", "image/webp", "image/*", "application/pdf",
            DocumentText.WORD, DocumentText.SLIDES, "text/markdown", "text/plain", "text/csv")) {
            assertEquals(listOf(one), parse(type, streams = listOf(one)).second)
        }
        for (type in listOf(null, "", "video/mp4", "application/zip", "image/svg+xml", "*/*")) {
            reject { parse(type, streams = listOf(one)) }
        }
        reject { parse("image/png", texts = listOf("missing file")) }
        reject { parse() }
        reject { parse(texts = listOf(" \n\t ")) }
    }

    @Test fun noAccessDoesNotFallBackToReadingTheOtherFilesOrJustTheCaption() {
        reject { parse(streams = listOf(one), read = false) { error("missing grant flag") } }
        reject { parse("image/*", listOf("餐厅"), listOf(one, two), multiple = true) { it != two } }
        reject { parse("image/png", streams = listOf(two), clipUris = listOf(one)) }
        reject { parse("image/png", streams = listOf(one), clipUris = listOf(one, two)) }
    }

    @Test fun unsafeUrisAreRejectedBeforeAnyGrantOrContentChecks() {
        for (raw in listOf("file:///sdcard/x", "content://$pkg.files/camera/p.jpg",
            "content://10@$pkg.files/other/data", "content://AI.UNIVERSAL.AGENT.FILES/camera/x",
            "content://ai.universal.agent%2efiles/foo", "content://user@fake@provider/1", "content:///missing",
            "content://example#alias", "content://docs/abc\u0000", "content://docs\\wrong/data",
            "content://docs/abc%00", "content://docs/abc%0a", "content://docs/abc%xy",
            "android.resource://$pkg/res", "intent://example", "content://docs/" + "x".repeat(8192))) {
            val thrown = reject { parse("image/png", streams = listOf(raw)) { error("not a trusted content URI") } }
            assertFalse(thrown.message.orEmpty().contains(raw))
        }
    }

    @Test fun attachmentAndCombinedTextLimitsNeverTruncate() {
        reject { parse("image/*", streams = listOf(one, two, three, "content://photos/4"), multiple = true) }
        val exact = "字".repeat(64_000)
        assertEquals(exact, parse(texts = listOf(exact), clipText = listOf(exact)).first)
        reject { parse(texts = listOf(exact + "x")) }
        reject { parse(texts = listOf("A".repeat(32_000), "B".repeat(32_000)), multiple = true) }
        assertEquals(64_000, parse(texts = listOf("A".repeat(32_000), "B".repeat(31_999)), multiple = true).first.length)
    }

    @Test fun malformedUnicodeAndControlBytesAreRejectedWithoutEchoingTheInput() {
        for (bad in listOf("abc\uD800", "\uDC00abc", "a\u0000b", "\u001B[0m")) {
            val thrown = reject { parse(texts = listOf(bad)) }
            assertFalse(thrown.message.orEmpty().contains(bad))
        }
    }
}
