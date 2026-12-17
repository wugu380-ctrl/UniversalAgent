package ai.universal.agent.memory

import ai.universal.agent.Profile
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

private enum class Panel { CLOSED, LIST, EDIT, REMOVE, CLEAR, CLEAR_ALL }

@Composable
fun MemorySettings(memory: PersonalMemory, profile: Profile?, busy: Boolean) {
    key(memory, profile) {
        var panel by remember { mutableStateOf(Panel.CLOSED) }
        var selected by remember { mutableIntStateOf(0) }
        var result by remember { mutableStateOf<Result<Notes>?>(null) }
        var saving by remember { mutableStateOf(false) }
        var failed by remember { mutableStateOf(false) }
        var retry by remember { mutableIntStateOf(0) }
        val scope = rememberCoroutineScope()
        LaunchedEffect(retry) {
            result = withContext(Dispatchers.IO) { runCatching { profile?.let(memory::read) ?: Notes() } }
        }
        val notes = result?.getOrNull()
        val editable = !busy && !saving && result != null
        val subtitle = when {
            profile == null -> "选择模型后可添加个人偏好"
            result == null -> "正在读取…"
            notes == null -> "读取失败，点此处理"
            else -> (if (notes.enabled) "已开启" else "已关闭") + " · ${notes.items.size} 条 · ${profile.label}"
        }
        Surface(onClick = { panel = Panel.LIST }, shape = RoundedCornerShape(20.dp)) {
            Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.BookmarkBorder, null, Modifier.size(22.dp))
                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                    Text("长期记忆")
                    Text(subtitle, style = MaterialTheme.typography.bodySmall, maxLines = 1,
                        overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Icon(Icons.Outlined.ChevronRight, null)
            }
        }

        fun save(next: Notes?) {
            if (!editable || saving) return
            saving = true
            failed = false
            scope.launch {
                val change = withContext(Dispatchers.IO) {
                    runCatching {
                        if (next == null) memory.clearAll() else memory.write(checkNotNull(profile), next)
                    }
                }
                if (change.isSuccess) {
                    result = Result.success(next ?: Notes())
                    panel = Panel.LIST
                } else {
                    failed = true
                    if (next == null) { result = null; retry++ }
                }
                saving = false
            }
        }
        val cs = MaterialTheme.colorScheme
        val properties = DialogProperties(securePolicy = SecureFlagPolicy.SecureOn)
        val back: () -> Unit = {
            if (!saving) {
                failed = false
                panel = if (panel == Panel.LIST) Panel.CLOSED else Panel.LIST
            }
        }
        val recipient = profile?.let {
            val host = it.baseUrl.trim().toHttpUrlOrNull()?.host ?: "当前服务地址"
            "${it.model}（$host）"
        }
        when (panel) {
            Panel.CLOSED -> Unit
            Panel.LIST -> AlertDialog(
                properties = properties, onDismissRequest = back, title = { Text("长期记忆") },
                text = {
                    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        when {
                            profile == null -> Text("先在首页选择模型。每个模型配置单独保存记忆。")
                            result == null -> LinearProgressIndicator(Modifier.fillMaxWidth())
                            notes == null -> {
                                Text("这份记忆无法读取，已暂停向当前模型发送消息。可重试或清空这份记忆。", color = cs.error)
                                TextButton({ result = null; retry++ }, enabled = editable) { Text("重试") }
                            }
                            else -> {
                                Text("开启后，每条消息都会把下列偏好发给 $recipient。")
                                Text("只保存你手动添加的内容，在本机加密存放。请勿填写密码等敏感信息。", color = cs.onSurfaceVariant)
                                val canToggle = editable && notes.items.isNotEmpty()
                                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp)
                                    .toggleable(notes.enabled, enabled = canToggle, role = Role.Switch) {
                                        save(notes.copy(enabled = it))
                                    }, verticalAlignment = Alignment.CenterVertically) {
                                    Text("使用长期记忆", Modifier.weight(1f))
                                    Switch(notes.enabled, onCheckedChange = null, enabled = canToggle)
                                }
                                notes.items.forEachIndexed { index, item ->
                                    HorizontalDivider()
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(item, Modifier.weight(1f))
                                        IconButton({ selected = index; panel = Panel.EDIT }, enabled = editable) {
                                            Icon(Icons.Outlined.Edit, "编辑第 ${index + 1} 条记忆", Modifier.size(18.dp))
                                        }
                                        IconButton({ selected = index; panel = Panel.REMOVE }, enabled = editable) {
                                            Icon(Icons.Outlined.DeleteOutline, "删除第 ${index + 1} 条记忆", Modifier.size(18.dp))
                                        }
                                    }
                                }
                                if (notes.items.isEmpty()) Text("先添加一条记忆，再开启使用。", color = cs.onSurfaceVariant)
                                FilledTonalButton({ selected = notes.items.size; panel = Panel.EDIT },
                                    enabled = editable && notes.items.size < MAX_NOTES, modifier = Modifier.fillMaxWidth()) {
                                    Text("添加记忆（${notes.items.size}/$MAX_NOTES）")
                                }
                            }
                        }
                        if (busy) Text("当前任务结束后可以修改记忆。")
                        if (failed) Text("更改未完成，请检查存储空间后重试。", color = cs.error)
                        if (profile != null && notes?.items?.isEmpty() != true)
                            TextButton({ panel = Panel.CLEAR }, enabled = editable) { Text("清空当前模型记忆", color = cs.error) }
                        TextButton({ panel = Panel.CLEAR_ALL }, enabled = editable) { Text("清空本机全部记忆", color = cs.error) }
                    }
                },
                confirmButton = { TextButton(back, enabled = !saving) { Text("完成") } }
            )
            Panel.EDIT -> if (notes != null) {
                val original = notes.items.getOrNull(selected)
                var draft by remember { mutableStateOf(original.orEmpty()) }
                val value = draft.trim()
                val duplicate = value != original && value in notes.items
                AlertDialog(
                    properties = properties, onDismissRequest = back,
                    title = { Text(if (original == null) "添加记忆" else "编辑记忆") },
                    text = {
                        Column(Modifier.verticalScroll(rememberScrollState())) {
                            Text(if (notes.enabled) "保存后将随下一条消息发给 $recipient。" else "仅保存在本机，开启后才会发送。")
                            OutlinedTextField(draft, { draft = it }, Modifier.fillMaxWidth().padding(top = 12.dp),
                                enabled = !saving, minLines = 2, maxLines = 5,
                                placeholder = { Text("例如，我喜欢简洁的中文回答") },
                                isError = duplicate || draft.length > MAX_LENGTH, supportingText = {
                                    Text(if (duplicate) "已保存过这条记忆" else "${draft.length} / $MAX_LENGTH")
                                })
                            if (failed) Text("保存失败，请重试。", color = cs.error)
                        }
                    },
                    confirmButton = {
                        TextButton({
                            val items = notes.items.toMutableList()
                            if (original == null) items.add(value) else items[selected] = value
                            save(notes.copy(items = items))
                        }, enabled = editable && value.isNotBlank() && draft.length <= MAX_LENGTH && !duplicate) { Text("保存") }
                    },
                    dismissButton = { TextButton(back, enabled = !saving) { Text("取消") } }
                )
            }
            Panel.REMOVE, Panel.CLEAR, Panel.CLEAR_ALL -> {
                val title = when (panel) {
                    Panel.REMOVE -> "删除这条记忆？"
                    Panel.CLEAR -> "清空当前模型记忆？"
                    else -> "清空所有模型的记忆？"
                }
                AlertDialog(
                    properties = properties, onDismissRequest = back, title = { Text(title) },
                    text = {
                        Column(Modifier.verticalScroll(rememberScrollState())) {
                            if (panel == Panel.CLEAR_ALL) Text("包括已删除或更换过地址的模型配置。")
                            if (panel == Panel.REMOVE) Text(notes?.items?.getOrNull(selected).orEmpty())
                            Text("删除后无法恢复。已有对话和已发给服务商的内容不会被删除。")
                            if (failed) Text("未能完成删除，请重试。", color = cs.error)
                        }
                    },
                    confirmButton = {
                        TextButton({
                            when (panel) {
                                Panel.REMOVE -> notes?.let { save(it.remove(selected)) }
                                Panel.CLEAR -> save(Notes())
                                Panel.CLEAR_ALL -> save(null)
                                else -> Unit
                            }
                        }, enabled = editable) { Text("删除", color = cs.error) }
                    },
                    dismissButton = { TextButton(back, enabled = !saving) { Text("取消") } }
                )
            }
        }
    }
}
