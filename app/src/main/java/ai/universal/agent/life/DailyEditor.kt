package ai.universal.agent.life

import ai.universal.agent.device.AppEntry
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDateTime

internal val Daily.icon get() = when (this) {
    Daily.ALARM -> Icons.Outlined.AlarmAdd
    Daily.TIMER -> Icons.Outlined.Timer
    Daily.ALARMS -> Icons.Outlined.Alarm
    Daily.TIMERS -> Icons.Outlined.HourglassEmpty
    Daily.MAP -> Icons.Outlined.Place
    Daily.CALENDAR -> Icons.Outlined.Event
    Daily.SEARCH -> Icons.Outlined.Search
    Daily.WEB -> Icons.Outlined.Language
    Daily.PHOTO -> Icons.Outlined.PhotoCamera
    Daily.VIDEO -> Icons.Outlined.Videocam
    Daily.GALLERY -> Icons.Outlined.PhotoLibrary
    Daily.FILES -> Icons.Outlined.Folder
    Daily.DOWNLOADS -> Icons.Outlined.Download
    Daily.CALCULATOR -> Icons.Outlined.Calculate
    Daily.CONTACT -> Icons.Outlined.PersonAdd
    Daily.DIAL -> Icons.Outlined.Dialpad
    Daily.SMS -> Icons.Outlined.Sms
    Daily.EMAIL -> Icons.Outlined.Email
    Daily.WALLPAPER -> Icons.Outlined.Wallpaper
}

@Composable
internal fun DailyEditor(
    request: DailyRequest, pinned: AppEntry? = null, done: () -> Unit, back: () -> Unit
) {
    val activity = LocalActivity.current ?: return
    val action = request.action
    var targets by remember(request, pinned) { mutableStateOf<List<DailyTarget>?>(null) }
    var selected by remember(request, pinned) { mutableStateOf<DailyTarget?>(null) }
    LaunchedEffect(request, pinned) {
        val found = withContext(Dispatchers.IO) {
            DailyRoutes.targets(activity.applicationContext, action).filter { pinned == null || it.matches(pinned) }
        }
        targets = found
        selected = found.singleOrNull()
    }

    var value by remember(request) { mutableStateOf(request.value) }
    var attempted by remember(value, selected) { mutableStateOf(false) }
    val draft = request.copy(value = value)
    val now = LocalDateTime.now()
    val error = draft.error(now)
    val occurrence = if (action == Daily.ALARM) ClockInput.next(value, now) else null
    val missing = targets?.isEmpty() == true
    val colors = MaterialTheme.colorScheme
    AlertDialog(onDismissRequest = back, title = { Text(action.title) }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            when {
                targets == null -> LinearProgressIndicator(Modifier.fillMaxWidth())
                missing -> Text("当前设备没有可用的公开入口，内容仍留在本机。")
                else -> {
                    Text(action.hint, color = colors.onSurfaceVariant)
                    if (action.field != null) {
                        val body = action == Daily.SMS || action == Daily.EMAIL
                        OutlinedTextField(value, { value = it }, Modifier.fillMaxWidth(),
                            label = { Text(action.field) }, singleLine = !body, maxLines = if (body) 6 else 1,
                            keyboardOptions = KeyboardOptions(keyboardType = when (action) {
                                Daily.DIAL -> KeyboardType.Phone
                                Daily.WEB -> KeyboardType.Uri
                                Daily.ALARM, Daily.TIMER -> KeyboardType.Ascii
                                else -> KeyboardType.Text
                            }))
                        if (occurrence != null) Text("预计响铃日期  $occurrence", color = colors.primary)
                        if (action == Daily.WEB && error == null) {
                            val url = Daily.webAddress(value)
                            if (url != value) Text("实际网址  $url", color = colors.primary)
                        }
                        if (error != null) Text(error, color = if (value.isEmpty()) colors.onSurfaceVariant else colors.error,
                            style = MaterialTheme.typography.bodySmall)
                    }
                    val choices = targets.orEmpty()
                    val multi = choices.size > 1
                    HorizontalDivider()
                    Text(if (multi) "选择接收应用" else "接收应用", style = MaterialTheme.typography.labelLarge)
                    choices.forEach { target ->
                        Row(Modifier.fillMaxWidth().selectable(selected == target, role = Role.RadioButton,
                            enabled = multi, onClick = { selected = target }).heightIn(min = 48.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            if (multi) RadioButton(selected == target, onClick = null, modifier = Modifier.padding(end = 12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(target.label)
                                Text(target.component.packageName, color = colors.onSurfaceVariant,
                                    style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                    if (attempted) Text("未能打开，时间或应用入口可能已变更。请返回重新核对。", color = colors.error)
                }
            }
        }
    }, dismissButton = { TextButton(back) { Text("取消") } }, confirmButton = {
        if (!missing && targets != null) {
            Button(enabled = error == null && selected != null && !attempted, onClick = {
                val target = selected ?: return@Button
                if (!attempted) {
                    attempted = true
                    if (DailyRoutes.open(activity, draft.copy(day = occurrence ?: draft.day), target)) done()
                }
            }) { Text(when (action) {
                Daily.ALARM -> "确认设置闹钟"
                Daily.TIMER -> "确认开始计时"
                Daily.EMAIL, Daily.SMS, Daily.CONTACT, Daily.CALENDAR -> "打开编辑页"
                Daily.DIAL -> "打开拨号盘"
                else -> "确认打开"
            }) }
        }
    })
}
