package ai.universal.agent.life

import ai.universal.agent.AgentState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ShortText
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy

@Composable
internal fun IncomingShareReview(state: AgentState, input: SharedInput) {
    var text by remember(input) { mutableStateOf(input.text) }
    val hasText = input.text.isNotBlank()
    val draft = state.draft
    val canImport = text.isNotBlank() || input.uris.isNotEmpty()
    val issue = if (!canImport) null else runCatching {
        draft.combineShare(text, input.uris.size)
    }.exceptionOrNull()?.message
    AlertDialog(
        properties = DialogProperties(securePolicy = SecureFlagPolicy.SecureOn),
        onDismissRequest = state::dismissShare,
        icon = { Icon(Icons.Outlined.MoveToInbox, null) },
        title = { Text("接收分享") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (hasText) SharedEditor(text) { text = it }
                if (input.uris.isNotEmpty()) Text("共 ${input.uris.size} 个附件，确认后复制到本机。")
                Text("分享内容会作为资料加入草稿。你可以补充要求、查看附件，点发送后才会交给模型。",
                    style = MaterialTheme.typography.bodyMedium)
                if (draft.hasContent || draft.forkAt != null)
                    Text("将保留原草稿，分享内容单独显示。", color = MaterialTheme.colorScheme.primary)
                if (issue != null) Text(issue, color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = { TextButton(onClick = state::dismissShare) { Text("取消") } },
        confirmButton = {
            if (state.canSeparateShare) TextButton(onClick = { state.importShare(input, text, true) }, enabled = canImport) {
                Text("另开对话")
            }
            Button(onClick = { state.importShare(input, text, false) }, enabled = canImport && issue == null) {
                Text("加入草稿")
            }
        }
    )
}

@Composable
private fun SharedEditor(text: String, onText: (String) -> Unit) {
    OutlinedTextField(value = text, onValueChange = { if (it.length <= 64_000) onText(it) },
        label = { Text("分享文字或链接") }, minLines = 2, maxLines = 5, modifier = Modifier.fillMaxWidth())
}

// A single compact reference, separate from the user's message and from ordinary file attachments.
@Composable
internal fun SharedReference(text: String, update: ((String) -> Unit)? = null) {
    var show by remember(text) { mutableStateOf(false) }
    val width = (LocalConfiguration.current.screenWidthDp - 72).coerceIn(140, 320).dp
    val colors = MaterialTheme.colorScheme
    Surface(onClick = { show = true }, shape = MaterialTheme.shapes.large,
        color = colors.secondaryContainer, modifier = Modifier.width(width)) {
        Row(Modifier.padding(start = 12.dp, top = 6.dp, bottom = 6.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.AutoMirrored.Outlined.ShortText, null, tint = colors.primary)
            Column(Modifier.weight(1f).padding(horizontal = 8.dp)) {
                Text("来自分享", style = MaterialTheme.typography.labelMedium, color = colors.primary)
                Text(text.trim(), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
            }
            if (update != null) IconButton(onClick = { update("") }) {
                Icon(Icons.Outlined.Close, "移除分享资料", Modifier.size(18.dp))
            }
        }
    }
    if (show) {
        var edited by remember(text) { mutableStateOf(text) }
        AlertDialog(onDismissRequest = { show = false }, title = { Text("分享资料") },
            properties = DialogProperties(securePolicy = SecureFlagPolicy.SecureOn),
            text = {
                if (update == null) SelectionContainer {
                    Text(text, modifier = Modifier.verticalScroll(rememberScrollState()))
                } else SharedEditor(edited) { edited = it }
            },
            confirmButton = {
                TextButton(onClick = { show = false; update?.invoke(edited) }, enabled = edited.isNotBlank()) {
                    Text(if (update == null) "关闭" else "保留修改")
                }
            },
            dismissButton = { if (update != null) TextButton(onClick = { show = false }) { Text("取消") } }
        )
    }
}
