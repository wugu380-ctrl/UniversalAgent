package ai.universal.agent.files

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.io.StringReader
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.util.zip.ZipFile
import javax.xml.parsers.SAXParserFactory
import org.xml.sax.Attributes
import org.xml.sax.InputSource
import org.xml.sax.helpers.DefaultHandler

/** No paths supplied by content providers or agent calls are used as directories. */
internal object DocumentText {
    const val MAX_CHARS = 64_000
    const val MAX_BYTES = 12 * 1024 * 1024
    const val PDF_BYTES = 4 * 1024 * 1024
    const val WORD = "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
    const val SLIDES = "application/vnd.openxmlformats-officedocument.presentationml.presentation"
    private val forbidden = Regex("""[\\/:*?"<>|\p{Cc}\p{Cf}]""")
    private val slidePath = Regex("""ppt/slides/slide([0-9]{1,5})\.xml""")
    private val formats = mapOf("md" to "text/markdown", "txt" to "text/plain", "csv" to "text/csv")

    fun safeName(name: String): String {
        val flat = name.take(2048).substringAfterLast('/').substringAfterLast('\\')
            .replace(forbidden, "_").trim { it <= ' ' || it == '.' }
        // A 60-character name also fits a 255-byte file system component in UTF-8.
        val short = if (flat.length <= 60) flat else {
            flat.take(42).dropLastWhile(Char::isHighSurrogate) + "…" +
                flat.takeLast(17).dropWhile(Char::isLowSurrogate)
        }
        return short.ifBlank { "附件" }
    }

    fun generatedType(name: String, text: String): String {
        require(name == safeName(name)) { "请使用 60 个字符以内的文件名，不要包含路径或特殊字符" }
        checkText(text)
        val ext = name.substringAfterLast('.', "").lowercase()
        if (ext == "csv") checkCsv(text)
        return formats[ext]
            ?: throw IllegalArgumentException("仅支持生成 .md、.txt 和 .csv 文件")
    }

    // Generated data can be opened in spreadsheet software. Reject formula cells, including
    // quoted cells and whitespace-prefixed formulas, instead of silently rewriting the data.
    private fun checkCsv(text: String) {
        var beginning = true
        val validNumber = Regex("""[+-](?:\d+(?:\.\d*)?|\.\d+)(?:[Ee][+-]?\d+)?%?""")
        for ((index, ch) in text.withIndex()) {
            when {
                ch in ",;\t\r\n" -> beginning = true
                !beginning || ch == '"' || ch.isWhitespace() || ch == '\uFEFF' -> continue
                else -> {
                    if (ch in "=+@-＝＋－＠") {
                        val end = text.indexOfAny(charArrayOf(',', ';', '"', '\t', '\r', '\n'), index)
                        val cell = text.substring(index, if (end < 0) text.length else end).trim()
                        require(validNumber.matches(cell)) { "请把 CSV 中的公式替换成纯文本或数值" }
                    }
                    beginning = false
                }
            }
        }
    }

    fun copyBounded(input: InputStream, output: OutputStream, limit: Int, message: String): Int {
        val buf = ByteArray(16 * 1024)
        var written = 0
        while (true) {
            val count = input.read(buf)
            if (count < 0) break
            require(count > 0 && count <= limit - written) { message }
            output.write(buf, 0, count)
            written += count
        }
        return written
    }

    private fun decode(bytes: ByteArray): String {
        val encoding = when (bytes.take(2)) {
            listOf(0xFF.toByte(), 0xFE.toByte()), listOf(0xFE.toByte(), 0xFF.toByte()) -> Charsets.UTF_16
            else -> Charsets.UTF_8
        }
        return try {
            encoding.newDecoder().decode(ByteBuffer.wrap(bytes)).toString().removePrefix("\uFEFF")
        } catch (_: CharacterCodingException) {
            throw IllegalArgumentException("无法读取此格式，请转换为 UTF-8 文本、PDF、DOCX 或 PPTX")
        }
    }

    fun read(file: File, mime: String): String {
        val text = if (mime == WORD || mime == SLIDES) {
            try {
                officeText(file, mime)
            } catch (e: IllegalArgumentException) {
                throw e
            } catch (_: Exception) {
                throw IllegalArgumentException("文档无法读取，请检查文件是否损坏或加密")
            }
        } else {
            require(file.length() <= MAX_CHARS * 4L + 3) { "文本过长，请截取至 64,000 字符以内" }
            decode(file.readBytes())
        }
        return checkText(text)
    }

    private fun checkText(text: String): String {
        require(text.isNotBlank()) { "没有读到文字，请选择其他文件" }
        require(text.length <= MAX_CHARS) { "文本过长，请截取至 64,000 字符以内" }
        require(text.none { it.isISOControl() && it !in "\t\r\n" }) { "此文件不是可读文本" }
        return text
    }

    // Deliberately limited to body/slide text. Never unpack paths, execute macros, or follow links.
    private fun officeText(file: File, mime: String): String = ZipFile(file).use { zip ->
        require(zip.size() <= 4096) { "文档过于复杂，请导出为文本后重试" }
        val parts = if (mime == WORD) {
            listOfNotNull(zip.getEntry("word/document.xml"))
        } else {
            zip.entries().asSequence().filter { slidePath.matches(it.name) }
                .sortedBy { slidePath.matchEntire(it.name)!!.groups[1]!!.value.toInt() }.toList()
        }
        require(parts.size in 1..300) { "未找到正文或幻灯片超过 300 页" }
        val result = StringBuilder()
        val factory = SAXParserFactory.newInstance().apply { isNamespaceAware = true }
        var remaining = MAX_BYTES
        var foundText = false
        parts.forEachIndexed { index, entry ->
            val output = ByteArrayOutputStream()
            remaining -= zip.getInputStream(entry).use {
                copyBounded(it, output, minOf(remaining, 4 * 1024 * 1024), "文档解压后过大，请分段发送")
            }
            // Decode once and parse the very same characters. A byte-level filter alone can
            // miss a DTD encoded as UTF-16. XML has no case-insensitive entity declaration.
            val xml = decode(output.toByteArray())
            require("<!DOCTYPE" !in xml && "<!ENTITY" !in xml) { "不支持包含 DTD 的文档" }
            if (mime == SLIDES) result.append("\n第 ${index + 1} 页\n")
            val handler = object : DefaultHandler() {
                var insideText = false

                override fun resolveEntity(publicId: String?, systemId: String?) =
                    throw IllegalArgumentException("不支持外部实体")

                override fun startElement(uri: String?, name: String, qName: String?, attrs: Attributes?) {
                    when (name) {
                        "t" -> insideText = true
                        "br" -> result.append('\n')
                        "tab" -> result.append('\t')
                    }
                }

                override fun characters(chars: CharArray, start: Int, length: Int) {
                    if (insideText) {
                        result.append(chars, start, length)
                        if (!foundText && (start until start + length).any { !chars[it].isWhitespace() }) {
                            foundText = true
                        }
                    }
                    require(result.length <= MAX_CHARS) { "文档文字超过 64,000 字符，请分段发送" }
                }

                override fun endElement(uri: String?, name: String, qName: String?) {
                    if (name == "t") insideText = false
                    if (name == "p" && result.isNotEmpty() && result.last() != '\n') result.append('\n')
                }
            }
            factory.newSAXParser().parse(InputSource(StringReader(xml)), handler)
        }
        require(foundText) { "未提取到文字，请使用含文字的文档" }
        result.toString().trim()
    }
}
