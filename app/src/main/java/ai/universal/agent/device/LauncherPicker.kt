package ai.universal.agent.device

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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

@Composable
fun LauncherPicker(
    candidates: List<LaunchTarget>,
    suggested: String,
    onDismiss: () -> Unit,
    onOpen: (LaunchTarget) -> Unit
) {
    val request = remember(suggested) { launcherText(suggested) }
    var search by remember(suggested) { mutableStateOf(request) }
    var chosen by remember(suggested, candidates) { mutableStateOf<LaunchTarget?>(null) }
    var submitted by remember(suggested, candidates) { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    val target = chosen
    if (target != null) {
        AlertDialog(onDismissRequest = onDismiss,
            title = { Text("允许打开此应用？") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("模型请求打开「$request」")
                    Surface(shape = RoundedCornerShape(16.dp), color = colors.primaryContainer) {
                        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(target.label, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleMedium)
                            Text(target.packageName, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    Text("只向当前模型回报所选应用名和启动状态，不发送应用列表。查看界面和操作需另行确认。")
                }
            },
            dismissButton = { TextButton({ chosen = null }) { Text("重新选择") } },
            confirmButton = {
                Button({
                    if (!submitted) {
                        submitted = true
                        onOpen(target)
                    }
                }, enabled = !submitted) { Text("允许这一次") }
            })
        return
    }
    val matches = remember(candidates, search) { launcherMatches(candidates, search) }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.padding(16.dp).widthIn(max = 500.dp).fillMaxWidth().heightIn(max = 520.dp),
            shape = RoundedCornerShape(26.dp)) {
            Column(Modifier.padding(vertical = 10.dp)) {
                Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text("选择要打开的应用", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    IconButton(onDismiss) { Icon(Icons.Outlined.Close, "拒绝打开") }
                }
                LazyColumn(Modifier.weight(1f, fill = false)) {
                    item {
                        Text("模型请求打开「$request」", Modifier.padding(horizontal = 20.dp),
                            color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                        OutlinedTextField(search, { search = it.take(128) },
                            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                            placeholder = { Text("搜索应用名称或包名") }, singleLine = true, shape = RoundedCornerShape(18.dp),
                            leadingIcon = { Icon(Icons.Outlined.Search, null) },
                            trailingIcon = {
                                if (search.isNotEmpty()) IconButton({ search = "" }) {
                                    Icon(Icons.Outlined.Clear, "清空搜索，查看全部应用")
                                }
                            })
                    }
                    if (matches.isEmpty()) item {
                        Column(Modifier.padding(horizontal = 20.dp, vertical = 10.dp)) {
                            Text(if (candidates.isEmpty()) "系统未返回可打开的应用" else "没有找到匹配的应用")
                            if (candidates.isNotEmpty()) TextButton({ search = "" }) { Text("查看全部应用") }
                        }
                    }
                    items(matches) { candidate ->
                        ListItem(
                            headlineContent = { Text(candidate.label, fontWeight = FontWeight.Medium) },
                            supportingContent = { Text(candidate.packageName) },
                            trailingContent = { Icon(Icons.Outlined.ChevronRight, null, tint = colors.primary) },
                            modifier = Modifier.clickable { chosen = candidate }
                        )
                    }
                }
            }
        }
    }
}
