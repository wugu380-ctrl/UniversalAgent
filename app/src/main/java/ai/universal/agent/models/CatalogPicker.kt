package ai.universal.agent.models

import ai.universal.agent.Access
import ai.universal.agent.ProviderLogo
import ai.universal.agent.modelBrand
import ai.universal.agent.modelTitle
import ai.universal.agent.ProviderBrand
import ai.universal.agent.net.CatalogModel
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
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
import androidx.compose.ui.window.SecureFlagPolicy

internal fun List<CatalogModel>.eligibleIds(added: Set<String>): Set<String> =
    filter { it.bulkAllowed && it.id !in added }.mapTo(linkedSetOf()) { it.id }

internal fun Set<String>.toggleGroup(group: Set<String>) =
    if (containsAll(group)) this - group else this + group

@Composable
internal fun CatalogPicker(
    access: Access?,
    rows: List<CatalogModel>?,
    added: Set<String>,
    failure: String?,
    available: Boolean?,
    onDismiss: () -> Unit,
    onRefresh: (() -> Unit)?,
    onManual: () -> Unit,
    onImport: ((List<CatalogModel>) -> Unit)?,
    onChoose: (CatalogModel) -> Unit
) {
    var search by remember { mutableStateOf("") }
    var checked by remember(rows) { mutableStateOf(emptySet<String>()) }
    val models = rows.orEmpty()
    val showProducts = remember(rows, access) {
        access != null && models.map { access.modelBrand(it.id) }.distinct().size > 1
    }
    val visible = remember(rows, search, access) {
        val query = search.trim()
        models.filter {
            it.id.contains(query, true) || it.name.contains(query, true) || it.kindLabel.contains(query, true) ||
                (access != null && (modelTitle(it.id).contains(query, true) ||
                    (access.modelBrand(it.id) == ProviderBrand.Doubao && "豆包".contains(query))))
        }
            .sortedBy { if (it.bulkAllowed) 0 else if (it.chatAllowed) 1 else 2 }
    }
    val eligible = remember(visible, added) { visible.eligibleIds(added) }
    val bulk = onImport != null && models.any { it.bulkAllowed && it.id !in added }
    val cs = MaterialTheme.colorScheme
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(
        usePlatformDefaultWidth = false, securePolicy = SecureFlagPolicy.SecureOn
    )) {
        BoxWithConstraints(Modifier.imePadding().padding(12.dp).widthIn(max = 560.dp).fillMaxWidth()) {
            val compact = maxHeight < 340.dp
            Surface(shape = RoundedCornerShape(24.dp), color = cs.surfaceContainerLow) {
                Column(Modifier.fillMaxWidth().heightIn(max = 660.dp).padding(vertical = 8.dp)) {
                    if (!compact || rows == null) {
                        Row(Modifier.padding(start = 20.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            if (access != null) {
                                ProviderLogo(access, 23.dp)
                                Spacer(Modifier.width(10.dp))
                            }
                            Text(if (rows == null) "正在获取模型列表…" else "选择模型 · ${models.size}",
                                Modifier.weight(1f), fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleMedium)
                            if (rows != null && onRefresh != null) IconButton(onClick = onRefresh) {
                                Icon(Icons.Outlined.Refresh, "刷新模型列表")
                            }
                            IconButton(onClick = onDismiss) { Icon(Icons.Outlined.Close, "关闭模型列表") }
                        }
                    }
                    if (rows == null) {
                        LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp))
                    } else {
                        if (!compact) {
                            val status = when {
                                failure == null && models.firstOrNull()?.documented == true ->
                                    if (onRefresh == null) "文档参考 · 未联网验证账户权限"
                                    else "文档参考 · 确认授权后可手动刷新在线列表"
                                failure == null -> "在线列表 · ${models.count { it.bulkAllowed }} 个对话模型" +
                                    when (available) {
                                        true -> " · 余额可用"
                                        false -> " · 余额暂不可用"
                                        else -> ""
                                    }
                                models.isEmpty() -> failure
                                else -> "$failure\n以下为文档参考，未验证账户权限"
                            }
                            Text(status, Modifier.padding(horizontal = 20.dp, vertical = 2.dp),
                                color = if (failure == null) cs.onSurfaceVariant else cs.error,
                                style = MaterialTheme.typography.bodySmall)
                        }
                        if (models.isNotEmpty()) {
                            OutlinedTextField(search, { search = it }, singleLine = true,
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                                shape = RoundedCornerShape(16.dp),
                                leadingIcon = { Icon(Icons.Outlined.Search, null) },
                                placeholder = { Text("搜索模型名称、ID 或类型") },
                                trailingIcon = if (search.isBlank()) null else { {
                                    IconButton(onClick = { search = "" }) { Icon(Icons.Outlined.Close, "清空搜索") }
                                } })
                            LazyColumn(Modifier.weight(1f, fill = false)) {
                                if (visible.isEmpty()) item { Text("没有匹配的模型", Modifier.padding(20.dp)) }
                                items(visible, key = { it.id }) { row ->
                                    val saved = row.id in added && onImport != null
                                    val selectable = row.chatAllowed && !saved
                                    val checkable = onImport != null && row.id in eligible
                                    val selected = row.id in checked
                                    val toggle = { checked = checked.toggleGroup(setOf(row.id)) }
                                    Row(Modifier.fillMaxWidth().clickable(enabled = selectable && (checked.isEmpty() || checkable)) {
                                        if (checked.isEmpty()) onChoose(row) else toggle()
                                    }.padding(start = 20.dp, end = 10.dp, top = 9.dp, bottom = 9.dp),
                                        verticalAlignment = Alignment.CenterVertically) {
                                        if (showProducts) {
                                            ProviderLogo(access, 24.dp, row.id)
                                            Spacer(Modifier.width(10.dp))
                                        }
                                        Column(Modifier.weight(1f)) {
                                            Text(row.id, fontWeight = FontWeight.Medium,
                                                color = if (selectable) cs.onSurface else cs.outline,
                                                style = MaterialTheme.typography.bodyLarge)
                                            Text(row.summary, style = MaterialTheme.typography.bodySmall,
                                                maxLines = 3, overflow = TextOverflow.Ellipsis, color = cs.onSurfaceVariant)
                                        }
                                        when {
                                            saved -> Text("已添加", Modifier.padding(horizontal = 6.dp),
                                                style = MaterialTheme.typography.labelMedium, color = cs.primary)
                                            checkable -> Checkbox(checked = selected, onCheckedChange = { toggle() },
                                                modifier = Modifier.semantics { contentDescription = "勾选 ${row.id}" })
                                            selectable -> Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null, tint = cs.outline)
                                        }
                                    }
                                }
                            }
                        }
                        HorizontalDivider(color = cs.outlineVariant)
                    }
                    Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (bulk) {
                            TextButton(onClick = { checked = checked.toggleGroup(eligible) },
                                enabled = eligible.isNotEmpty()) {
                                Text(if (eligible.isNotEmpty() && checked.containsAll(eligible)) "取消全选"
                                    else if (search.isBlank()) "全选对话 (${eligible.size})" else "全选匹配 (${eligible.size})")
                            }
                        }
                        Spacer(Modifier.weight(1f))
                        if (checked.isEmpty()) {
                            TextButton(onClick = onManual) { Text("手动填写") }
                        } else {
                            Button(onClick = { onImport?.invoke(models.filter { it.id in checked }) }) {
                                Text("添加 ${checked.size} 个")
                            }
                        }
                    }
                }
            }
        }
    }
}
