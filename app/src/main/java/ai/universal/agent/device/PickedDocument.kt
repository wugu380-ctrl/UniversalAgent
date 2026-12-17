package ai.universal.agent.device

import ai.universal.agent.files.DocumentText
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Process
import android.os.UserHandle
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document

internal enum class DocumentUse { SHARE, VIEW }

/** The caller picks a single document from a visible system picker, never a folder or arbitrary URI. */
internal fun systemDocumentPicker(context: Context, types: Array<String>, localOnly: Boolean): Intent? {
    if (types.isEmpty()) return null
    val picker = Intent(Intent.ACTION_OPEN_DOCUMENT)
        .addCategory(Intent.CATEGORY_OPENABLE)
        .setType("*/*")
        .putExtra(Intent.EXTRA_MIME_TYPES, types)
        .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, false)
        .putExtra(Intent.EXTRA_LOCAL_ONLY, localOnly)
    val flags = PackageManager.MATCH_DEFAULT_ONLY or PackageManager.MATCH_SYSTEM_ONLY
    val target = runCatching {
        publicActivities(context, picker, flags).firstOrNull { it.activityInfo.applicationInfo.systemApp }
    }.getOrNull()?.activityInfo ?: return null
    return picker.setClassName(target.packageName, target.name)
}

/** Kept in memory only until the user confirms or dismisses this single handoff. */
@ConsistentCopyVisibility
data class PickedDocument internal constructor(
    val name: String,
    val mime: String,
    internal val uri: Uri,
    internal val use: DocumentUse,
    private val providerUid: Int,
    private val targetPackage: String,
    private val targetUid: Int
) {
    internal fun forTarget(entry: AppEntry) = targetPackage == entry.packageName && targetUid == entry.uid

    internal fun stillReadable(context: Context) = documentOwner(context, uri) == providerUid

    override fun toString() = "PickedDocument()"
}

private val authorityPattern = Regex("""[A-Za-z0-9_.-]{1,255}""")
private val invalidEscape = Regex("""%(?:0[0-9a-fA-F]|1[0-9a-fA-F]|7[fF]|(?![0-9a-fA-F]{2}))""")

/** An opaque document ID can contain an encoded slash. A path with additional segments is invalid. */
internal fun singleDocumentUri(raw: String, ownPackage: String): Boolean {
    if (raw.length !in 1..8192 || !raw.startsWith("content://") ||
        raw.any { it.isISOControl() || it.isWhitespace() || it in "\\?#" } ||
        invalidEscape.containsMatchIn(raw)) return false
    val parts = raw.removePrefix("content://").split('/', limit = 4)
    return parts.size == 3 && authorityPattern.matches(parts[0]) &&
        !parts[0].equals("$ownPackage.files", ignoreCase = true) &&
        parts[1] == "document" && parts[2].isNotEmpty() && parts[2] != "." && parts[2] != ".."
}

// A previously held prefix grant would also cover a descendant. Check the effective permission
// without querying or opening a child.
internal fun exactReadGrant(canRead: (descendant: Boolean) -> Boolean) = canRead(false) && !canRead(true)

@Suppress("DEPRECATION")
private fun documentOwner(context: Context, uri: Uri): Int? {
    if (!singleDocumentUri(uri.toString(), context.packageName) || DocumentsContract.isTreeUri(uri)) return null
    val read = exactReadGrant { descendant ->
        val probe = if (descendant) Uri.withAppendedPath(uri, "children") else uri
        context.checkUriPermission(probe, Process.myPid(), Process.myUid(), Intent.FLAG_GRANT_READ_URI_PERMISSION) ==
            PackageManager.PERMISSION_GRANTED
    }
    if (!read || !DocumentsContract.isDocumentUri(context, uri)) return null
    val authority = uri.authority ?: return null
    val provider = context.packageManager.resolveContentProvider(authority, 0) ?: return null
    val app = provider.applicationInfo ?: return null
    if (!provider.exported || !provider.enabled || !provider.grantUriPermissions || !app.enabled ||
        provider.packageName == context.packageName || app.uid < 0 || app.uid == Process.myUid() ||
        UserHandle.getUserHandleForUid(app.uid) != Process.myUserHandle()) return null
    return app.uid
}

internal fun pickedDisplayName(raw: String?): String? {
    if (raw.isNullOrBlank()) return null
    return DocumentText.safeName(raw.replace('\u2028', '_').replace('\u2029', '_'))
}

/** Only metadata columns are requested. No stream is opened or copied, even for cloud providers. */
internal fun readPickedMetadata(
    context: Context, entry: AppEntry, source: Uri, types: Array<String>, use: DocumentUse
): PickedDocument? {
    val uri = Uri.parse(source.toString())
    val owner = documentOwner(context, uri) ?: return null
    val resolver = context.contentResolver
    val mime = resolver.getType(uri)?.lowercase() ?: return null
    if (mime !in types) return null
    val columns = arrayOf(Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE, Document.COLUMN_FLAGS)
    val name = resolver.query(uri, columns, null, null, null)?.use { cursor ->
        if (!cursor.moveToFirst()) return null
        val mimeColumn = cursor.getColumnIndexOrThrow(Document.COLUMN_MIME_TYPE)
        val flags = cursor.getInt(cursor.getColumnIndexOrThrow(Document.COLUMN_FLAGS))
        if (!mime.equals(cursor.getString(mimeColumn), ignoreCase = true) ||
            flags and Document.FLAG_VIRTUAL_DOCUMENT != 0) return null
        pickedDisplayName(cursor.getString(cursor.getColumnIndexOrThrow(Document.COLUMN_DISPLAY_NAME)))
    } ?: return null
    return PickedDocument(name, mime, uri, use, owner, entry.packageName, entry.uid)
}
