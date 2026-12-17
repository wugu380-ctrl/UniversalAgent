package ai.universal.agent.life

import ai.universal.agent.files.DocumentText
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Process
import androidx.core.content.IntentCompat

internal data class SharedInput(val text: String, val uris: List<Uri>) {
    override fun toString() = "SharedInput(files=" + uris.size + ")"
}

private const val INVALID = "无法读取这次分享，请在原应用中重新分享。"
private const val UNSUPPORTED = "请分享文字、网页链接、图片、PDF、DOCX、PPTX 或文本文件。"
private const val NO_ACCESS = "没有收到文件的读取授权，请重新分享或使用系统文件选择器。"
private const val TOO_LARGE = "分享文字最多 64000 个字符，请缩短内容后重试。"
private const val TOO_MANY = "每次最多分享 3 个附件，请重新选择。"
private const val MAX_PARTS = 64
private class ShareError(reason: String) : IllegalArgumentException(reason)

private fun checkShare(ok: Boolean, message: String = INVALID) {
    if (!ok) throw ShareError(message)
}

// Never coerce ClipData to text. That operation can open a provider or serialize a nested Intent.
// The activity retains the grants while the user decides whether to copy files into the draft.
internal fun parseSharedInput(context: Context, intent: Intent): SharedInput = try {
    val multiple = intent.action == Intent.ACTION_SEND_MULTIPLE
    checkShare(multiple || intent.action == Intent.ACTION_SEND)
    val streams: List<Uri> = when {
        !intent.hasExtra(Intent.EXTRA_STREAM) -> emptyList()
        multiple -> IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
            ?: throw ShareError(INVALID)
        else -> listOf(IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
            ?: throw ShareError(INVALID))
    }
    val text: List<CharSequence> = when {
        !intent.hasExtra(Intent.EXTRA_TEXT) -> emptyList()
        multiple -> intent.getCharSequenceArrayListExtra(Intent.EXTRA_TEXT)
            ?: intent.getCharSequenceArrayExtra(Intent.EXTRA_TEXT)?.toList()
            ?: listOf(intent.getCharSequenceExtra(Intent.EXTRA_TEXT) ?: throw ShareError(INVALID))
        else -> listOf(intent.getCharSequenceExtra(Intent.EXTRA_TEXT) ?: throw ShareError(INVALID))
    }
    val clip = intent.clipData
    val count = clip?.itemCount ?: 0
    checkShare(count in 0..MAX_PARTS && streams.size <= MAX_PARTS && text.size <= MAX_PARTS)
    val items = if (clip == null) emptyList() else List(count) { clip.getItemAt(it) }
    // With an explicit ClipData the system grants its URIs, not arbitrary EXTRA_STREAM values.
    // A text-only clip must never be used to borrow a read grant from an earlier share.
    if (clip != null && streams.isNotEmpty()) checkShare(items.any { it.uri != null }, NO_ACCESS)
    val read = Intent.FLAG_GRANT_READ_URI_PERMISSION
    val (body, files) = selectSharedContent(
        mime = intent.type, multiple = multiple, packageName = context.packageName,
        extraText = text.map { it.toString() }, streams = streams.map { it.toString() },
        clipText = items.mapNotNull { it.text?.toString() }, clipUris = items.mapNotNull { it.uri?.toString() },
        readFlag = intent.flags and read != 0
    ) { raw ->
        // Check explicit URI grants only. General provider access is insufficient.
        context.checkUriPermission(Uri.parse(raw), Process.myPid(), Process.myUid(), read) ==
            PackageManager.PERMISSION_GRANTED
    }
    SharedInput(body, files.map { Uri.parse(it) })
} catch (e: ShareError) {
    throw e
} catch (_: RuntimeException) {
    // Malformed parcels, mismatched list elements and permission exceptions can contain sensitive data.
    throw ShareError(INVALID)
}

private val textTypes = setOf("text/plain", "text/markdown", "text/csv", "text/html", "text/uri-list", "text/*")
private val fileTypes = setOf("image/*", "image/jpeg", "image/jpg", "image/png", "image/gif", "image/webp",
    "application/pdf", DocumentText.WORD, DocumentText.SLIDES)
private val provider = Regex("""(?:[0-9]{1,10}@)?[A-Za-z0-9_.-]{1,255}""")
private val invalidEscape = Regex("""%(?:0[0aAdD]|(?![0-9a-fA-F]{2}))""")

private fun validContentUri(raw: String, packageName: String): Boolean {
    if (raw.length !in 1..8192 || !raw.startsWith("content://") ||
        raw.any { it.isISOControl() || it == '\\' || it == '#' || it.isWhitespace() } ||
        invalidEscape.containsMatchIn(raw)) return false
    val authority = raw.removePrefix("content://").substringBefore('/').substringBefore('?')
    // Restrict the encoded authority too, including Android's optional work-profile user prefix.
    return provider.matches(authority) && !authority.substringAfter('@').equals("$packageName.files", true)
}

// Isolate the policy from the Android boundary so URI selection and all-or-nothing failures can be tested offline.
internal fun selectSharedContent(
    mime: String?, multiple: Boolean, packageName: String, extraText: List<String>, streams: List<String>,
    clipText: List<String>, clipUris: List<String>, readFlag: Boolean, canRead: (String) -> Boolean
): Pair<String, List<String>> {
    val type = mime.orEmpty().substringBefore(';').trim().lowercase()
    val textual = type in textTypes
    checkShare(textual || type in fileTypes || multiple && type == "*/*", UNSUPPORTED)
    val plain = extraText.ifEmpty { clipText }.toMutableList()
    val uris = linkedSetOf<String>()
    uris.addAll(streams)
    for (raw in clipUris) {
        if (textual && (raw.startsWith("https://", true) || raw.startsWith("http://", true))) {
            if (raw !in plain) plain.add(raw)
        } else if (streams.isEmpty() && textual && extraText.any { it.isNotBlank() } && raw.startsWith("content://")) {
            // Android Sharesheet previews may carry a thumbnail alongside a text-only link.
            continue
        } else {
            uris.add(raw)
        }
    }
    checkShare(uris.size <= 3, TOO_MANY)
    checkShare(textual || uris.isNotEmpty(), UNSUPPORTED)
    checkShare(plain.sumOf { it.length.toLong() } + (plain.size - 1).coerceAtLeast(0) <= DocumentText.MAX_CHARS,
        TOO_LARGE)
    val body = plain.joinToString("\n")
    checkShare(body.isNotBlank() || uris.isNotEmpty(), UNSUPPORTED)
    checkShare(body.indices.none { i ->
        val c = body[i]
        when {
            c.isHighSurrogate() -> body.getOrNull(i + 1)?.isLowSurrogate() != true
            c.isLowSurrogate() -> body.getOrNull(i - 1)?.isHighSurrogate() != true
            else -> c.isISOControl() && c !in "\t\r\n"
        }
    })
    if (uris.isNotEmpty()) {
        checkShare(readFlag && uris.all { validContentUri(it, packageName) }, NO_ACCESS)
        // If both channels exist, only import streams actually represented in the grant-bearing clip.
        checkShare(clipUris.isEmpty() || streams.isEmpty() || streams.toSet() == clipUris.toSet(), NO_ACCESS)
        checkShare(uris.all(canRead), NO_ACCESS)
    }
    return body to uris.toList()
}
