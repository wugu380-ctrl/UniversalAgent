package ai.universal.agent.life

import ai.universal.agent.Attachment
import ai.universal.agent.device.AppAbility
import ai.universal.agent.device.AppCatalog
import ai.universal.agent.device.AppEntry
import ai.universal.agent.device.DocumentUse
import ai.universal.agent.device.Launcher
import ai.universal.agent.device.PickedDocument
import ai.universal.agent.device.systemDocumentPicker
import ai.universal.agent.files.FileStore
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.os.PersistableBundle
import android.widget.Toast
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class Directory(
    val apps: List<AppEntry>, val pages: List<SystemPages.Page>, val pickerAvailable: Boolean = false,
    val daily: Map<Daily, List<DailyTarget>> = emptyMap()
)

private enum class Mode(val title: String, val button: String, val use: DocumentUse? = null) {
    OPEN("打开应用", "打开应用"),
    SEARCH("站内搜索", "交给应用搜索"),
    TEXT("分享文字", "分享文字"),
    FILE("分享文件", "分享文件", DocumentUse.SHARE),
    VIEW("打开文件", "打开文件", DocumentUse.VIEW)
}

private fun LifeAction?.mode() = when {
    this == null -> null
    search != null -> Mode.SEARCH
    share != null || kind == LifeAction.Kind.SHARE -> Mode.TEXT
    else -> Mode.OPEN
}

private fun Mode?.requiresPaste(entry: AppEntry) = when (this) {
    Mode.SEARCH -> AppAbility.SEARCH !in entry.abilities
    Mode.TEXT -> AppAbility.TEXT !in entry.abilities
    else -> false
}

private fun copyAndOpen(activity: Activity, entry: AppEntry, text: String): Boolean {
    val target = entry.launch ?: return false
    if (!Launcher.open(activity, target)) return false
    // Only on an explicit "复制并打开" tap. Do not read or restore any existing clipboard.
    runCatching {
        val clip = ClipData.newPlainText("手动粘贴", text)
        clip.description.extras = PersistableBundle().apply { putBoolean("android.content.extra.IS_SENSITIVE", true) }
        activity.getSystemService(ClipboardManager::class.java).setPrimaryClip(clip)
    }.onFailure {
        Toast.makeText(activity, "应用已请求打开，复制失败。", Toast.LENGTH_LONG).show()
    }
    return true
}

@Composable
internal fun AppChooser(
    request: LifeAction? = null, file: Attachment? = null,
    showDaily: Boolean = false, viewFileIn: String? = null,
    onHandoff: () -> Unit = {}, dismiss: () -> Unit
) {
    val activity = LocalActivity.current ?: return
    val done = { onHandoff(); dismiss() }
    var page by remember(request) { mutableStateOf(
        request?.takeIf { it.kind == LifeAction.Kind.SETTINGS }?.let { SystemPages.find(it.text) }
    ) }
    page?.let { target ->
        SettingsConfirmation(activity, target, done) {
            if (request?.kind == LifeAction.Kind.SETTINGS) dismiss() else page = null
        }
        if (request?.kind == LifeAction.Kind.SETTINGS) return
    }
    val mode = if (file != null) Mode.FILE else request.mode()
    var directory by remember { mutableStateOf<Directory?>(null) }
    var refresh by remember { mutableIntStateOf(0) }
    var failed by remember { mutableStateOf(false) }
    val context = activity.applicationContext
    LaunchedEffect(refresh, file?.mime) {
        directory = null
        failed = false
        directory = withContext(Dispatchers.IO) {
            runCatching {
                if (file != null) Directory(AppCatalog.forFile(context, file.mime), emptyList())
                else {
                    val picker = mode == null && AppCatalog.pickerAvailable(context)
                    Directory(AppCatalog.list(context, picker),
                        if (mode == null) SystemPages.available(context) else emptyList(), picker,
                        if (mode == null) DailyRoutes.available(context) else emptyMap())
                }
            }.getOrNull()
        }
        failed = directory == null
    }

    var query by remember(request) { mutableStateOf(viewFileIn ?: request?.takeIf { it.kind == LifeAction.Kind.APP }?.text.orEmpty()) }
    var selected by remember { mutableStateOf<AppEntry?>(null) }
    var filter by remember { mutableStateOf(when {
        showDaily -> "daily"
        viewFileIn != null -> AppAbility.VIEW.name
        else -> ""
    }) }
    var daily by remember { mutableStateOf<Daily?>(null) }
    val routes = directory?.daily.orEmpty()
    val tasks = remember(routes, query) { routes.keys.filter { it.title.contains(query.trim()) || it.example.contains(query.trim()) } }
    val apps = directory?.apps.orEmpty()
    val pages = directory?.pages.orEmpty()
    val colors = MaterialTheme.colorScheme
    val filtered = remember(apps, query, filter, mode) {
        if (mode == Mode.TEXT || mode == Mode.SEARCH) return@remember AppCatalog.destinations(
            apps, query, if (mode == Mode.TEXT) AppAbility.TEXT else AppAbility.SEARCH)
        AppCatalog.matches(apps, query).filter { entry ->
            when (mode) {
                Mode.FILE -> true
                Mode.OPEN -> entry.launch != null
                else -> when (filter) {
                    "" -> true
                    "system" -> entry.system
                    "installed" -> !entry.system
                    else -> entry.abilities.any { it.name == filter }
                }
            }
        }
    }
    val matches = remember(pages, query) {
        val candidate = LocalCommand.pageFor(query)
        pages.filter { it.label.contains(query.trim()) || it.id.contains(query.trim(), true) || candidate == it }
    }
    val list = rememberLazyListState()
    LaunchedEffect(filter, query) { list.scrollToItem(0) }
    if (page != null) return
    val chosen = selected
    if (chosen != null) {
        val initialText = request?.search ?: request?.share
            ?: request?.takeIf { it.kind == LifeAction.Kind.SHARE }?.text.orEmpty()
        AppReview(activity, chosen, mode, initialText, file, directory?.pickerAvailable == true,
            filter == AppAbility.VIEW.name, routes.filterValues { targets -> targets.any { it.matches(chosen) } }.keys,
            { daily = it }, done) { selected = null }
        // Keep this composition alive while reviewing a shortcut so cancelling preserves text and picks.
        daily?.let { DailyEditor(DailyRequest(it), chosen, done) { daily = null } }
        return
    }
    daily?.let { action ->
        DailyEditor(DailyRequest(action), done = done) { daily = null }
        return
    }
    Dialog(onDismissRequest = dismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.padding(12.dp).widthIn(max = 590.dp).fillMaxWidth().fillMaxHeight(.92f),
            shape = RoundedCornerShape(26.dp)) {
            Column(Modifier.padding(vertical = 10.dp)) {
                Row(Modifier.padding(start = 20.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(mode?.title ?: "应用连接", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold)
                    IconButton({ refresh++ }, enabled = directory != null || failed) { Icon(Icons.Outlined.Refresh, "刷新应用") }
                    IconButton(dismiss) { Icon(Icons.Outlined.Close, "关闭应用列表") }
                }
                val hint = when (mode) {
                    Mode.FILE, Mode.VIEW -> "仅列出可接收「${file?.name}」类型的应用。确认前不会传出文件。"
                    Mode.TEXT -> "下一步核对文字。没有分享入口时可选择手动粘贴。"
                    Mode.SEARCH -> "下一步核对关键词。没有搜索入口时可选择手动粘贴。"
                    Mode.OPEN -> "选择本机应用，确认后打开。不会把应用列表交给模型。"
                    null -> when (filter) {
                        "daily" -> "点选工具，或在对话框输入下方示例。确认前不会打开应用。"
                        "pages" -> "只打开系统提供的设置页，具体调整由你完成。"
                        else -> "按本机公开入口筛选，列表不会交给模型。点应用可查看详情。"
                    }
                }
                Text(hint, Modifier.padding(horizontal = 20.dp), color = colors.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall, maxLines = 3, overflow = TextOverflow.Ellipsis)
                OutlinedTextField(query, { query = it.take(128) }, Modifier.fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp), singleLine = true,
                    shape = RoundedCornerShape(18.dp),
                    placeholder = { Text(when (filter) {
                        "daily" -> "搜索日常工具"
                        "pages" -> "搜索系统设置"
                        else -> "搜索应用名称或包名"
                    }) },
                    leadingIcon = { Icon(Icons.Outlined.Search, null) },
                    trailingIcon = { if (query.isNotEmpty()) IconButton({ query = "" }) {
                        Icon(Icons.Outlined.Clear, "清空搜索")
                    } })
                if (mode == null) {
                    val options = remember(apps, pages, routes) {
                        buildList {
                            add("" to "全部 ${apps.size}")
                            if (routes.isNotEmpty()) add("daily" to "日常工具 ${routes.size}")
                            if (pages.isNotEmpty()) add("pages" to "设置页 ${pages.size}")
                            add("system" to "系统 ${apps.count { it.system }}")
                            add("installed" to "第三方 ${apps.count { !it.system }}")
                            AppAbility.entries.forEach { ability ->
                                val count = apps.count { ability in it.abilities }
                                if (count > 0) add(ability.name to "${ability.label} $count")
                            }
                        }
                    }
                    Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        options.forEach { (key, label) ->
                            FilterChip(selected = filter == key, onClick = { filter = key }, label = { Text(label) })
                        }
                    }
                }
                HorizontalDivider(color = colors.outlineVariant)
                LazyColumn(Modifier.fillMaxWidth().weight(1f), state = list) {
                    when {
                        failed -> item { Text("未能读取应用入口，请点右上角刷新。", Modifier.padding(20.dp)) }
                        directory == null -> item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
                        filter == "daily" && tasks.isNotEmpty() -> items(tasks, key = { it.name }) { task ->
                            ListItem(headlineContent = { Text(task.title) },
                                supportingContent = { Text(task.example, color = colors.onSurfaceVariant) },
                                leadingContent = { Icon(task.icon, null, tint = colors.primary) },
                                trailingContent = { Icon(Icons.Outlined.ChevronRight, null) },
                                modifier = Modifier.clickable { daily = task })
                        }
                        filter == "pages" && matches.isNotEmpty() -> items(matches, key = { it.id }) { target ->
                            ListItem(headlineContent = { Text(target.label) },
                                leadingContent = { Icon(Icons.Outlined.Settings, null, tint = colors.primary) },
                                trailingContent = { Icon(Icons.Outlined.ChevronRight, null) },
                                modifier = Modifier.clickable { page = target })
                        }
                        filtered.isEmpty() -> item {
                            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(if (mode == Mode.SEARCH) "未找到匹配的站内搜索入口" else "未找到匹配的公开入口",
                                    fontWeight = FontWeight.Medium)
                                Text("系统可能限制了可见范围，应用也可能只支持在自己的界面操作。",
                                    style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                                if (query.isNotEmpty()) TextButton({ query = "" }) { Text("清空搜索") }
                                if (mode == Mode.SEARCH || mode == Mode.TEXT) {
                                    Text("如需手动操作，可返回输入「打开」加应用名。不会自动改交其他应用。",
                                        style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                        else -> items(filtered, key = { it.packageName }) { entry ->
                            ListItem(
                                headlineContent = {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(entry.label, Modifier.weight(1f, false), fontWeight = FontWeight.Medium,
                                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        if (entry.system) Text("系统", Modifier.padding(start = 8.dp),
                                            style = MaterialTheme.typography.labelSmall, color = colors.primary)
                                    }
                                },
                                supportingContent = {
                                    Column {
                                        Text(entry.packageName, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                            style = MaterialTheme.typography.bodySmall)
                                        if (mode.requiresPaste(entry)) Text("仅打开 · 需手动粘贴",
                                            color = colors.primary, style = MaterialTheme.typography.labelMedium)
                                        if (mode == null) Text(entry.abilities.joinToString(" · ") { it.label },
                                            maxLines = 2, overflow = TextOverflow.Ellipsis,
                                            color = colors.primary, style = MaterialTheme.typography.labelMedium)
                                    }
                                },
                                leadingContent = { AppIcon(entry) },
                                trailingContent = { Icon(Icons.Outlined.ChevronRight, null) },
                                modifier = Modifier.clickable { selected = entry }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AppIcon(entry: AppEntry) {
    val pm = LocalContext.current.packageManager
    var bitmap by remember(entry) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(entry) {
        bitmap = withContext(Dispatchers.IO) {
            runCatching { pm.getApplicationIcon(entry.packageName).toBitmap(112, 112).asImageBitmap() }.getOrNull()
        }
    }
    val image = bitmap
    if (image == null) Icon(Icons.Outlined.Apps, null, Modifier.size(40.dp))
    else Image(image, null, Modifier.size(40.dp))
}

@Composable
private fun SettingsConfirmation(activity: Activity, page: SystemPages.Page, done: () -> Unit, back: () -> Unit) {
    var failed by remember(page) { mutableStateOf<Boolean?>(null) }
    LaunchedEffect(page) {
        failed = !withContext(Dispatchers.IO) { SystemPages.isAvailable(activity.applicationContext, page.id) }
    }
    AlertDialog(onDismissRequest = back, title = { Text("打开「${page.label}」？") },
        text = { Text(if (failed == true) "系统未提供可用入口，请回到系统设置手动查看。"
            else "只打开系统页面，具体调整由你在设置里完成。") },
        dismissButton = { TextButton(back) { Text("取消") } },
        confirmButton = {
            if (failed == false) Button({ if (SystemPages.open(activity, page.id)) done() else failed = true }) { Text("打开设置页") }
        })
}

@Composable
private fun AppReview(
    activity: Activity, entry: AppEntry, initial: Mode?, content: String, file: Attachment?,
    pickerAvailable: Boolean, preferView: Boolean, daily: Set<Daily>, openDaily: (Daily) -> Unit,
    done: () -> Unit, back: () -> Unit
) {
    val choices = remember(entry, initial, pickerAvailable) {
        if (initial != null) listOf(initial) else buildList {
            if (entry.launch != null) add(Mode.OPEN)
            if (pickerAvailable && AppCatalog.pickTypes(entry, DocumentUse.VIEW).isNotEmpty()) add(Mode.VIEW)
            if (AppAbility.SEARCH in entry.abilities) add(Mode.SEARCH)
            if (AppAbility.TEXT in entry.abilities) add(Mode.TEXT)
            if (pickerAvailable && AppCatalog.pickTypes(entry).isNotEmpty()) add(Mode.FILE)
        }
    }
    var mode by remember(choices) {
        mutableStateOf(if (preferView && Mode.VIEW in choices) Mode.VIEW else choices.firstOrNull())
    }
    val use = mode?.use
    val paste = mode.requiresPaste(entry)
    var searchText by remember { mutableStateOf(if (initial == Mode.SEARCH) content else "") }
    var shareText by remember { mutableStateOf(if (initial == Mode.TEXT) content else "") }
    val text = if (mode == Mode.SEARCH) searchText else shareText
    val scope = rememberCoroutineScope()
    var picked by remember(mode) { mutableStateOf<PickedDocument?>(null) }
    var inspecting by remember { mutableStateOf(false) }
    var pickFailed by remember(mode) { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK && use != null) {
            val data = result.data
            val uri = data?.data
            if (data == null || uri == null || data.clipData != null) {
                pickFailed = true
                return@rememberLauncherForActivityResult
            }
            inspecting = true
            picked = null
            pickFailed = false
            scope.launch {
                picked = withContext(Dispatchers.IO) {
                    AppCatalog.inspectDocument(activity, entry, uri, use)
                }
                pickFailed = picked == null
                inspecting = false
            }
        }
    }
    var failed by remember(mode, text) { mutableStateOf(false) }
    var submitted by remember { mutableStateOf(false) }
    val valid = when (mode) {
        Mode.SEARCH -> AppCatalog.validSearch(text)
        Mode.TEXT -> AppCatalog.validText(text)
        Mode.OPEN -> true
        Mode.FILE -> file != null || picked != null && !inspecting
        Mode.VIEW -> picked != null && !inspecting
        null -> false
    }
    val colors = MaterialTheme.colorScheme
    AlertDialog(onDismissRequest = back, title = {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            AppIcon(entry)
            Text(entry.label, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(entry.packageName, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            if (initial == null) {
                Text("公开入口 · " + entry.abilities.joinToString("、") { it.label }, color = colors.primary)
                Text("应用向系统声明了这些入口，实际支持情况请在应用内核对。",
                    style = MaterialTheme.typography.bodySmall)
                if (daily.isNotEmpty()) {
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        daily.forEach { task ->
                            AssistChip({ openDaily(task) }, label = { Text(task.title) }, enabled = !inspecting && !submitted)
                        }
                    }
                }
            }
            if (choices.size > 1) {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    choices.forEach { choice ->
                        FilterChip(mode == choice, { mode = choice }, label = { Text(choice.title) },
                            enabled = !inspecting && !submitted)
                    }
                }
            }
            when (mode) {
                Mode.OPEN -> Text("仅打开该应用，不携带聊天内容。")
                Mode.FILE, Mode.VIEW -> {
                    if (file == null && use != null) {
                        val viewing = use == DocumentUse.VIEW
                        Text((if (viewing) "可打开" else "可分享") + " · " + AppCatalog.formats(entry, use),
                            color = colors.primary, style = MaterialTheme.typography.bodyMedium)
                        OutlinedButton({
                            picked = null
                            pickFailed = false
                            runCatching {
                                val intent = systemDocumentPicker(activity, AppCatalog.pickTypes(entry, use), viewing)
                                picker.launch(checkNotNull(intent))
                            }.onFailure { pickFailed = true }
                        }, enabled = !inspecting && !submitted) {
                            Text(if (picked == null) "从设备选取文件" else "重新选择文件")
                        }
                        if (inspecting) LinearProgressIndicator(Modifier.fillMaxWidth())
                        if (pickFailed) Text("文件不可用或类型不匹配，请重新选择。", color = colors.error)
                    }
                    val name = file?.name ?: picked?.name
                    if (name != null) {
                        Text(name, fontWeight = FontWeight.SemiBold)
                        Text(file?.mime ?: picked?.mime.orEmpty(), style = MaterialTheme.typography.bodySmall)
                    }
                    Text("只授予所选应用临时读取此文件的权限。文件不会交给模型，接收应用可保存副本。")
                }
                Mode.TEXT, Mode.SEARCH -> {
                    val search = mode == Mode.SEARCH
                    OutlinedTextField(text, { if (search) searchText = it else shareText = it }, Modifier.fillMaxWidth(),
                        label = { Text(if (search) "关键词" else "分享内容") },
                        singleLine = search, maxLines = if (search) 1 else 6, minLines = if (search) 1 else 3)
                    Text(if (paste) "该应用没有匹配的公开入口。「复制并打开」会替换剪贴板内容，系统可能跨设备同步。请在应用内自行粘贴。"
                        else if (search) "仅向所选应用传入关键词，搜索结果请在应用中查看。"
                        else "仅分享上方文字，不指定联系人。接收应用可能保存内容。")
                    if (text.isNotEmpty() && !valid) Text(if (search) "请填写 1 至 200 个字符的单行关键词"
                        else "请核对内容，最多 64000 个字符，避免特殊控制符", color = colors.error)
                }
                null -> if (daily.isEmpty()) Text("此应用没有可直接打开的入口，请从对应的内容或操作卡片发起。") else Unit
            }
            if (failed) Text("无法交给该应用。请返回刷新列表，或检查系统限制。", color = colors.error)
        }
    }, dismissButton = { TextButton(back) {
        Icon(Icons.AutoMirrored.Outlined.ArrowBack, null, Modifier.size(17.dp))
        Text(" 返回")
    } }, confirmButton = {
        mode?.let { selected ->
            Button(enabled = valid && !submitted, onClick = {
                if (!submitted) {
                    submitted = true
                    scope.launch {
                        val ok = if (paste) copyAndOpen(activity, entry, text) else when (selected) {
                            Mode.OPEN -> entry.launch?.let { Launcher.open(activity, it) } == true
                            Mode.SEARCH -> AppCatalog.search(activity, entry, text)
                            Mode.TEXT -> AppCatalog.shareText(activity, entry, text)
                            Mode.FILE, Mode.VIEW -> if (file != null && selected == Mode.FILE) runCatching {
                                AppCatalog.shareFile(activity, entry, FileStore.contentUri(activity, file), file.mime)
                            }.getOrDefault(false)
                            else picked?.let {
                                use != null && AppCatalog.deliverDocument(activity, entry, it, use)
                            } == true
                        }
                        if (ok) done() else { failed = true; submitted = false }
                    }
                }
            }) { Text(if (paste) "复制并打开" else selected.button) }
        }
    })
}
