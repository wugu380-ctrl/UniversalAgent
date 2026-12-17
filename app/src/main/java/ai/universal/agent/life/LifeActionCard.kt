package ai.universal.agent.life

import ai.universal.agent.MainActivity
import ai.universal.agent.life.LifeAction.Kind
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.CalendarContract
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId

private val Kind.icon get() = when (this) {
    Kind.ALARM -> Icons.Outlined.Alarm
    Kind.TIMER -> Icons.Outlined.Timer
    Kind.MAP -> Icons.Outlined.Place
    Kind.CALENDAR -> Icons.Outlined.Event
    Kind.SHARE -> Icons.Outlined.Share
    Kind.APP -> Icons.Outlined.Apps
    Kind.SETTINGS -> Icons.Outlined.Settings
}

private val Kind.button get() = when (this) {
    Kind.MAP -> "打开地图"
    Kind.CALENDAR -> "打开日历"
    Kind.SHARE -> "选择分享应用"
    Kind.APP, Kind.SETTINGS, Kind.ALARM, Kind.TIMER -> error("Use dedicated editor")
}

@Composable
internal fun LifeActionCard(action: LifeAction) {
    var preview by remember(action) { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    Surface(
        onClick = { preview = true }, modifier = Modifier.widthIn(max = 400.dp).fillMaxWidth(),
        shape = RoundedCornerShape(18.dp), color = colors.surfaceContainer
    ) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.size(40.dp).background(colors.primaryContainer, RoundedCornerShape(12.dp)),
                contentAlignment = Alignment.Center) {
                Icon(action.kind.icon, null, Modifier.size(22.dp), tint = colors.onPrimaryContainer)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(action.label, style = MaterialTheme.typography.labelMedium, color = colors.primary)
                Text(action.headline, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                action.event?.let { event ->
                    Text(event.start + " · " + event.durationMinutes + " 分钟",
                        style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                }
            }
            Icon(Icons.Outlined.ChevronRight, "预览并编辑", tint = colors.onSurfaceVariant)
        }
    }
    if (preview) when (action.kind) {
        Kind.APP, Kind.SETTINGS -> AppChooser(request = action) { preview = false }
        Kind.ALARM, Kind.TIMER -> {
            val task = if (action.kind == Kind.ALARM) Daily.ALARM else Daily.TIMER
            DailyEditor(DailyRequest(task, action.text), done = { preview = false }) { preview = false }
        }
        else -> ActionEditor(action.kind, action.text, action.event) { preview = false }
    }
}

@Composable
internal fun ShareTextAction(text: String) {
    if (text.isBlank()) return
    val context = LocalContext.current
    var preview by remember(text) { mutableStateOf(false) }
    IconButton(
        onClick = {
            if (text.length <= MAX_SHARE_TEXT) preview = true
            else Toast.makeText(context, "文字过长，请选中需要的部分复制，或改用文件分享。", Toast.LENGTH_LONG).show()
        },
        modifier = Modifier.size(36.dp)
    ) {
        Icon(Icons.Outlined.Share, "分享文字", Modifier.size(17.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    if (preview) ActionEditor(Kind.SHARE, text, null) { preview = false }
}

@Composable
private fun ActionEditor(kind: Kind, initial: String, event: LifeAction.Event?, close: () -> Unit) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val colors = MaterialTheme.colorScheme
    var text by remember { mutableStateOf(initial) }
    var start by remember { mutableStateOf(event?.start.orEmpty()) }
    var minutes by remember { mutableStateOf(event?.durationMinutes?.toString().orEmpty()) }
    var location by remember { mutableStateOf(event?.location.orEmpty()) }
    var maps by remember { mutableStateOf<List<MapTarget>?>(null) }
    var mapTarget by remember { mutableStateOf(MapTarget.SYSTEM) }
    if (kind == Kind.MAP) LaunchedEffect(context) {
        maps = withContext(Dispatchers.IO) { LifeCapabilities.maps(context.applicationContext) }
        mapTarget = maps?.firstOrNull() ?: MapTarget.SYSTEM
    }
    var chooseApp by remember { mutableStateOf(false) }
    val result = remember(text, start, minutes, location, event) {
        runCatching {
            LifeAction(kind, text, event?.copy(start = start, location = location,
                durationMinutes = minutes.toIntOrNull() ?: 0))
        }
    }
    val draft = result.getOrNull()
    var failure by remember(draft, mapTarget) { mutableStateOf<String?>(null) }
    val error = result.exceptionOrNull()?.message ?: failure
    val message = when (kind) {
        Kind.MAP -> "确认后，将用以下地点打开地图搜索。"
        Kind.CALENDAR -> "确认后，将在日历中打开草稿。请在日历中核对后保存。"
        Kind.SHARE -> "仅分享下方文字。可指定应用，也可以使用系统分享面板。"
        Kind.APP, Kind.SETTINGS, Kind.ALARM, Kind.TIMER -> error("Use dedicated editor")
    }
    val textLabel = when (kind) {
        Kind.MAP -> "地点或地址"
        Kind.CALENDAR -> "日程名称"
        Kind.SHARE -> "分享内容"
        Kind.APP, Kind.SETTINGS, Kind.ALARM, Kind.TIMER -> error("Use dedicated editor")
    }
    if (chooseApp && draft != null) {
        AppChooser(request = draft, onHandoff = close) { chooseApp = false }
        return
    }
    AlertDialog(
        onDismissRequest = close,
        title = { Text(kind.label) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(message, color = colors.onSurfaceVariant)
                OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth(),
                    label = { Text(textLabel) }, singleLine = kind != Kind.SHARE,
                    minLines = if (kind == Kind.SHARE) 3 else 1,
                    maxLines = if (kind == Kind.SHARE) 8 else 1)
                if (kind == Kind.SHARE) OutlinedButton({ chooseApp = true },
                    Modifier.fillMaxWidth(), enabled = draft != null) { Text("指定应用") }
                if (kind == Kind.MAP) {
                    var choosing by remember { mutableStateOf(false) }
                    Box {
                        if (!maps.isNullOrEmpty()) OutlinedButton(onClick = { choosing = true }, modifier = Modifier.fillMaxWidth()) {
                            Text(mapTarget.title, modifier = Modifier.weight(1f))
                            Icon(Icons.Outlined.ExpandMore, "选择地图应用")
                        }
                        DropdownMenu(expanded = choosing, onDismissRequest = { choosing = false }) {
                            maps.orEmpty().forEach { target ->
                                DropdownMenuItem(text = { Text(target.title) }, onClick = {
                                    mapTarget = target
                                    choosing = false
                                })
                            }
                        }
                    }
                    Text(if (maps?.isEmpty() == true) "没有可用地图，请复制地点后手动查找。" else "只传地点文字，不读取当前位置。",
                        style = MaterialTheme.typography.bodySmall)
                }
                if (event != null) {
                    OutlinedTextField(start, { start = it }, Modifier.fillMaxWidth(),
                        label = { Text("开始时间") }, placeholder = { Text("2027-01-06 19:30") },
                        singleLine = true)
                    OutlinedTextField(minutes, { minutes = it }, Modifier.fillMaxWidth(),
                        label = { Text("时长（分钟）") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                    OutlinedTextField(location, { location = it }, Modifier.fillMaxWidth(),
                        label = { Text("地点（选填）") }, singleLine = true)
                    val zone = event.zone
                    Text("时区 " + zone.id + (draft?.event?.let {
                        "\n" + it.timingHint(Instant.now()) + "\n结束时间 " + it.endText
                    } ?: ""),
                        color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                    if (zone != ZoneId.systemDefault()) {
                        Text("设备时区已变更，将沿用草稿中的时区。请核对日历显示的时间。",
                            color = colors.primary, style = MaterialTheme.typography.bodySmall)
                    }
                }
                if (error != null) Text(error, style = MaterialTheme.typography.bodyMedium, color = colors.error)
                if (draft != null && (failure != null || maps?.isEmpty() == true)) {
                    TextButton(onClick = { clipboard.setText(AnnotatedString(draft.copyText())) }) {
                        Text("复制内容")
                    }
                }
            }
        },
        dismissButton = { TextButton(onClick = close) { Text("取消") } },
        confirmButton = {
            if (kind != Kind.MAP || mapTarget in maps.orEmpty()) Button(enabled = draft != null, onClick = {
                if (draft != null) {
                    val issue = context.openDraft(draft, mapTarget)
                    if (issue == null) close() else failure = issue
                }
            }) { Text(kind.button) }
        }
    )
}

// Directly start implicitly resolved activities and handle missing apps. A package visibility
// query could otherwise hide an installed handler. A successful launch says nothing about saving.
private fun Context.openDraft(action: LifeAction, mapTarget: MapTarget): String? = try {
    val intent = when (action.kind) {
        Kind.APP, Kind.SETTINGS, Kind.ALARM, Kind.TIMER -> error("Use dedicated editor")
        Kind.MAP -> Intent(Intent.ACTION_VIEW, Uri.parse(action.mapUri(mapTarget))).apply {
            mapTarget.packageName?.let { setPackage(it) }
        }
        Kind.CALENDAR -> {
            val event = requireNotNull(action.event)
            Intent(Intent.ACTION_INSERT).apply {
                // Some calendar handlers match only the collection MIME, even for the standard URI.
                setDataAndType(CalendarContract.Events.CONTENT_URI, "vnd.android.cursor.dir/event")
                putExtra(CalendarContract.Events.TITLE, action.text)
                if (event.location.isNotEmpty()) putExtra(CalendarContract.Events.EVENT_LOCATION, event.location)
                putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, event.begin.toInstant().toEpochMilli())
                putExtra(CalendarContract.EXTRA_EVENT_END_TIME, event.end.toInstant().toEpochMilli())
            }
        }
        Kind.SHARE -> {
            val plain = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, action.text)
            Intent.createChooser(plain, null).apply {
                putExtra(Intent.EXTRA_EXCLUDE_COMPONENTS, arrayOf(ComponentName(this@openDraft, MainActivity::class.java)))
            }
        }
    }
    startActivity(intent)
    null
} catch (_: ActivityNotFoundException) {
    when (action.kind) {
        Kind.MAP -> if (mapTarget == MapTarget.SYSTEM) "未找到支持地点搜索的地图应用。"
            else "无法打开${mapTarget.title}。请确认已安装并支持地点检索，或切换地图应用。"
        Kind.CALENDAR -> "未找到支持新建日程的日历应用。"
        Kind.SHARE -> "未找到可用的分享应用。"
        Kind.APP, Kind.SETTINGS, Kind.ALARM, Kind.TIMER -> "没有匹配的入口。"
    }
} catch (_: SecurityException) {
    "系统未允许打开目标应用，可以复制内容后手动使用。"
} catch (_: RuntimeException) {
    "无法打开目标应用，请核对内容或尝试手动复制。"
}
