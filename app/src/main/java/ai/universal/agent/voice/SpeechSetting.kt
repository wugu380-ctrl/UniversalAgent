package ai.universal.agent.voice

import ai.universal.agent.*
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

internal val Profile?.speechLabel: String get() = if (this == null) OFFLINE_NAME else
    "${access?.title} · $label"

@Composable
internal fun SpeechSetting(state: AgentState, models: () -> Unit) {
    var picker by remember { mutableStateOf(false) }
    val hasCloud = state.speechProfiles.isNotEmpty()
    if (!hasCloud) {
        Surface(shape = RoundedCornerShape(20.dp)) {
            ListItem(
                headlineContent = { Text("本机离线听写") },
                supportingContent = { Text("开启后显示麦克风，中文识别无需联网") },
                leadingContent = { Icon(Icons.Outlined.MicNone, null) },
                trailingContent = {
                    Switch(state.offlineSpeech, { state.selectSpeech(null, offline = it) })
                }
            )
        }
        return
    }
    Surface(shape = RoundedCornerShape(20.dp)) {
        ListItem(
            headlineContent = { Text("语音识别") },
            leadingContent = { Icon(Icons.Outlined.MicNone, null) },
            supportingContent = { Text(when {
                !state.speech.visible -> "跟随当前模型 · 无匹配入口"
                state.followsChat -> "跟随当前模型 · ${state.speech.source?.access?.title}"
                else -> state.speech.source.speechLabel
            }) },
            trailingContent = { Icon(Icons.Outlined.ChevronRight, "选择识别服务") },
            modifier = Modifier.clickable { picker = true }
        )
    }
    if (picker) SpeechPicker(state, models) { picker = false }
}

@Composable
internal fun SpeechPicker(state: AgentState, models: () -> Unit, close: () -> Unit) {
    val current = state.speech.source
    val profiles = state.speechProfiles
    var confirm by remember { mutableStateOf<Profile?>(null) }
    val colors = MaterialTheme.colorScheme
    val target = confirm
    if (target != null) {
        val service = requireNotNull(target.access)
        AlertDialog(onDismissRequest = { confirm = null },
            title = { Text("使用云端语音识别？") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(target.speechLabel, fontWeight = FontWeight.SemiBold)
                    Text("${service.asrName} · 每次最多 ${target.limitSeconds} 秒", color = colors.primary)
                    Text("今后使用听写或语音对话，每次说完会把这段录音发给${service.company}转文字。可随时切回本机离线。聊天模型和语音服务可以不同。")
                    if (service.plan) {
                        Text(service.note)
                        Text(service.usageNote)
                    } else {
                        Text("使用按量 API 账户，语音费与聊天费分开计算。请先核对账户余量和价格。")
                    }
                    if (service.isMiniMax) Text("MiniMax 两种计费共用地址，实际扣费取决于密钥。")
                    if (service == Access.ARK_AGENT) Text("火山套餐采用分段传输，说完后需等候接近录音时长的时间。")
                    Text("失败时不会自动换服务、重发录音或改用其他计费方式。")
                }
            },
            dismissButton = { TextButton({ confirm = null }) { Text("返回") } },
            confirmButton = {
                Button({
                    state.selectSpeech(target)
                    close()
                }) { Text(if (service.plan) "确认适用并启用" else "确认启用") }
            })
        return
    }
    Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.padding(16.dp).widthIn(max = 520.dp).fillMaxWidth().heightIn(max = 600.dp),
            shape = RoundedCornerShape(24.dp)) {
            Column(Modifier.padding(vertical = 12.dp)) {
                Row(Modifier.padding(start = 18.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("语音识别", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                    IconButton(close) { Icon(Icons.Outlined.Close, "关闭语音设置") }
                }
                LazyColumn(Modifier.weight(1f, fill = false)) {
                    item {
                        ListItem(
                            headlineContent = { Text("跟随当前模型") },
                            supportingContent = { Text("缺少兼容语音接口时，自动隐藏输入框的语音按钮") },
                            leadingContent = { Icon(Icons.Outlined.AutoAwesome, null) },
                            trailingContent = { if (state.followsChat) Icon(Icons.Outlined.Check, "已选择", tint = colors.primary) },
                            modifier = Modifier.clickable { state.selectSpeech(null); close() }
                        )
                        ListItem(
                            headlineContent = { Text(OFFLINE_NAME) },
                            supportingContent = { Text("已内置 · 无需网络、密钥或系统识别服务") },
                            leadingContent = { Icon(Icons.Outlined.PhoneAndroid, null) },
                            trailingContent = { if (state.offlineSpeech) Icon(Icons.Outlined.Check, "已选择", tint = colors.primary) },
                            modifier = Modifier.clickable { state.selectSpeech(null, offline = true); close() }
                        )
                        HorizontalDivider(Modifier.padding(horizontal = 18.dp))
                        Text("使用已保存的 API 或套餐", Modifier.padding(18.dp, 10.dp), color = colors.primary)
                        Text("识别与聊天独立。只列出已适配且配置完整的官方入口。",
                            Modifier.padding(horizontal = 18.dp), style = MaterialTheme.typography.bodySmall)
                    }
                    items(profiles, key = { it.id }) { profile ->
                        ListItem(
                            headlineContent = { Text(profile.speechLabel, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                            supportingContent = { Text("${profile.access?.asrName} · ${profile.limitSeconds} 秒") },
                            trailingContent = {
                                if (current == profile && !state.followsChat) Icon(Icons.Outlined.Check, "已选择", tint = colors.primary)
                                else Icon(Icons.Outlined.ChevronRight, "查看计费与授权")
                            },
                            modifier = Modifier.clickable { confirm = profile }
                        )
                    }
                }
                TextButton({ close(); models() }, Modifier.padding(horizontal = 10.dp)) { Text("管理模型与 API") }
            }
        }
    }
}
