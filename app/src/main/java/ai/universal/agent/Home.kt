package ai.universal.agent

import ai.universal.agent.data.*
import ai.universal.agent.files.FileCard
import ai.universal.agent.files.Markdown
import ai.universal.agent.life.LifeActionCard
import ai.universal.agent.life.ShareTextAction
import ai.universal.agent.life.SharedReference
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.*
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*

@Composable
private fun Orb(size: Int) {
    val color = MaterialTheme.colorScheme.primary
    Image(painterResource(R.drawable.orb), null, Modifier.size(size.dp).drawBehind {
        drawCircle(Brush.radialGradient(listOf(color.copy(alpha = .19f), Color.Transparent),
            center = center, radius = this.size.width * .81f), radius = this.size.width * .81f)
    })
}

@Composable
fun Home(s: AgentState, menu: () -> Unit, choose: () -> Unit, add: () -> Unit, send: () -> Unit,
         dictate: () -> Unit, voice: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val empty = s.current.entries.isEmpty()
    val focus = remember { FocusRequester() }
    val progress by animateFloatAsState(if (empty) 0f else 1f, tween(330), label = "composer")
    val requester = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val go = {
        requester.clearFocus()
        keyboard?.hide()
        send()
    }
    val compactWidth = LocalConfiguration.current.screenWidthDp < 360
    val profile = s.model
    val label = profile?.label ?: "添加模型"
    Column(Modifier.fillMaxSize().drawBehind {
        if (empty) {
            val tint = cs.primary.copy(alpha = .065f)
            drawRect(Brush.radialGradient(listOf(tint, Color.Transparent),
                center = Offset(size.width * .54f, size.height * .42f), radius = size.minDimension * .75f))
        }
    }, horizontalAlignment = Alignment.CenterHorizontally) {
        BoxWithConstraints(Modifier.fillMaxWidth().height(62.dp).padding(horizontal = 9.dp)) {
            val centerSpace = if (compactWidth) 72.dp else 106.dp
            val pickerWidth = ((maxWidth - centerSpace) / 2).coerceIn(56.dp, 172.dp)
            IconButton(onClick = menu, modifier = Modifier.align(Alignment.CenterStart)) {
                Icon(Icons.Outlined.Menu, "打开侧边栏", Modifier.size(25.dp))
            }
            Row(Modifier.align(Alignment.Center), verticalAlignment = Alignment.CenterVertically) {
                if (!compactWidth) { Orb(27); Spacer(Modifier.width(6.dp)) }
                Text("Agent", fontWeight = FontWeight.SemiBold, fontSize = 20.sp, letterSpacing = (-.45).sp)
            }
            Surface(onClick = choose, shape = CircleShape,
                modifier = Modifier.align(Alignment.CenterEnd).widthIn(max = pickerWidth),
                color = cs.surface, shadowElevation = 1.dp, border = BorderStroke(1.dp, cs.outlineVariant.copy(.65f))) {
                Row(Modifier.padding(start = if (profile == null) 12.dp else 10.dp, end = 7.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    if (profile != null && pickerWidth >= 100.dp) {
                        ProviderLogo(profile.access, 19.dp, profile.model)
                        Spacer(Modifier.width(6.dp))
                    }
                    Text(label, Modifier.weight(1f, false), maxLines = 1, overflow = TextOverflow.Ellipsis,
                        fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    Icon(Icons.Outlined.ExpandMore, "选择模型", Modifier.size(17.dp))
                }
            }
        }
        BoxWithConstraints(Modifier.widthIn(max = 760.dp).fillMaxWidth().weight(1f + progress),
            contentAlignment = Alignment.BottomCenter) {
            if (empty && maxHeight >= 62.dp) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    if (this@BoxWithConstraints.maxHeight >= 172.dp) { Orb(100); Spacer(Modifier.height(17.dp)) }
                    Text("有什么想聊的或想让我做的？", Modifier.padding(horizontal = 12.dp),
                        fontWeight = FontWeight.SemiBold,
                        fontSize = if (compactWidth) 19.sp else 22.sp,
                        textAlign = TextAlign.Center, lineHeight = 30.sp, letterSpacing = (-.4).sp)
                    Spacer(Modifier.height(if (this@BoxWithConstraints.maxHeight >= 172.dp) 30.dp else 12.dp))
                }
            } else if (!empty) {
                key(s.current.id) { ChatList(s, focus, go) }
            }
        }
        Column(Modifier.widthIn(max = 720.dp).fillMaxWidth().padding(horizontal = 16.dp)) {
            if (s.vaultError || s.storageError) Text(
                if (s.storageError) "本地记录加载失败，请重启应用。为保留数据，已暂停发送。"
                else "模型配置无法解密，请前往设置处理。", color = cs.error, fontSize = 14.sp)
            if (s.draft.forkAt != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("发送后将从此处新建分支，保留原对话", Modifier.weight(1f), color = cs.primary, fontSize = 13.sp)
                    IconButton(onClick = s::clearDraft) { Icon(Icons.Outlined.Close, "取消编辑") }
                }
            }
            if (s.draft.sharedText.isNotBlank() || s.draft.files.isNotEmpty() || s.importing) {
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (s.draft.sharedText.isNotBlank()) SharedReference(s.draft.sharedText, s::changeSharedText)
                    s.draft.files.forEach { file -> key(file.id) { FileCard(file) { s.remove(file) } } }
                    if (s.importing) CircularProgressIndicator(Modifier.size(28.dp))
                }
            }
            Composer(s, focus, add, go, dictate, voice)
        }
        Spacer(Modifier.height(13.dp))
        if (progress < 1f) Spacer(Modifier.weight((1f - progress).coerceAtLeast(.001f)))
    }
}

private val Purple = Brush.linearGradient(listOf(Color(0xFF8876FF), Color(0xFF5C49DC)))

@Composable
private fun Composer(s: AgentState, focus: FocusRequester, add: () -> Unit,
                     send: () -> Unit, dictate: () -> Unit, voice: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(29.dp)
    val textStyle = MaterialTheme.typography.bodyLarge.copy(
        color = cs.onSurface, fontSize = 17.sp, lineHeight = 24.sp)
    val active = s.draft.hasContent
    val ready = !s.importing && (active || s.model == null)
    Surface(Modifier.fillMaxWidth().padding(bottom = 3.dp),
        color = cs.surface, shape = shape, shadowElevation = 5.dp,
        border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = .65f))) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 5.dp, vertical = 5.dp),
            verticalAlignment = Alignment.Bottom) {
            IconButton(onClick = add, enabled = !s.importing) {
                Icon(Icons.Outlined.Add, "添加附件", Modifier.size(27.dp))
            }
            BasicTextField(
                value = s.draft.text, onValueChange = s::type, modifier = Modifier
                    .weight(1f).focusRequester(focus).heightIn(min = 48.dp),
                minLines = 1, maxLines = if (LocalConfiguration.current.screenHeightDp < 460) 2 else 5,
                textStyle = textStyle,
                cursorBrush = SolidColor(cs.primary),
                decorationBox = { inner ->
                    Box(Modifier.fillMaxWidth().padding(vertical = 12.dp),
                        contentAlignment = Alignment.CenterStart) {
                        if (s.draft.text.isEmpty()) Text(if (!active) "输入消息…" else "输入要求，留空则概括资料", style = textStyle,
                            color = cs.onSurfaceVariant.copy(.78f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        inner()
                    }
                })
            if (s.speech.visible && !s.busy && !s.importing) IconButton(onClick = dictate) {
                Icon(Icons.Outlined.MicNone, "语音输入", Modifier.size(24.dp))
            }
            if (s.speech.visible && s.model != null && !s.busy && !s.importing) IconButton(onClick = voice) {
                Icon(Icons.Outlined.GraphicEq, "语音对话", Modifier.size(25.dp))
            }
            IconButton(onClick = if (s.busy) s::stop else send, enabled = s.busy || ready) {
                Box(Modifier.size(44.dp).clip(CircleShape)
                    .background(if (s.busy || ready) Purple else SolidColor(cs.primary.copy(.44f))),
                    contentAlignment = Alignment.Center) {
                    Icon(if (s.busy) Icons.Outlined.Stop else Icons.Outlined.ArrowUpward,
                        if (s.busy) "停止生成" else "发送", tint = Color.White)
                }
            }
        }
    }
}

@Composable
private fun ChatList(s: AgentState, focus: FocusRequester, send: () -> Unit) {
    val entries = s.current.entries
    val list = rememberLazyListState()
    val clipboard = LocalClipboardManager.current
    var follow by remember { mutableStateOf(true) }
    LaunchedEffect(list) {
        snapshotFlow { list.isScrollInProgress to list.canScrollForward }.collect { (moving, further) ->
            if (moving) follow = !further
        }
    }
    LaunchedEffect(entries.size) { follow = true; list.scrollToItem(entries.lastIndex, Int.MAX_VALUE / 4) }
    LaunchedEffect(entries.last().text.length, entries.last().phase, entries.last().files.size) {
        if (follow && !list.isScrollInProgress) list.scrollToItem(entries.lastIndex, Int.MAX_VALUE / 4)
    }
    Box(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), state = list,
            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(15.dp)) {
            itemsIndexed(entries, key = { _, it -> it.id }) { index, msg ->
                val mine = msg.role == "user"
                val canEdit = !s.busy && !s.importing
                Column(Modifier.fillMaxWidth(), horizontalAlignment = if (mine) Alignment.End else Alignment.Start) {
                    if (mine) {
                        if (msg.sharedText.isNotBlank()) {
                            SharedReference(msg.sharedText)
                            Spacer(Modifier.height(5.dp))
                        }
                        msg.files.forEach { FileCard(it); Spacer(Modifier.height(5.dp)) }
                        if (msg.text.isNotEmpty()) Box(Modifier.widthIn(max = 530.dp).fillMaxWidth(.85f),
                            contentAlignment = Alignment.CenterEnd) {
                            SelectionContainer {
                                Text(msg.text, Modifier.clip(RoundedCornerShape(21.dp, 21.dp, 5.dp, 21.dp))
                                    .background(Purple).padding(horizontal = 16.dp, vertical = 11.dp),
                                    color = Color.White, fontSize = 16.sp, lineHeight = 24.sp)
                            }
                        }
                    } else {
                        AssistantMessage(msg)
                    }
                    if (msg.phase != Phase.RUNNING) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (msg.text.isNotEmpty()) Action(Icons.Outlined.ContentCopy, "复制") {
                                clipboard.setText(AnnotatedString(msg.text))
                            }
                            if (!mine && msg.phase == Phase.DONE && msg.text.isNotBlank()) ShareTextAction(msg.text)
                            if (mine && canEdit) Action(Icons.Outlined.Edit, "编辑并新建分支") {
                                s.edit(msg); focus.requestFocus()
                            }
                            if (!mine && canEdit && index > 0) Action(Icons.Outlined.Refresh, "重新生成") {
                                if (s.draft == Draft()) { s.edit(entries[index - 1]); send() }
                                else s.notice("请先发送或清空草稿")
                            }
                        }
                    }
                }
            }
        }
        if (list.canScrollForward && !follow) {
            IconButton(onClick = { follow = true }, modifier = Modifier.align(Alignment.BottomCenter)
                .padding(10.dp).background(MaterialTheme.colorScheme.surfaceContainer, CircleShape)) {
                Icon(Icons.Outlined.ArrowDownward, "回到底部")
            }
        }
    }
    LaunchedEffect(follow) { if (follow && !list.isScrollInProgress) list.scrollToItem(entries.lastIndex, Int.MAX_VALUE / 4) }
}

@Composable
private fun Action(icon: ImageVector, label: String, onClick: () -> Unit) {
    IconButton(onClick, Modifier.size(36.dp)) {
        Icon(icon, label, Modifier.size(17.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun AssistantMessage(message: Entry) {
    val cs = MaterialTheme.colorScheme
    var expand by remember { mutableStateOf(false) }
    val live = message.phase == Phase.RUNNING
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Orb(25)
        Text(message.engine, Modifier.weight(1f, false), color = cs.onSurfaceVariant,
            fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 14.sp)
        if (live) CircularProgressIndicator(Modifier.size(15.dp), strokeWidth = 2.dp)
    }
    Spacer(Modifier.height(9.dp))
    if (message.activity.isNotEmpty()) {
        Surface(onClick = { expand = !expand }, shape = RoundedCornerShape(16.dp), color = cs.surfaceContainer) {
            Column(Modifier.fillMaxWidth().padding(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.Build, null, Modifier.size(17.dp), tint = cs.primary)
                    Text("工具记录 · ${message.activity.size} 步", Modifier.weight(1f).padding(start = 10.dp), fontSize = 14.sp)
                    Icon(if (expand) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore, "展开或收起")
                }
                if (expand) message.activity.forEachIndexed { i, step ->
                    Text("${i + 1}.  $step", Modifier.padding(top = 6.dp), color = cs.onSurfaceVariant, fontSize = 14.sp)
                }
            }
        }
        Spacer(Modifier.height(6.dp))
    }
    if (message.text.isNotBlank()) {
        if (live) Text(message.text, fontSize = 16.sp, lineHeight = 25.sp) else Markdown(message.text)
    } else if (live) Text("正在等待模型回复…", color = cs.onSurfaceVariant, fontSize = 14.sp)
    message.files.forEach { Spacer(Modifier.height(7.dp)); FileCard(it) }
    if (message.phase == Phase.DONE) message.actions.forEach {
        Spacer(Modifier.height(8.dp))
        LifeActionCard(it)
    }
    if (message.phase == Phase.STOPPED) Text("已停止生成", color = cs.onSurfaceVariant, fontSize = 14.sp)
    if (message.error.isNotBlank()) Text(message.error, color = cs.error, fontSize = 14.sp)
}
