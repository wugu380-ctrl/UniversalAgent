package ai.universal.agent.files

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.widget.TextView
import android.widget.Toast
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import io.noties.markwon.AbstractMarkwonPlugin
import io.noties.markwon.Markwon
import io.noties.markwon.MarkwonConfiguration
import io.noties.markwon.MarkwonVisitor
import io.noties.markwon.core.MarkwonTheme
import io.noties.markwon.ext.strikethrough.StrikethroughPlugin
import io.noties.markwon.ext.tables.TablePlugin
import io.noties.markwon.ext.tables.TableTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.withContext
import org.commonmark.node.SoftLineBreak
import org.commonmark.node.Text as TextNode

/** Render on a worker; skip obsolete streaming frames and keep the last good frame on screen. */
@Composable
fun Markdown(text: String) {
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    val foreground = colors.onSurface.toArgb()
    val latest by rememberUpdatedState(text)
    var clickedUrl by remember { mutableStateOf<Uri?>(null) }
    val engine = remember(context, colors) {
        createRenderer(context, colors) { clickedUrl = it }
    }
    var rendered by remember(engine) { mutableStateOf<Spanned?>(null) }
    LaunchedEffect(engine) {
        snapshotFlow { latest }.conflate().collect { raw ->
            rendered = withContext(Dispatchers.Default) {
                if (raw.length > 100_000 || raw.lineSequence().any { s -> s.count { it == '|' } > 16 }) {
                    SpannableString(raw)
                } else {
                    runCatching { engine.toMarkdown(raw) }.getOrElse { SpannableString(raw) }
                }
            }
        }
    }
    AndroidView(
        modifier = Modifier.fillMaxWidth(),
        factory = {
            TextView(it).apply {
                textSize = 16f
                includeFontPadding = false
                setLineSpacing(0f, 1.25f)
                setTextIsSelectable(true)
                this.text = text
            }
        },
        update = { view ->
            view.setTextColor(foreground)
            val current = rendered
            if (current != null && view.tag !== current) {
                engine.setParsedMarkdown(view, current)
                view.tag = current
            }
        }
    )
    clickedUrl?.let { target ->
        AlertDialog(
            onDismissRequest = { clickedUrl = null },
            title = { Text("在浏览器中打开链接？") },
            text = { Text(target.toString(), maxLines = 8) },
            confirmButton = {
                TextButton(onClick = {
                    clickedUrl = null
                    runCatching {
                        context.startActivity(Intent(Intent.ACTION_VIEW, target).addCategory(Intent.CATEGORY_BROWSABLE))
                    }.onFailure { Toast.makeText(context, "无法打开链接", Toast.LENGTH_SHORT).show() }
                }) { Text("打开") }
            },
            dismissButton = { TextButton(onClick = { clickedUrl = null }) { Text("取消") } }
        )
    }
}

private val inlineMath = Regex("""\$\$([^$\n]{1,180})\$\$|(?<!\$)\$(?!\s)([^$\n]{1,180})(?<!\s)\$(?![\d$])""")
private val escapedMath = Regex("""\\\((.{1,180}?)\\\)|\\\[(.{1,180}?)\\]""")
private val multilineMath = Regex("""(?m)^(?:\$\$|\\\[)\s*\n([^$\n]{1,180})\n\s*(?:\$\$|\\\])\s*$""")

private fun normalizedMath(text: String): String {
    if ("\\(" !in text && "\\[" !in text && "$$" !in text) return text
    if ('\u0060' in text || "~~~" in text) return text
    val blocks = multilineMath.replace(text) { "\n$$" + it.groupValues[1] + "$$\n" }
    return escapedMath.replace(blocks) { "$" + (it.groups[1]?.value ?: it.groupValues[2]) + "$" }
}

private fun createRenderer(context: Context, colors: ColorScheme, open: (Uri) -> Unit): Markwon {
    val dark = colors.surface.luminance() < .5f
    val primary = colors.primary.toArgb()
    val table = TableTheme.buildWithDefaults(context)
        .tableBorderColor(colors.outlineVariant.toArgb())
        .tableHeaderRowBackgroundColor(colors.primaryContainer.copy(alpha = .55f).toArgb())
        .tableOddRowBackgroundColor(colors.surfaceVariant.copy(alpha = .28f).toArgb()).build()
    return Markwon.builder(context)
        .usePlugin(TablePlugin.create(table))
        .usePlugin(StrikethroughPlugin.create())
        // No HTML, WebView, JavaScript, remote images or automatic navigation.
        .usePlugin(object : AbstractMarkwonPlugin() {
            override fun configureTheme(builder: MarkwonTheme.Builder) {
                builder.linkColor(primary).listItemColor(primary).blockQuoteColor(primary)
                    .codeBackgroundColor(colors.surfaceVariant.toArgb())
                    .codeBlockBackgroundColor(colors.surfaceContainerHigh.toArgb())
                    .headingTextSizeMultipliers(floatArrayOf(1.45f, 1.3f, 1.2f, 1.12f, 1.06f, 1f))
            }

            override fun configureConfiguration(builder: MarkwonConfiguration.Builder) {
                builder.syntaxHighlight { _, code -> highlight(code, dark) }
                builder.linkResolver { view, link ->
                    val target = Uri.parse(link)
                    if (target.scheme in setOf("https", "http") && !target.host.isNullOrBlank() &&
                        target.userInfo == null && link.none { it == '\\' || it.isISOControl() }) {
                        open(target)
                    } else {
                        Toast.makeText(view.context, "仅支持普通网页链接", Toast.LENGTH_SHORT).show()
                    }
                }
            }

            override fun processMarkdown(markdown: String): String = normalizedMath(markdown)

            override fun configureVisitor(builder: MarkwonVisitor.Builder) {
                builder.on(SoftLineBreak::class.java) { visitor, _ -> visitor.ensureNewLine() }
                builder.on(TextNode::class.java) { visitor, node ->
                    val raw = node.literal
                    var from = 0
                    for (m in inlineMath.findAll(raw)) {
                        val expression = FormulaParser.parse(m.groups[1]?.value ?: m.groupValues[2]) ?: continue
                        visitor.builder().append(raw.substring(from, m.range.first))
                        val start = visitor.length()
                        visitor.builder().append(m.value)
                        visitor.setSpans(start, FormulaSpan(expression))
                        from = m.range.last + 1
                    }
                    visitor.builder().append(raw.substring(from))
                }
            }
        }).build()
}

private val tokens = Regex(
    """//[^\n]*|#[^\n]*|"[^"\n]*"|'[^'\n]*'|\b\d+(?:\.\d+)?\b|\b(?:fun|val|var|in|is|object|const|void|int|float|string|public|private|static|final|new|this|class|def|function|interface|enum|return|if|else|elif|for|while|when|let|case|switch|break|continue|try|except|catch|throw|from|import|package|async|await|true|false|null|True|False|None|select|SELECT|WHERE|FROM|AS|JOIN|ON)\b"""
)

private fun highlight(code: String, dark: Boolean): CharSequence {
    if (code.length > 24_000) return code
    val result = SpannableString(code)
    for (token in tokens.findAll(code).take(1200)) {
        val color = when (token.value.first()) {
            '/', '#' -> if (dark) 0xffb1aac0 else 0xff6e6980
            '\'', '"' -> if (dark) 0xff78dec2 else 0xff08735c
            in '0'..'9' -> if (dark) 0xffffb690 else 0xffb14c16
            else -> if (dark) 0xffcab2ff else 0xff6741be
        }
        result.setSpan(
            ForegroundColorSpan(color.toInt()), token.range.first, token.range.last + 1,
            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
        )
    }
    return result
}
