package ai.universal.agent.models

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ai.universal.agent.Profile
import ai.universal.agent.ProviderLogo
import ai.universal.agent.Protocol
import ai.universal.agent.serviceLabel
import ai.universal.agent.newModelDraft
import ai.universal.agent.access

internal val Protocol.title get() = when (this) {
    Protocol.CHAT -> "Chat Completions"
    Protocol.RESPONSES -> "Responses"
    Protocol.MESSAGES -> "Anthropic Messages"
}

@Composable
fun ModelsScreen(
    profiles: List<Profile>,
    selectedId: String?,
    onBack: () -> Unit,
    onSelect: (Profile) -> Unit,
    onSave: (Profile) -> Boolean,
    onDelete: (Profile) -> Boolean,
    onImport: (List<Profile>) -> Boolean
) {
    var editing by remember { mutableStateOf<Profile?>(null) }
    var picking by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<Profile?>(null) }
    val draft = editing
    if (draft != null) {
        ModelEditor(
            initial = draft,
            profiles = profiles,
            title = if (profiles.any { it.id == draft.id }) "编辑模型" else "添加模型",
            onClose = { editing = null },
            onSave = { if (onSave(it)) onBack() },
            onImport = if (profiles.any { it.id == draft.id }) null else { rows ->
                if (onImport(rows)) onBack()
            }
        )
        return
    }
    if (picking) {
        AccessPicker(back = { picking = false }, select = { editing = it })
        return
    }

    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        ModelsHeader("模型与 API", onBack)
        LazyColumn(
            modifier = Modifier.weight(1f).widthIn(max = 680.dp).fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = if (profiles.isEmpty()) Arrangement.Center else Arrangement.spacedBy(10.dp)
        ) {
            if (profiles.isEmpty()) {
                item {
                    Column(
                        Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Box(
                            Modifier.size(76.dp).background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Outlined.Layers, null, Modifier.size(36.dp), tint = MaterialTheme.colorScheme.primary)
                        }
                        Spacer(Modifier.height(22.dp))
                        Text("还没有模型", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.height(10.dp))
                        Text(
                            "选择订阅套餐、按量 API 或自定义接口。\n配置保存在当前设备。",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                        Spacer(Modifier.height(24.dp))
                        AddButton(Modifier.widthIn(min = 168.dp)) { picking = true }
                    }
                }
            } else {
                item {
                    Text(
                        "点按即可切换模型。切换后，当前对话的上下文会随下一条消息发给所选服务商。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp)
                    )
                }
                items(profiles, key = { it.id }) { profile ->
                    ModelRow(
                        profile,
                        active = profile.id == selectedId,
                        onClick = { onSelect(profile); onBack() },
                        onEdit = { editing = profile },
                        onCopy = {
                            editing = profile.newModelDraft()
                        },
                        onDelete = { deleting = profile }
                    )
                }
                item {
                    AddButton(Modifier.padding(top = 8.dp).fillMaxWidth()) { picking = true }
                }
            }
        }
    }
    deleting?.let { profile ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("删除模型配置？") },
            text = { Text("将从本机移除「${profile.label}」的配置和密钥。历史对话会保留。") },
            confirmButton = {
                TextButton(onClick = { if (onDelete(profile)) deleting = null }) {
                    Text("删除", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("取消") } }
        )
    }
}

@Composable
internal fun ModelsHeader(title: String, onBack: () -> Unit) {
    Box(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 8.dp)) {
        IconButton(onClick = onBack, modifier = Modifier.align(Alignment.CenterStart)) {
            Icon(Icons.AutoMirrored.Outlined.ArrowBack, "返回")
        }
        Text(
            title,
            modifier = Modifier.align(Alignment.Center).padding(horizontal = 48.dp),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
private fun AddButton(modifier: Modifier, onClick: () -> Unit) {
    Button(onClick = onClick, modifier = modifier.heightIn(min = 50.dp)) {
        Icon(Icons.Outlined.Add, null, Modifier.size(20.dp))
        Spacer(Modifier.width(6.dp))
        Text("添加模型")
    }
}

@Composable
private fun ModelRow(
    profile: Profile,
    active: Boolean,
    onClick: () -> Unit,
    onEdit: () -> Unit,
    onCopy: () -> Unit,
    onDelete: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    var expanded by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp))
            .background(if (active) colors.primaryContainer.copy(alpha = 0.55f) else colors.surface)
            .semantics { selected = active }
            .clickable(onClickLabel = "使用此模型", onClick = onClick)
            .padding(start = 16.dp, end = 4.dp, top = 16.dp, bottom = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ProviderLogo(profile.access, 34.dp, profile.model)
        Column(Modifier.weight(1f).padding(horizontal = 14.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(profile.label, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.titleMedium,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (active) {
                    Spacer(Modifier.width(7.dp))
                    Icon(Icons.Outlined.CheckCircle, "当前模型", Modifier.size(17.dp), tint = colors.primary)
                }
            }
            Text(
                listOf(profile.serviceLabel, profile.model.takeIf { it != profile.label }, profile.protocol.title)
                    .filterNotNull().joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (profile.access?.listModels != false) {
            IconButton(onClick = onCopy) {
                Icon(Icons.Outlined.Add, "为 ${profile.label} 添加模型", tint = colors.primary)
            }
        }
        Box {
            IconButton(onClick = { expanded = true }) { Icon(Icons.Outlined.MoreVert, "管理 ${profile.label}") }
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                DropdownMenuItem(
                    text = { Text("编辑") },
                    leadingIcon = { Icon(Icons.Outlined.Edit, null) },
                    onClick = { expanded = false; onEdit() }
                )
                if (profile.access?.listModels != false) DropdownMenuItem(
                    text = { Text("添加同一服务商的模型") },
                    leadingIcon = { Icon(Icons.Outlined.Add, null) },
                    onClick = { expanded = false; onCopy() }
                )
                DropdownMenuItem(
                    text = { Text("删除", color = colors.error) },
                    leadingIcon = { Icon(Icons.Outlined.DeleteOutline, null, tint = colors.error) },
                    onClick = { expanded = false; onDelete() }
                )
            }
        }
    }
}
