package ai.universal.agent.device

import ai.universal.agent.files.DocumentText
import ai.universal.agent.life.LifeAction
import android.app.Activity
import android.app.SearchManager
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.CalendarContract
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.Collator
import java.util.Locale
import java.util.UUID

/** These are intent-filter matches. They do not prove that a third party will complete the task. */
enum class AppAbility(val label: String) {
    OPEN("打开"), SEARCH("站内搜索"), VIEW("打开文件"), TEXT("文字"), IMAGE("图片"), PDF("PDF"),
    WORD("Word"), EXCEL("Excel"), PPT("PPT"), AUDIO("音频"), VIDEO("视频"),
    WEB("网页"), GEO("地图"), CALENDAR("日程")
}

data class AppEntry(
    val label: String,
    val packageName: String,
    val uid: Int,
    val system: Boolean,
    val abilities: Set<AppAbility>,
    val launch: LaunchTarget?,
    val shareTypes: Set<String> = emptySet(),
    val viewTypes: Set<String> = emptySet()
) {
    // Avoid disclosing inventory in generic debug messages.
    override fun toString() = "AppEntry($abilities)"
}

/** Local snapshots only. Never pass this list to a model or cache it across app updates. */
object AppCatalog {
    private val samples = mapOf(
        "text/plain" to AppAbility.TEXT,
        "image/jpeg" to AppAbility.IMAGE,
        "image/png" to AppAbility.IMAGE,
        "application/pdf" to AppAbility.PDF,
        DocumentText.WORD to AppAbility.WORD,
        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet" to AppAbility.EXCEL,
        DocumentText.SLIDES to AppAbility.PPT,
        "audio/mpeg" to AppAbility.AUDIO,
        "video/mp4" to AppAbility.VIDEO
    )
    private val fileTypes = samples + mapOf(
        "text/markdown" to AppAbility.TEXT, "text/csv" to AppAbility.TEXT,
        "image/gif" to AppAbility.IMAGE, "image/webp" to AppAbility.IMAGE
    )

    private fun sendIntent(mime: String) = Intent(Intent.ACTION_SEND).setType(mime)
    private fun viewIntent(mime: String, uri: Uri) = Intent(Intent.ACTION_VIEW).setDataAndType(uri, mime)

    internal fun pickerAvailable(context: Context) =
        systemDocumentPicker(context, fileTypes.keys.toTypedArray(), localOnly = true) != null

    /** Run off the UI thread. No real query, content, contact, location or account is used. */
    fun list(context: Context, includeViewers: Boolean = pickerAvailable(context)): List<AppEntry> {
        val found = ArrayList<AppEntry>()
        val launchers = try {
            Launcher.list(context, onePerPackage = true)
        } catch (_: RuntimeException) {
            emptyList()
        }
        for (target in launchers) {
            found += AppEntry(target.label, target.packageName, target.uid, target.system,
                setOf(AppAbility.OPEN), target)
        }
        val labels = mutableMapOf<Pair<String, Int>, String>()
        fun probe(ability: AppAbility, intent: Intent) {
            found += receivers(context, ability, intent, labels)
        }
        probe(AppAbility.SEARCH, Intent(Intent.ACTION_SEARCH))
        for ((type, ability) in samples) probe(ability, sendIntent(type))
        if (includeViewers) {
            // Public content handlers only. No actual document is selected or read during discovery.
            val sample = Uri.parse("content://example.invalid/document/sample")
            for (type in fileTypes.keys) probe(AppAbility.VIEW, viewIntent(type, sample))
        }
        probe(AppAbility.WEB, Intent(Intent.ACTION_VIEW, Uri.parse("https://example.org/")))
        probe(AppAbility.GEO, Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=station")))
        probe(AppAbility.CALENDAR, Intent(Intent.ACTION_INSERT)
            .setDataAndType(CalendarContract.Events.CONTENT_URI, "vnd.android.cursor.dir/event"))
        return merge(found)
    }

    /** Run off the UI thread. A PNG match alone does not qualify an app to receive a JPEG. */
    fun forFile(context: Context, mime: String): List<AppEntry> {
        val ability = fileTypes[mime] ?: return emptyList()
        return merge(receivers(context, ability, sendIntent(mime), mutableMapOf()))
    }

    private fun receivers(
        context: Context, ability: AppAbility, intent: Intent, labels: MutableMap<Pair<String, Int>, String>
    ): List<AppEntry> {
        val resolved = try {
            publicActivities(context, intent)
        } catch (_: RuntimeException) {
            // An OEM may restrict a particular query. Other capabilities remain usable.
            return emptyList()
        }
        val types = if (intent.action == Intent.ACTION_SEND) setOfNotNull(intent.type) else emptySet()
        val views = if (ability == AppAbility.VIEW) setOfNotNull(intent.type) else emptySet()
        return resolved.mapNotNull { match ->
            val app = match.activityInfo?.applicationInfo ?: return@mapNotNull null
            val label = labels.getOrPut(app.packageName to app.uid) {
                runCatching { launcherText(app.loadLabel(context.packageManager).toString()) }
                    .getOrNull().orEmpty().ifBlank { app.packageName }
            }
            AppEntry(label, app.packageName, app.uid, app.systemApp, setOf(ability), null, types, views)
        }
    }

    internal fun merge(found: List<AppEntry>): List<AppEntry> {
        val collator = Collator.getInstance(Locale.CHINA)
        return found.groupBy { it.packageName }.values.mapNotNull { items ->
            // A reinstall during enumeration must never combine abilities from two different UIDs.
            val item = items.firstOrNull { it.launch != null } ?: items.first()
            if (items.any { it.uid != item.uid || it.system != item.system }) return@mapNotNull null
            item.copy(
                abilities = items.flatMapTo(linkedSetOf()) { it.abilities },
                shareTypes = items.flatMapTo(linkedSetOf()) { it.shareTypes },
                viewTypes = items.flatMapTo(linkedSetOf()) { it.viewTypes }
            )
        }.sortedWith(compareBy<AppEntry, String>(collator) { it.label }.thenBy { it.packageName })
    }

    fun matches(entries: List<AppEntry>, query: String): List<AppEntry> {
        if (query.isBlank()) return entries
        val byPackage = entries.associateBy { it.packageName }
        val labels = entries.map { it.launch ?: LaunchTarget(it.label, it.packageName) }
        return launcherMatches(labels, query).mapNotNull { byPackage[it.packageName] }
    }

    // A named but launch-only app can still be useful for manual paste. Never present it
    // among the compatible share/search handlers when browsing without a name.
    internal fun destinations(entries: List<AppEntry>, query: String, ability: AppAbility): List<AppEntry> {
        require(ability == AppAbility.SEARCH || ability == AppAbility.TEXT)
        return matches(entries, query).filter { entry ->
            ability in entry.abilities || query.isNotBlank() && entry.launch != null
        }
    }

    internal fun validText(text: String): Boolean = runCatching {
        LifeAction(LifeAction.Kind.SHARE, text)
    }.isSuccess

    internal fun validSearch(query: String): Boolean = query.length in 1..200 &&
        query.none { it in "\n\r\t\u2028\u2029" } && validText(query)

    fun search(activity: Activity, entry: AppEntry, query: String): Boolean {
        if (!validSearch(query)) return false
        return handoff(activity, entry, AppAbility.SEARCH, Intent(Intent.ACTION_SEARCH)) {
            putExtra(SearchManager.QUERY, query)
        }
    }

    fun shareText(activity: Activity, entry: AppEntry, text: String): Boolean {
        if (!validText(text)) return false
        return handoff(activity, entry, AppAbility.TEXT, sendIntent("text/plain")) {
            putExtra(Intent.EXTRA_TEXT, text)
        }
    }

    /** Never advertise a wildcard or a related format the destination did not match. */
    internal fun pickTypes(entry: AppEntry, use: DocumentUse = DocumentUse.SHARE): Array<String> =
        fileTypes.filter { (mime, ability) ->
            when (use) {
                DocumentUse.VIEW -> AppAbility.VIEW in entry.abilities && mime in entry.viewTypes
                DocumentUse.SHARE -> ability in entry.abilities && (entry.shareTypes.isEmpty() || mime in entry.shareTypes)
            }
        }.keys.toTypedArray()

    internal fun formats(entry: AppEntry, use: DocumentUse): String =
        pickTypes(entry, use).mapNotNull { fileTypes[it]?.label }.distinct().joinToString("、")

    private fun documentIntent(document: PickedDocument) = when (document.use) {
        DocumentUse.VIEW -> viewIntent(document.mime, document.uri)
        DocumentUse.SHARE -> sendIntent(document.mime)
    }

    /** Call on a worker thread. This checks metadata only, without importing the file. */
    internal fun inspectDocument(context: Context, entry: AppEntry, uri: Uri, use: DocumentUse): PickedDocument? {
        val types = pickTypes(entry, use)
        if (types.isEmpty()) return null
        return try {
            val document = readPickedMetadata(context, entry, uri, types, use) ?: return null
            val intent = documentIntent(document).setPackage(entry.packageName)
            document.takeIf { accepts(context, entry, intent) }
        } catch (_: RuntimeException) {
            null
        }
    }

    /** Forward just the chosen document after a second, explicit review. */
    internal suspend fun deliverDocument(
        activity: Activity, entry: AppEntry, document: PickedDocument, use: DocumentUse
    ): Boolean {
        if (document.use != use || !document.forTarget(entry)) return false
        val ability = when (use) {
            DocumentUse.VIEW -> AppAbility.VIEW
            DocumentUse.SHARE -> fileTypes[document.mime] ?: return false
        }
        // Bind confirmation to the reviewed name, MIME, provider, operation and destination.
        val checked = withContext(Dispatchers.IO) { inspectDocument(activity, entry, document.uri, use) }
        if (checked != document) return false
        return handoff(activity, entry, ability, documentIntent(document)) {
            if (!document.stillReadable(activity)) return false
            if (use == DocumentUse.SHARE) {
                putExtra(Intent.EXTRA_STREAM, document.uri)
                clipData = ClipData.newRawUri(document.name, document.uri)
            }
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    // Only a single local FileStore attachment may be granted. Reject camera paths and foreign URIs.
    internal fun attachmentPath(segments: List<String>): Boolean {
        if (segments.size != 3 || segments[0] != "attachments") return false
        val id = segments[1]
        return id.length == 36 && runCatching { UUID.fromString(id).toString() == id }.getOrDefault(false) &&
            segments[2] == DocumentText.safeName(segments[2])
    }

    fun shareFile(activity: Activity, entry: AppEntry, uri: Uri, mime: String): Boolean {
        val ability = fileTypes[mime] ?: return false
        if (uri.scheme != "content" || uri.encodedAuthority != activity.packageName + ".files" ||
            uri.encodedQuery != null || uri.encodedFragment != null || !attachmentPath(uri.pathSegments)
        ) return false
        return handoff(activity, entry, ability, sendIntent(mime)) {
            putExtra(Intent.EXTRA_STREAM, uri)
            clipData = ClipData.newRawUri(uri.lastPathSegment, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    private fun accepts(context: Context, entry: AppEntry, intent: Intent): Boolean {
        if (entry.packageName.isBlank() || entry.uid < 0 || intent.`package` != entry.packageName) return false
        val matches = publicActivities(context, intent)
        return matches.isNotEmpty() && matches.all {
            it.activityInfo?.packageName == entry.packageName && it.activityInfo?.applicationInfo?.uid == entry.uid
        }
    }

    /** Called only from an explicit user choice. No recipient, fallback or retry. */
    private inline fun handoff(
        activity: Activity, entry: AppEntry, ability: AppAbility, intent: Intent, payload: Intent.() -> Unit
    ): Boolean {
        if (ability !in entry.abilities || entry.packageName.isBlank() || entry.uid < 0) return false
        return try {
            if (!activity.readyForHandoff()) return false
            intent.setPackage(entry.packageName)
            // Recheck the exact action, data, MIME, package and UID before granting any access.
            if (!accepts(activity, entry, intent)) return false
            intent.payload()
            // The user has reviewed one package. Keep the resolver scoped to that package.
            activity.startActivity(intent)
            true
        } catch (_: RuntimeException) {
            false
        }
    }
}
