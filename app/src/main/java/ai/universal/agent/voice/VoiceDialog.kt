package ai.universal.agent.voice

import ai.universal.agent.*
import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.VolumeOff
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.delay


@Composable
internal fun VoiceDialog(
    busy: Boolean,
    reply: String?,
    onSend: (String) -> Unit,
    onStop: () -> Unit,
    onClose: () -> Unit,
    source: Profile?,
    unavailable: (Profile) -> Unit,
    dictate: Boolean,
    capacity: Int = 64_000
) {
    val context = LocalContext.current.applicationContext
    val send by rememberUpdatedState(onSend)
    val latestReply by rememberUpdatedState(reply)
    var priorReply by remember { mutableStateOf<String?>(null) }
    var review by remember { mutableStateOf<String?>(null) }
    val session = remember(context, source, dictate) {
        VoiceSession(context, source, dictate, unavailable) {
            if (dictate) review = it else {
                priorReply = latestReply
                send(it)
            }
        }
    }
    val owner = LocalLifecycleOwner.current
    var permissionPending by remember { mutableStateOf(false) }
    DisposableEffect(session, owner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                permissionPending = false
                session.pause("应用已进入后台，语音已停止。")
            }
        }
        owner.lifecycle.addObserver(observer)
        session.setup()
        onDispose {
            owner.lifecycle.removeObserver(observer)
            session.close()
        }
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val canStart = permissionPending && owner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
        permissionPending = false
        if (granted && canStart) session.listen()
        else if (!granted) session.pause("未获得麦克风权限，请在系统设置中允许录音。")
    }
    val stage = session.state
    val inactive = stage == VoiceState.PAUSED || stage == VoiceState.READY
    val interrupt = stage == VoiceState.SPEAKING
    val waiting = stage == VoiceState.WAITING
    val listening = stage == VoiceState.LISTENING
    val active = stage == VoiceState.OPENING || stage == VoiceState.RECOGNIZING || listening
    var sawRunning by remember(waiting) { mutableStateOf(false) }
    LaunchedEffect(stage, busy, reply) {
        if (waiting && busy) {
            sawRunning = true
        } else if (waiting) {
            if (reply.isNullOrBlank() || (!sawRunning && reply == priorReply)) {
                delay(1300)
                session.pause("暂未收到回复，请返回对话查看详情。")
            } else session.answer(reply)
        } else if (active) {
            delay(when (stage) {
                VoiceState.OPENING -> 25_000L
                VoiceState.LISTENING -> source.limitSeconds * 1_000L + 5_000L
                else -> 130_000L
            })
            session.pause("识别超时，已停止。")
        }
    }
    fun start() {
        if (permissionPending) return
        if (session.hasPermission()) session.listen() else {
            permissionPending = true
            permission.launch(Manifest.permission.RECORD_AUDIO)
        }
    }
    fun end() {
        permissionPending = false
        session.pause()
        if (waiting && busy) onStop()
        onClose()
    }

    val colors = MaterialTheme.colorScheme
    val provider = source?.access
    val description = when {
        waiting || busy -> "正在等待聊天模型回复"
        interrupt -> "点按打断后，可以直接说话。"
        listening -> "已录音 ${session.seconds} 秒 · 最长 ${source.limitSeconds} 秒。停顿后自动识别。"
        stage == VoiceState.RECOGNIZING && source != null -> "正在向${provider?.company}提交本轮录音，取消后不会重试。"
        active -> if (stage == VoiceState.OPENING) "显示「我在听」后再说话" else "正在本机转写"
        else -> buildString {
            if (provider == null) append("在本机转文字，录音不会上传。")
            else {
                append("说完后将录音发给${provider.company}转文字，")
                append(if (provider.plan) "消耗套餐额度。" else "使用按量 API，语音单独计费。")
                if (provider.plan) append(provider.note)
                if (provider == Access.ARK_AGENT) append("录完后还需等待约一段录音的时长。")
            }
            append(if (dictate) "核对后插入输入框，不会自动发送。" else "识别文字会自动发送到当前对话。")
        }
    }
    Dialog(onDismissRequest = ::end, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(modifier = Modifier.padding(14.dp).widthIn(max = 460.dp).fillMaxWidth(),
            shape = RoundedCornerShape(30.dp)) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(if (dictate) "语音输入" else "语音对话", style = MaterialTheme.typography.titleMedium)
                        Text(source.speechLabel, style = MaterialTheme.typography.bodySmall,
                            color = colors.primary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                    IconButton(onClick = ::end) { Icon(Icons.Outlined.Close, "关闭语音") }
                }
                val current = review
                if (current != null) {
                    Spacer(Modifier.height(14.dp))
                    OutlinedTextField(current, { review = it }, Modifier.fillMaxWidth(),
                        label = { Text("核对识别文字") }, minLines = 3, maxLines = 7,
                        isError = current.length > capacity)
                    Text(if (current.length > capacity) "输入框只剩 $capacity 个字符，请缩短文字"
                        else "将追加到原草稿，发送前仍可编辑。", style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(vertical = 12.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        TextButton(onClick = { review = null; session.pause() }) { Text("重新录音") }
                        Button(onClick = { send(current) }, enabled = current.isNotBlank() && current.length <= capacity) {
                            Text("插入输入框")
                        }
                    }
                } else {
                    VoiceOrb(session.level)
                    Text(when {
                        inactive && dictate -> "准备听写"
                        busy -> VoiceState.WAITING.label
                        else -> stage.label
                    }, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(10.dp))
                    Text(description, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceVariant)
                    if (inactive && !dictate && session.audio && session.ttsAvailable == true) Text(
                        if (source == null) "系统离线朗读后自动继续聆听" else "每轮朗读后需手动开始下一轮",
                        style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                    if (session.caption.isNotBlank()) Text(session.caption, Modifier.padding(top = 14.dp),
                        maxLines = 5, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
                    Row(Modifier.fillMaxWidth().padding(vertical = 18.dp), horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically) {
                        if (!dictate) FilledTonalIconButton(onClick = ::end) {
                            Icon(Icons.Outlined.CallEnd, "结束语音聊天", tint = colors.error)
                        }
                        Button(enabled = !permissionPending, onClick = {
                            when {
                                waiting || busy -> { session.pause(); onStop() }
                                interrupt || inactive -> start()
                                listening -> session.finishListening()
                                else -> session.pause()
                            }
                        }) {
                            Text(when {
                                waiting || busy -> "停止生成"
                                interrupt -> "打断并说话"
                                listening -> "说完了"
                                active -> "取消识别"
                                source != null -> "开始录音并上传"
                                else -> "开始录音"
                            })
                        }
                        if (listening) {
                            TextButton({ session.pause("已取消录音。") }) { Text("取消录音") }
                        } else if (session.ttsAvailable == true) {
                            FilledTonalIconButton(onClick = session::toggleAudio) {
                                if (session.audio) Icon(Icons.AutoMirrored.Outlined.VolumeUp, "关闭朗读")
                                else Icon(Icons.AutoMirrored.Outlined.VolumeOff, "开启朗读")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun VoiceOrb(level: Float) {
    val volume by animateFloatAsState(level, label = "麦克风音量")
    Box(
        Modifier.size(160.dp).background(
            Brush.radialGradient(listOf(Color(0x88847EFF), Color.Transparent)), CircleShape
        ), contentAlignment = Alignment.Center
    ) {
        Canvas(Modifier.size(130.dp)) {
            drawCircle(
                Brush.radialGradient(
                    listOf(Color(0xFF9275FE), Color(0xFF7163FA), Color(0xFFB8B3FF)), center, size.width / 2
                )
            )
            for (i in -2..2) {
                val h = (7 + (2 - kotlin.math.abs(i)) * 6).dp.toPx() * (1 + volume * 0.8f)
                val x = center.x + i * 12.dp.toPx()
                drawLine(Color.White, Offset(x, center.y - h), Offset(x, center.y + h), 5.dp.toPx(), StrokeCap.Round)
            }
        }
    }
}
