package ai.universal.agent.files

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class DocumentTextTest {
    @get:Rule val temp = TemporaryFolder()

    private fun archive(vararg parts: Pair<String, String>): File = temp.newFile().also { file ->
        ZipOutputStream(file.outputStream()).use { zip ->
            for ((name, text) in parts) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(text.toByteArray())
                zip.closeEntry()
            }
        }
    }

    private fun refused(action: () -> Unit) {
        assertThrows(IllegalArgumentException::class.java, action)
    }

    @Test fun generatedFilesStayInTheirOwnDirectory() {
        assertEquals("text/markdown", DocumentText.generatedType("笔记.md", "# 今天"))
        assertEquals("text/plain", DocumentText.generatedType("结果.TXT", "完成"))
        for (bad in listOf("../a.md", "a/b.md", """C:\tmp\a.md""", ".txt", "a.md.exe", "a\u202e.md", "a\n.md")) {
            refused { DocumentText.generatedType(bad, "text") }
        }
        refused { DocumentText.generatedType("test.csv", "") }
        refused { DocumentText.generatedType("test.txt", "x".repeat(64_001)) }
        assertEquals("文件.md", DocumentText.safeName("../../文件.md"))
        val long = DocumentText.safeName("📄".repeat(60) + ".md")
        assertTrue(long.length <= 60 && long.endsWith(".md"))
        assertEquals(long, String(long.toByteArray()))
    }

    @Test fun riskySpreadsheetCellsAreRejectedButNumbersArePreserved() {
        assertEquals("text/csv", DocumentText.generatedType("统计.csv", "A,B,C\n-2,+3.2,-4E-6"))
        for (cell in listOf("=1+1", "  \"=SUM(A1)\"", "\t+1+1", "-A1", "@FUNCTION", "＝A1")) {
            refused { DocumentText.generatedType("数据.csv", "序号,内容\n1,$cell") }
        }
    }

    @Test fun streamingSourceCannotExceedLimitEvenWithNoAdvertisedLength() {
        val out = ByteArrayOutputStream()
        assertEquals(3, DocumentText.copyBounded("abc".byteInputStream(), out, 3, "limit"))
        refused { DocumentText.copyBounded(ByteArray(100_000).inputStream(), out, 16, "limit") }
        assertEquals(3, out.size())
    }

    @Test fun strictDecodingAndBinaryRejection() {
        val doc = temp.newFile()
        for (charset in listOf(Charsets.UTF_8, Charsets.UTF_16)) {
            doc.writeBytes("中文".toByteArray(charset))
            assertEquals("中文", DocumentText.read(doc, "text/plain"))
        }
        doc.writeBytes(byteArrayOf(0x80.toByte(), 0x81.toByte()))
        refused { DocumentText.read(doc, "text/plain") }
        doc.writeText("abc\u0000xyz")
        refused { DocumentText.read(doc, "text/plain") }
        doc.writeText("a".repeat(64_001))
        refused { DocumentText.read(doc, "text/plain") }
    }

    @Test fun wordUsesOnlyDocumentBodyWithoutResolvingExternalLinks() {
        val doc = archive(
            "word/document.xml" to """<w:document xmlns:w="word"><w:p><w:t>A &amp; B</w:t></w:p><w:p><w:t>正文</w:t></w:p></w:document>""",
            "word/comments.xml" to "<t>不要发送</t>"
        )
        assertEquals("A & B\n正文", DocumentText.read(doc, DocumentText.WORD))
        val malicious = archive(
            "word/document.xml" to """<!DOCTYPE doc [<!ENTITY value "injected">]><doc><t>&value;</t></doc>"""
        )
        refused { DocumentText.read(malicious, DocumentText.WORD) }
    }

    @Test fun onlyNumberedSlidesAreReadInNumericOrder() {
        val presentation = archive(
            "ppt/slides/slide10.xml" to "<p><t>末页</t></p>",
            "ppt/slides/slide2.xml" to "<p><t>起点</t></p>",
            "ppt/notesSlides/notesSlide2.xml" to "<p><t>演讲备注</t></p>"
        )
        val text = DocumentText.read(presentation, DocumentText.SLIDES)
        assertTrue(text.indexOf("起点") in 0 until text.indexOf("末页"))
        assertFalse("演讲备注" in text)
        val empty = archive("ppt/slides/slide1.xml" to "<p/>")
        refused { DocumentText.read(empty, DocumentText.SLIDES) }
    }

    @Test fun compressedDocumentHasIndependentExpansionBudget() {
        val bomb = archive("word/document.xml" to "<p>" + " ".repeat(4 * 1024 * 1024) + "</p>")
        assertTrue(bomb.length() < 10_000)
        refused { DocumentText.read(bomb, DocumentText.WORD) }
    }

    @Test fun formulaSubsetIsBoundedAndLeavesUnknownCommandsAlone() {
        val parsed = FormulaParser.parse("""x=\frac{-b\pm\sqrt{b^2-4ac}}{2a}""")
        assertTrue(parsed is Formula.Row && parsed.parts.last() is Formula.Fraction)
        assertNull(FormulaParser.parse("""\unknown{5}"""))
        assertNull(FormulaParser.parse("""\frac{1}"""))
        assertNull(FormulaParser.parse("{".repeat(30) + "x" + "}".repeat(30)))
        assertNull(FormulaParser.parse("x".repeat(181)))
    }
}
