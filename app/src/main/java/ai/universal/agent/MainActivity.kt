package ai.universal.agent

import ai.universal.agent.data.*
import ai.universal.agent.life.IncomingShareReview
import ai.universal.agent.life.AppChooser
import ai.universal.agent.life.DailyEditor
import ai.universal.agent.life.LocalCommand
import ai.universal.agent.life.parseSharedInput
import ai.universal.agent.device.LauncherPicker
import ai.universal.agent.models.ModelsScreen
import ai.universal.agent.voice.VoiceDialog
import ai.universal.agent.files.attachmentTypes
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.*
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.core.content.FileProvider
import androidx.core.view.WindowCompat
import androidx.activity.viewModels
import java.io.File
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val state: AgentState by viewModels()
    private fun handleShare(source: Intent) {
        if (source.action != Intent.ACTION_SEND && source.action != Intent.ACTION_SEND_MULTIPLE) return
        // Do not keep foreign extras on the activity or replay a share from Recents.
        setIntent(Intent(this, MainActivity::class.java).setAction(Intent.ACTION_MAIN))
        if (source.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return
        try {
            state.receiveShare(parseSharedInput(this, source))
        } catch (e: IllegalArgumentException) {
            state.notice(e.message ?: "无法接收分享")
        }
    }
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleShare(intent)
    }
    override fun onStop() {
        state.saveDraft()
        super.onStop()
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) handleShare(intent)
        enableEdgeToEdge()
        setContent {
            val dark = when (state.appearance) {
                Appearance.SYSTEM -> isSystemInDarkTheme()
                Appearance.LIGHT -> false
                Appearance.DARK -> true
            }
            val view = LocalView.current
            SideEffect {
                val bars = WindowCompat.getInsetsController(window, view)
                bars.isAppearanceLightStatusBars = !dark
                bars.isAppearanceLightNavigationBars = !dark
            }
            MaterialTheme(colorScheme = if (dark) Night else Day) {
                Surface(color = MaterialTheme.colorScheme.background) {
                    Box(Modifier.fillMaxSize().safeDrawingPadding().imePadding(), contentAlignment = Alignment.Center) {
                        if (state.ready) {
                            ApplicationUI(state)
                            state.devices.request?.let { pending ->
                                key(pending) {
                                    LauncherPicker(pending.candidates, pending.suggested,
                                        { state.devices.reject(pending) },
                                        { state.devices.open(pending, this@MainActivity, it) })
                                }
                            }
                        } else CircularProgressIndicator()
                    }
                }
            }
        }
    }
}

private val Day = lightColorScheme(
    primary = Color(0xFF6651DC), onPrimary = Color.White,
    secondary = Color(0xFF675E8C), primaryContainer = Color(0xFFEAE6FF),
    onPrimaryContainer = Color(0xFF413396), secondaryContainer = Color(0xFFEFECFF),
    background = Color(0xFFF8F8FF), surface = Color(0xFFFCFBFF),
    surfaceContainer = Color(0xFFF0F0FA), surfaceContainerLow = Color(0xFFF6F5FC),
    surfaceContainerHigh = Color(0xFFEFEDF9), surfaceVariant = Color(0xFFF0EEFA),
    outline = Color(0xFF88859F), outlineVariant = Color(0xFFDFDDF0),
    onSurface = Color(0xFF1E1E30), onBackground = Color(0xFF1E1E30), onSurfaceVariant = Color(0xFF65647D)
)
private val Night = darkColorScheme(
    primary = Color(0xFFBBAAFF), onPrimary = Color(0xFF322176),
    primaryContainer = Color(0xFF393058), onPrimaryContainer = Color(0xFFECE6FF),
    secondaryContainer = Color(0xFF322C4D), background = Color(0xFF15151F),
    surface = Color(0xFF1F1F2D), surfaceContainer = Color(0xFF292839),
    surfaceContainerLow = Color(0xFF242333), surfaceVariant = Color(0xFF313045),
    surfaceContainerHigh = Color(0xFF343148), outlineVariant = Color(0xFF45435B),
    onSurface = Color(0xFFF3F0FF), onBackground = Color(0xFFF3F0FF), onSurfaceVariant = Color(0xFFBEBAD3)
)

enum class Page { CHAT, MODELS, SETTINGS, TASKS }
private enum class Sheet { NONE, FILES, PICK, DICTATE, VOICE, SEND_CONSENT, VOICE_CONSENT, PLAN, VOICE_PLAN }

@Composable
private fun ApplicationUI(s: AgentState) {
    var page by rememberSaveable { mutableStateOf(Page.CHAT) }
    var parent by rememberSaveable { mutableStateOf(Page.CHAT) }
    var sheet by remember { mutableStateOf(Sheet.NONE) }
    var local by remember(s.current.id) { mutableStateOf<Pair<Draft, LocalCommand>?>(null) }
    val drawer = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val app = androidx.compose.ui.platform.LocalContext.current
    fun cameraUri(file: File) = FileProvider.getUriForFile(app, app.packageName + ".files", file)
    val camera = rememberLauncherForActivityResult(TakePicture()) { ok ->
        val file = s.camera
        s.camera = null
        if (file != null && ok) s.attach(cameraUri(file), file) else file?.delete()
    }
    val image = rememberLauncherForActivityResult(PickVisualMedia()) { uri -> uri?.let { s.attach(it) } }
    val file = rememberLauncherForActivityResult(OpenDocument()) { uri -> uri?.let { s.attach(it) } }
    fun models() { parent = page; page = Page.MODELS; sheet = Sheet.NONE }
    fun send() {
        if (s.busy || s.importing) return
        LocalCommand.parse(s.draft)?.let {
            if (it.error != null) s.notice(it.error) else local = s.draft to it
            return
        }
        when {
            s.model == null -> models()
            s.needsPlanCheck() -> sheet = Sheet.PLAN
            s.needsConsent() -> sheet = Sheet.SEND_CONSENT
            else -> s.send()
        }
    }
    fun back() { page = if (page == Page.MODELS) parent else Page.CHAT }
    BackHandler(page != Page.CHAT || drawer.isOpen) {
        if (drawer.isOpen) scope.launch { drawer.close() } else back()
    }
    when (page) {
        Page.CHAT -> ModalNavigationDrawer(
            drawerState = drawer,
            drawerContent = {
                Sidebar(s, onPage = {
                    scope.launch { drawer.close() }
                    page = it
                })
            }
        ) {
            Home(s,
                menu = { scope.launch { drawer.open() } },
                choose = { if (s.profiles.isEmpty()) models() else sheet = Sheet.PICK },
                add = { sheet = Sheet.FILES }, send = ::send,
                dictate = { if (s.speech.visible) sheet = Sheet.DICTATE },
                voice = {
                    when {
                        s.model == null -> models()
                        s.importing || s.draft != Draft() -> s.notice("请先发送或清空草稿")
                        s.needsPlanCheck() -> sheet = Sheet.VOICE_PLAN
                        s.needsConsent() -> sheet = Sheet.VOICE_CONSENT
                        else -> sheet = Sheet.VOICE
                    }
                })
        }
        Page.MODELS -> ModelsScreen(s.profiles, s.selectedId, ::back, s::select,
            { s.changeProfile(it) }, { s.changeProfile(it, true) }, s::addModels)
        Page.SETTINGS -> Settings(s, ::back, ::models)
        Page.TASKS -> Tasks(s, ::back)
    }
    val dismiss = { sheet = Sheet.NONE }
    val pending = s.pendingShare
    local?.let { (original, command) ->
        val completed = {
            if (s.draft == original) s.clearDraft()
            local = null
        }
        if (command.daily != null) DailyEditor(command.daily, done = completed) { local = null }
        else AppChooser(request = command.action, showDaily = command.showDaily, viewFileIn = command.viewFileIn,
            onHandoff = completed) { local = null }
    }
    if (pending != null) {
        if (page == Page.CHAT && sheet == Sheet.NONE && drawer.isClosed && !s.busy && !s.importing && local == null) {
            IncomingShareReview(s, pending)
        } else LaunchedEffect(pending) {
            s.notice("分享待处理，回到空闲的对话页即可查看。")
        }
    }
    when (sheet) {
        Sheet.NONE -> Unit
        Sheet.FILES -> AttachmentSheet(s.model, dismiss) { index ->
            dismiss()
            try {
                when (index) {
                    0 -> {
                        val dir = File(app.cacheDir, "camera").apply { mkdirs() }
                        val photo = File.createTempFile("photo-", ".jpg", dir)
                        s.camera = photo
                        camera.launch(cameraUri(photo))
                    }
                    1 -> image.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly))
                    2 -> file.launch(attachmentTypes(s.model))
                }
            } catch (_: Exception) {
                s.camera?.delete(); s.camera = null
                s.notice("系统未提供可用的应用")
            }
        }
        Sheet.PICK -> ModelPicker(s, dismiss, ::models)
        Sheet.PLAN, Sheet.VOICE_PLAN -> {
            val profile = remember(sheet) { s.model }
            val route = profile?.access
            if (profile == null || route == null) LaunchedEffect(Unit) { dismiss() }
            else Confirm("确认套餐使用范围", route.title + " · " + profile.model + "\n\n" +
                route.note + "\n\n" + route.usageNote + "\n本次打开应用期间，此配置只提示一次。",
                if (route.requiresClientApproval) "已获许可，继续" else "确认使用", dismiss) {
                val voice = sheet == Sheet.VOICE_PLAN
                dismiss()
                if (s.acknowledgePlan(profile)) {
                    if (!voice) send()
                    else sheet = if (s.needsConsent()) Sheet.VOICE_CONSENT else Sheet.VOICE
                }
            }
        }
        Sheet.DICTATE -> {
            val chat = remember { s.current.id }
            val route = remember { s.speech }
            if (chat != s.current.id || s.speech != route || !route.visible) {
                LaunchedEffect(Unit) { dismiss() }
            } else VoiceDialog(false, null, {
                s.type(s.draft.text + it)
                dismiss()
            }, {}, dismiss, source = route.source, unavailable = s::unavailable,
                dictate = true, capacity = 64_000 - s.draft.text.length)
        }
        Sheet.VOICE -> {
            val initial = remember { s.current.entries.lastOrNull()?.id }
            val recent = s.current.entries.lastOrNull()
            val route = remember { s.speech }
            if (!route.visible || route != s.speech) {
                LaunchedEffect(Unit) { dismiss() }
            } else VoiceDialog(s.busy, recent?.takeIf {
                it.id != initial && it.phase == Phase.DONE && it.role == "assistant" && !s.busy
            }?.text, {
                if (!s.importing && s.draft == Draft() && !s.busy) {
                    s.type(it)
                    if (LocalCommand.parse(s.draft) != null) {
                        dismiss()
                        send()
                    } else s.send()
                } else { dismiss(); s.notice("存在未发送的草稿，语音未发送") }
            }, s::stop, dismiss, source = route.source, unavailable = s::unavailable, dictate = false)
        }
        Sheet.SEND_CONSENT, Sheet.VOICE_CONSENT -> Confirm("将上下文发给新模型？",
            "继续后，当前提问和最近的对话文字将发送至 ${s.model?.serviceLabel} 的 ${s.model?.label}。" +
                (if (s.draft.sharedText.isNotBlank()) "本次包含来自其他应用的分享文字。" else "") +
                if (s.draft.files.isEmpty()) "本次不发送文件附件。" else
                    "本次还会发送 ${s.draft.files.size} 个附件，包括「${s.draft.files.first().name}」。", "继续", dismiss) {
            if (sheet == Sheet.VOICE_CONSENT) sheet = Sheet.VOICE else { dismiss(); s.send() }
        }
    }
}
