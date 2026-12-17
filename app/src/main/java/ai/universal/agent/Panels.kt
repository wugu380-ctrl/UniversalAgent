package ai.universal.agent

import ai.universal.agent.data.*
import ai.universal.agent.device.DeviceSettings
import ai.universal.agent.life.AppChooser
import ai.universal.agent.voice.SpeechSetting
import ai.universal.agent.memory.MemorySettings
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import java.text.SimpleDateFormat
import java.util.*

@Composable
fun Confirm(title: String, detail: String, action: String, cancel: () -> Unit, ok: () -> Unit) {
    AlertDialog(onDismissRequest = cancel, title = { Text(title) }, text = { Text(detail) },
        confirmButton = { TextButton(onClick = ok) { Text(action) } },
        dismissButton = { TextButton(onClick = cancel) { Text("取消") } })
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AttachmentSheet(profile: Profile?, dismiss: () -> Unit, pick: (Int) -> Unit) {
    ModalBottomSheet(onDismissRequest = dismiss, containerColor = MaterialTheme.colorScheme.surface) {
        Row(Modifier.fillMaxWidth().padding(start = 18.dp, end = 18.dp, bottom = 30.dp),
            horizontalArrangement = Arrangement.SpaceAround) {
            val choices = listOf("拍照" to Icons.Outlined.PhotoCamera, "图片" to Icons.Outlined.Image,
                "文件" to Icons.Outlined.Folder)
            ai.universal.agent.files.attachmentOptions(profile).forEach { i ->
                val (text, icon) = choices[i]
                Column(Modifier.clip(RoundedCornerShape(20.dp)).clickable { pick(i) }.padding(10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.size(64.dp).background(MaterialTheme.colorScheme.surfaceContainer,
                        RoundedCornerShape(21.dp)), contentAlignment = Alignment.Center) {
                        Icon(icon, null, Modifier.size(29.dp))
                    }
                    Spacer(Modifier.height(10.dp)); Text(text, fontSize = 15.sp)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ModelPicker(s: AgentState, dismiss: () -> Unit, manage: () -> Unit) {
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var query by remember { mutableStateOf("") }
    ModalBottomSheet(onDismissRequest = dismiss, sheetState = sheet, containerColor = MaterialTheme.colorScheme.surface) {
        Text("选择模型", Modifier.padding(start = 24.dp, bottom = 12.dp), fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
        if (s.profiles.size > 5) {
            OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                placeholder = { Text("搜索模型或服务商") }, shape = RoundedCornerShape(18.dp),
                singleLine = true, leadingIcon = { Icon(Icons.Outlined.Search, null) })
        }
        val rows = s.profiles.filter { "${it.label} ${it.model} ${it.serviceLabel} ${it.access?.entryName.orEmpty()}".contains(query.trim(), true) }
        LazyColumn(Modifier.weight(1f, fill = false).heightIn(max = 350.dp)) {
            if (rows.isEmpty() && query.isNotBlank()) item { Text("没有匹配的模型", Modifier.padding(16.dp)) }
            items(rows, key = { it.id }) { profile ->
                ListItem(modifier = Modifier.clickable { s.select(profile); dismiss() },
                    leadingContent = { ProviderLogo(profile.access, 30.dp, profile.model) },
                    headlineContent = { Text(profile.label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    supportingContent = { Text(profile.serviceLabel, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    trailingContent = { if (s.selectedId == profile.id) Icon(Icons.Outlined.Check, "当前模型",
                        tint = MaterialTheme.colorScheme.primary) })
            }
        }
        FilledTonalButton(onClick = manage, Modifier.padding(16.dp).fillMaxWidth()) { Text("管理模型与 API") }
    }
}

@Composable
fun Sidebar(s: AgentState, onPage: (Page) -> Unit) {
    var query by remember { mutableStateOf("") }
    var remove by remember { mutableStateOf<Chat?>(null) }
    val cs = MaterialTheme.colorScheme
    ModalDrawerSheet(Modifier.widthIn(max = 328.dp), drawerContainerColor = cs.surface, windowInsets = WindowInsets(0)) {
        Column(Modifier.fillMaxHeight().padding(14.dp)) {
            Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Image(painterResource(R.drawable.orb), null, Modifier.size(30.dp))
                Text("Agent", Modifier.padding(start = 8.dp), fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
            }
            FilledTonalButton(onClick = { s.navigate(); onPage(Page.CHAT); query = "" },
                Modifier.fillMaxWidth().padding(vertical = 10.dp).height(48.dp)) {
                Icon(Icons.Outlined.Add, null); Spacer(Modifier.width(7.dp)); Text("新建对话")
            }
            OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(),
                placeholder = { Text("搜索对话") }, shape = RoundedCornerShape(22.dp), singleLine = true,
                leadingIcon = { Icon(Icons.Outlined.Search, null) },
                trailingIcon = { if (query.isNotEmpty()) IconButton({ query = "" }) { Icon(Icons.Outlined.Close, "清空搜索") } })
            Text("历史对话", Modifier.padding(start = 12.dp, top = 20.dp, bottom = 8.dp), fontSize = 13.sp, color = cs.onSurfaceVariant)
            val filtered = remember(query, s.chats) {
                if (query.isBlank()) s.chats else s.chats.filter { chat ->
                    chat.entries.any { it.text.contains(query.trim(), ignoreCase = true) ||
                        it.files.any { f -> f.name.contains(query.trim(), ignoreCase = true) } }
                }
            }
            LazyColumn(Modifier.fillMaxWidth().weight(1f)) {
                if (filtered.isEmpty()) item {
                    Text(if (query.isEmpty()) "还没有对话" else "没有找到匹配的对话", Modifier.padding(12.dp), color = cs.onSurfaceVariant)
                }
                items(filtered, key = { it.id }) { chat ->
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                        .background(if (s.current.id == chat.id) cs.surfaceContainer else cs.surface)
                        .clickable { s.navigate(chat); onPage(Page.CHAT) }.padding(start = 12.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Text(chat.title, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 15.sp)
                        IconButton({ remove = chat }) { Icon(Icons.Outlined.DeleteOutline, "删除对话", Modifier.size(18.dp), tint = cs.onSurfaceVariant) }
                    }
                }
            }
            HorizontalDivider(color = cs.outlineVariant)
            Option(Icons.Outlined.TaskAlt, "任务管理") { onPage(Page.TASKS) }
            Option(Icons.Outlined.Settings, "设置") { onPage(Page.SETTINGS) }
        }
    }
    remove?.let { chat ->
        Confirm("删除这段对话？", "将删除「${chat.title}」及仅属于它的本地附件。此操作无法撤销。", "删除", { remove = null }) {
            remove = null; s.delete(chat)
        }
    }
}

@Composable
private fun Option(icon: ImageVector, text: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable(onClick = onClick)
        .padding(horizontal = 12.dp, vertical = 15.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, Modifier.size(22.dp))
        Text(text, Modifier.weight(1f).padding(start = 12.dp), fontSize = 16.sp)
        Icon(Icons.Outlined.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun Heading(label: String, back: () -> Unit) {
    Box(Modifier.fillMaxWidth().height(58.dp)) {
        IconButton(back, Modifier.align(Alignment.CenterStart)) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "返回") }
        Text(label, Modifier.align(Alignment.Center), fontWeight = FontWeight.SemiBold, fontSize = 19.sp)
    }
}

@Composable
fun Settings(s: AgentState, back: () -> Unit, models: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    var reset by remember { mutableStateOf(false) }
    var apps by remember { mutableStateOf(false) }
    if (apps) AppChooser { apps = false }
    Column(Modifier.fillMaxHeight().widthIn(max = 680.dp).padding(horizontal = 16.dp)) {
        Heading("设置", back)
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Surface(shape = RoundedCornerShape(20.dp)) {
                Option(Icons.Outlined.Layers, "模型与 API", models)
            }
            Surface(shape = RoundedCornerShape(20.dp)) {
                Option(Icons.Outlined.Apps, "应用连接") { apps = true }
            }
            if (s.vaultError) {
                OutlinedButton(onClick = { reset = true }) { Text("清除无法解密的模型配置") }
            }
            SpeechSetting(s, models)
            if (s.devices.enabled || s.model?.let { it.tools && it.access?.codingOnly != true } == true) {
                DeviceSettings(s.devices, s.model, s.busy, models)
            }
            MemorySettings(s.memory, s.model, s.busy)
            Section("外观") {
                Appearance.entries.forEach { mode ->
                    Row(Modifier.fillMaxWidth().clickable { s.theme(mode) }.padding(vertical = 13.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Text(mode.title, Modifier.weight(1f))
                        if (mode == s.appearance) Icon(Icons.Outlined.Check, "已选中", tint = cs.primary)
                    }
                }
            }
            Section("数据与权限") {
                Text("模型配置经 Android Keystore 加密。对话和附件保存在应用私有目录，卸载后会删除。", color = cs.onSurfaceVariant)
                Text("发送时会提交本轮附件和最近的对话文字。重新生成时会再次提交原提问的附件。图片将压缩，Word 和 PPT 仅提取正文，PDF 按原文件发送。", color = cs.onSurfaceVariant)
                Text("本机语音识别无需联网。选择云端后，录音只交给选定的语音服务，聊天模型接收文字。应用不保存录音。语音对话朗读仅使用系统标明可离线的声音。", color = cs.onSurfaceVariant)
            }
            Text("Universal Agent   ${BuildConfig.VERSION_NAME}", Modifier.padding(12.dp), color = cs.onSurfaceVariant, fontSize = 13.sp)
        }
    }
}

@Composable
private fun Section(label: String, content: @Composable ColumnScope.() -> Unit) {
    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp)) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(label, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Medium, fontSize = 14.sp)
            content()
        }
    }
}

@Composable
fun Tasks(s: AgentState, back: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val tasks = s.chats.flatMap { chat -> chat.entries.mapIndexedNotNull { i, reply ->
        if (reply.role == "assistant") Triple(chat, chat.entries[i - 1], reply) else null
    } }.distinctBy { it.third.id }.sortedByDescending { it.third.time }
    val date = remember { SimpleDateFormat("MM-dd HH:mm", Locale.CHINA) }
    Column(Modifier.fillMaxHeight().widthIn(max = 680.dp).padding(horizontal = 16.dp)) {
        Heading("任务管理", back)
        if (tasks.isEmpty()) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("还没有任务", color = cs.onSurfaceVariant)
        }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(tasks, key = { it.third.id }) { (chat, prompt, reply) ->
                val state = when (reply.phase) {
                    Phase.DONE -> "回复完成"
                    Phase.FAILED -> "请求失败"
                    Phase.STOPPED -> "已停止"
                    Phase.RUNNING -> if (s.devices.request != null) "等待选择应用" else "进行中"
                }
                Surface(onClick = { if (chat.id == s.current.id) back() else if (!s.busy) { s.navigate(chat); back() }
                    else s.notice("请先停止或等待当前任务结束") }, shape = RoundedCornerShape(20.dp)) {
                    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(prompt.text.ifBlank { prompt.files.firstOrNull()?.name.orEmpty() },
                            fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text("$state  ·  ${date.format(Date(reply.time))}  ·  ${reply.engine}",
                            color = if (reply.phase == Phase.FAILED) cs.error else cs.primary, fontSize = 13.sp)
                        reply.activity.forEach { Text(it, color = cs.onSurfaceVariant, fontSize = 14.sp) }
                        if (reply.phase == Phase.RUNNING) OutlinedButton(s::stop) { Text("停止任务") }
                    }
                }
            }
        }
    }
}
