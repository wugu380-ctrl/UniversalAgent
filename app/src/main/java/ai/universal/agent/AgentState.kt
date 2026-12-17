package ai.universal.agent

import ai.universal.agent.voice.speechRoute
import ai.universal.agent.voice.speechReady

import ai.universal.agent.data.*
import ai.universal.agent.device.DeviceController
import ai.universal.agent.memory.PersonalMemory
import ai.universal.agent.files.FileStore
import ai.universal.agent.life.SharedInput
import ai.universal.agent.life.combineShare
import ai.universal.agent.life.importBatch
import ai.universal.agent.net.ModelError
import ai.universal.agent.net.Gateway
import ai.universal.agent.runtime.*
import android.app.Application
import android.net.Uri
import android.widget.Toast
import androidx.compose.runtime.*
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.*
import java.io.File
import java.security.MessageDigest
import org.json.JSONObject

enum class Appearance(val title: String) { SYSTEM("跟随系统"), LIGHT("浅色"), DARK("深色") }
data class Draft(val text: String = "", val files: List<Attachment> = emptyList(), val forkAt: Int? = null,
                 val sharedText: String = "") {
    val hasContent get() = text.isNotBlank() || files.isNotEmpty() || sharedText.isNotBlank()
    fun encode(): String = Entry("user", text, files, sharedText = sharedText).encode().put("forkAt", forkAt).toString()
    companion object {
        fun decode(raw: String): Draft {
            val json = JSONObject(raw)
            val entry = Entry.decode(json)
            return Draft(entry.text, entry.files, json.optInt("forkAt", -1).takeIf { it >= 0 }, entry.sharedText)
        }
    }
}

class AgentState(private val app: Application) : AndroidViewModel(app) {
    private val prefs = app.getSharedPreferences("settings", 0)
    private val vault = ProfileVault(app)
    val memory = PersonalMemory(app)
    internal val devices = DeviceController(app, ::stop)
    private val db = History(app)
    private val runtime = Agent(LocalTools { name, text -> FileStore.generate(app, name, text) },
        discover = { ai.universal.agent.life.LifeCapabilities.discover(app) }) {
        FileStore.input(app, it)
    }
    var ready by mutableStateOf(false)
    var vaultError by mutableStateOf(false)
    var storageError by mutableStateOf(false)
    var profiles by mutableStateOf(emptyList<Profile>())
        private set
    var selectedId by mutableStateOf(prefs.getString("profile", null))
        private set
    val model get() = profiles.find { it.id == selectedId }
    private var voiceId by mutableStateOf(prefs.getString("voiceAccount", null))
    internal var offlineSpeech by mutableStateOf(prefs.getBoolean("offlineSpeech", false))
        private set
    internal val followsChat get() = !offlineSpeech && voiceId == null
    private var rejectedSpeech by mutableStateOf(emptySet<String>())
    internal val speech by derivedStateOf { speechRoute(model, profiles, voiceId, offlineSpeech, rejectedSpeech) }
    internal val speechProfiles by derivedStateOf { profiles.filter { it.id !in rejectedSpeech && it.speechReady } }
    internal fun unavailable(profile: Profile) {
        if (profiles.none { it == profile }) return
        rejectedSpeech = rejectedSpeech + profile.id
        notice("此配置的语音接口不可用，入口已隐藏。核对权限后重新保存配置即可再试。")
    }
    internal fun selectSpeech(profile: Profile?, offline: Boolean = false) {
        if (profile != null && (profiles.none { it == profile } || !profile.speechReady)) {
            notice("语音配置已变化，请重新选择。")
            return
        }
        voiceId = profile?.id
        offlineSpeech = offline
        prefs.edit().putString("voiceAccount", voiceId).putBoolean("offlineSpeech", offline).apply()
    }
    private val planChecks = PlanChecks()
    fun needsPlanCheck() = planChecks.required(model)
    fun acknowledgePlan(profile: Profile) = planChecks.accept(profile, model)
    var appearance by mutableStateOf(Appearance.entries.getOrElse(prefs.getInt("appearance", 0)) { Appearance.SYSTEM })
        private set
    var chats by mutableStateOf(emptyList<Chat>())
        private set
    var current by mutableStateOf(Chat())
        private set
    private val drafts = mutableStateMapOf<String, Draft>()
    private val pending = app.getSharedPreferences("drafts", 0)
    private var saveJob: Job? = null
    private var newChat = Chat()
    var draft: Draft
        get() = drafts[current.id] ?: Draft()
        private set(value) {
            val previous = draft
            if (value == Draft()) drafts.remove(current.id) else drafts[current.id] = value
            saveJob?.cancel()
            if (previous.files != value.files || value == Draft()) saveDraft()
            else saveJob = viewModelScope.launch { delay(350); saveDraft() }
        }
    fun saveDraft() {
        if (!ready) return
        val editor = pending.edit()
        if (draft == Draft()) editor.remove(current.id)
        else editor.putString(current.id, draft.encode())
        editor.apply()
    }
    var importing by mutableStateOf(false)
        private set
    internal var pendingShare by mutableStateOf<SharedInput?>(null)
        private set
    internal val canSeparateShare get() = current.id != newChat.id && drafts[newChat.id] == null
    var busy by mutableStateOf(false)
        private set
    private var job: Job? = null
    var camera: File?
        get() = prefs.getString("pendingPhoto", null)?.takeIf { it.matches(Regex("photo-[0-9]+[.]jpg")) }
            ?.let { File(app.cacheDir, "camera/$it") }
        set(value) { prefs.edit().putString("pendingPhoto", value?.name).apply() }

    init {
        viewModelScope.launch {
            val models = withContext(Dispatchers.IO) { runCatching { vault.read() } }
            vaultError = models.isFailure
            profiles = models.getOrDefault(emptyList())
            val old = withContext(Dispatchers.IO) { runCatching { db.load() } }
            storageError = old.isFailure
            chats = old.getOrDefault(emptyList())
            val lastId = prefs.getString("last", null)
            val newId = prefs.getString("newChat", null)
            if (newId != null && chats.none { it.id == newId }) newChat = Chat(newId)
            prefs.edit().putString("newChat", newChat.id).apply()
            (chats + newChat).forEach { chat ->
                pending.getString(chat.id, null)?.let { raw ->
                    runCatching { Draft.decode(raw) }.getOrNull()?.let { drafts[chat.id] = it }
                }
            }
            current = chats.find { it.id == lastId } ?: newChat
            ready = true
        }
    }

    fun notice(text: String) = Toast.makeText(app, text, Toast.LENGTH_SHORT).show()
    fun theme(mode: Appearance) {
        appearance = mode
        prefs.edit().putInt("appearance", mode.ordinal).apply()
    }
    fun select(profile: Profile?) {
        selectedId = profile?.id
        prefs.edit().putString("profile", selectedId).apply()
    }
    fun changeProfile(profile: Profile, delete: Boolean = false): Boolean {
        if (vaultError) { notice("请先在设置中处理无法解密的模型配置"); return false }
        val next = profiles.filterNot { it.id == profile.id }.let { if (delete) it else it + profile }
        return try {
            vault.write(next)
            planChecks.invalidate(profile.id)
            rejectedSpeech = rejectedSpeech - profile.id
            if (voiceId == profile.id) selectSpeech(null)
            profiles = next
            if (!delete) select(profile) else if (selectedId == profile.id) select(null)
            true
        } catch (_: Exception) { notice("模型配置未保存，请检查系统密钥库和存储空间"); false }
    }
    fun addModels(imports: List<Profile>): Boolean {
        if (vaultError || imports.isEmpty()) return false
        val additions = profiles.newModels(imports)
        if (additions.isEmpty()) { notice("这些模型已在列表中"); return false }
        return try {
            val next = profiles + additions
            vault.write(next)
            profiles = next
            if (next.none { it.id == selectedId }) select(additions.first())
            notice("已添加 ${additions.size} 个模型")
            true
        } catch (_: Exception) { notice("保存失败，请检查系统密钥库和存储空间"); false }
    }
    fun resetVault() {
        runCatching { vault.reset() }.onSuccess {
            planChecks.clear()
            rejectedSpeech = emptySet()
            selectSpeech(null)
            select(null); profiles = emptyList(); vaultError = false
        }.onFailure { notice("重置失败，请检查存储空间") }
    }
    fun navigate(chat: Chat = newChat) {
        if (busy || importing) { notice("请先停止或等待当前任务完成"); return }
        saveDraft()
        current = chat
        prefs.edit().putString("last", chat.id).apply()
    }
    fun delete(chat: Chat) {
        if (busy || importing) { notice("请先等待当前任务结束"); return }
        importing = true
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) { db.delete(chat.id) }
                val removed = drafts.remove(chat.id)
                pending.edit().remove(chat.id).apply()
                chats = chats.filterNot { it.id == chat.id }
                if (current.id == chat.id) {
                    current = newChat
                    prefs.edit().putString("last", current.id).apply()
                }
                release(chat.entries.flatMap { it.files } + removed?.files.orEmpty())
            } catch (_: Exception) { notice("删除失败，请重试") }
            finally { importing = false }
        }
    }
    private fun release(files: List<Attachment>) {
        val keep = (chats.flatMap { it.entries }.flatMap { it.files } + drafts.values.flatMap { it.files })
            .map { it.id }.toSet()
        viewModelScope.launch(Dispatchers.IO) {
            files.filterNot { it.id in keep }.forEach { runCatching { FileStore.delete(app, it) } }
        }
    }
    fun type(text: String) {
        if (text.length <= 64_000) draft = draft.copy(text = text) else notice("单条消息最多 64000 个字符")
    }
    fun remove(file: Attachment) {
        draft = draft.copy(files = draft.files - file)
        release(listOf(file))
    }
    fun edit(prompt: Entry) {
        if (busy || importing) return
        if (draft != Draft()) { notice("请先发送或清空当前草稿"); return }
        draft = Draft(prompt.text, prompt.files, current.entries.indexOf(prompt), prompt.sharedText)
    }
    fun clearDraft() {
        val old = draft
        draft = Draft()
        release(old.files)
    }
    internal fun receiveShare(input: SharedInput) {
        if (pendingShare == null) pendingShare = input
        else notice("还有一份分享待处理，本次未加入。请稍后重新分享。")
    }
    internal fun dismissShare() { pendingShare = null }
    internal fun changeSharedText(text: String) {
        if (text.length <= 64_000) draft = draft.copy(sharedText = text)
    }
    internal fun importShare(input: SharedInput, text: String, separate: Boolean) {
        if (pendingShare !== input || busy || importing || !ready) return
        if (separate && !canSeparateShare) { notice("新对话中已有草稿"); return }
        val original = current.id
        val target = if (separate) Draft() else draft
        try { target.combineShare(text, input.uris.size) }
        catch (e: IllegalArgumentException) { notice(e.message ?: "请检查附件和文字长度"); return }
        pendingShare = null
        importing = true
        viewModelScope.launch {
            try {
                importBatch(input.uris, { uri -> FileStore.importFile(app, uri) }, { FileStore.delete(app, it) }) { files ->
                    check(current.id == original && (!separate || canSeparateShare))
                    // Text the user typed during a slow copy belongs to their original draft.
                    val latest = if (separate) Draft() else draft
                    val combined = latest.combineShare(text, files.size).copy(files = latest.files + files)
                    if (separate) {
                        saveDraft()
                        current = newChat
                        prefs.edit().putString("last", newChat.id).apply()
                    }
                    draft = combined
                    saveDraft()
                }
                notice("已加入草稿，尚未发送")
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { notice("分享未导入，原草稿已保留。请检查文件格式、大小或读取权限。") }
            finally { importing = false }
        }
    }
    fun attach(uri: Uri, photo: File? = null) {
        if (importing || draft.files.size >= 3) {
            photo?.delete(); notice("每条消息最多添加 3 个附件"); return
        }
        if (photo == null && uri.authority?.substringAfterLast('@') == app.packageName + ".files") {
            notice("请从系统相册或文件选择器添加"); return
        }
        importing = true
        viewModelScope.launch {
            try {
                val file = withContext(Dispatchers.IO) { FileStore.importFile(app, uri) }
                draft = draft.copy(files = draft.files + file)
            } catch (e: Exception) {
                notice(if ((e is IllegalArgumentException || e is IllegalStateException) &&
                    e.message?.firstOrNull()?.code in 0x4E00..0x9FFF) e.message!! else "无法读取该附件，请检查文件格式或访问权限")
            } finally {
                photo?.delete()
                importing = false
            }
        }
    }

    // Changes to a model or endpoint trigger fresh consent before transmitting an existing conversation.
    private fun destination(profile: Profile) = MessageDigest.getInstance("SHA-256")
        .digest("${profile.id}|${profile.baseUrl}|${profile.model}".toByteArray())
        .joinToString("") { "%02x".format(it) }

    fun needsConsent(): Boolean {
        val profile = model ?: return false
        return current.changesDestination(draft.forkAt, destination(profile))
    }

    fun stop() {
        job?.cancel()
        devices.finish()
    }
    private fun show(chat: Chat) {
        current = chat
        chats = listOf(chat) + chats.filterNot { it.id == chat.id }
    }
    private fun update(entry: Entry) = show(current.copy(entries = current.entries.dropLast(1) + entry))

    fun send() {
        val profile = model ?: return
        val d = draft
        if (busy || importing || !d.hasContent) return
        if (needsPlanCheck()) { notice("请先确认此配置的套餐使用范围"); return }
        if (storageError) { notice("历史数据库不可用，请重启后再试"); return }
        // Recheck imported and legacy configurations before consuming the draft or starting device tools.
        try { Gateway.validate(profile) } catch (error: IllegalArgumentException) {
            notice(error.message ?: "请核对模型配置")
            return
        }
        if (!profile.vision && d.files.any { it.mime.startsWith("image/") }) {
            notice("请先在模型设置中启用图片支持"); return
        }
        if (!profile.pdf && d.files.any { it.mime == "application/pdf" }) {
            notice(if (profile.access == Access.DEEPSEEK) "DeepSeek 暂不支持直接发送 PDF，可改用文本或 DOCX"
                else "请先在模型设置中启用 PDF 支持"); return
        }
        val old = current
        val source = d.forkAt?.let { Chat(entries = old.entries.take(it)) } ?: old
        val question = Entry("user", d.text.trim(), d.files, sharedText = d.sharedText)
        val device = if (d.text.isBlank()) null else devices.begin(profile)
        var answer = Entry("assistant", "", phase = Phase.RUNNING, engine = profile.label,
            destination = destination(profile))
        val new = source.copy(entries = source.entries + question + answer)
        busy = true
        saveJob?.cancel()
        drafts.remove(old.id)
        pending.edit().remove(old.id).apply()
        show(new)
        val buffer = StringBuffer()
        job = viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) {
            var saved = false
            try {
                withContext(NonCancellable) {
                    withContext(Dispatchers.IO) { db.save(new, if (d.forkAt == null) source.entries.size else 0) }
                    saved = true
                }
                if (newChat.id == new.id) newChat = Chat()
                prefs.edit().putString("last", current.id).putString("newChat", newChat.id).apply()
                ensureActive()
                val live = launch {
                    while (isActive) {
                        delay(65)
                        if (buffer.length != answer.text.length) {
                            answer = answer.copy(text = buffer.toString())
                            update(answer)
                        }
                    }
                }
                val text = try {
                    withContext(Dispatchers.IO) {
                        runtime.answer(profile, source.entries, question,
                            personalContext = memory.contextFor(profile), device = device, publish = { result ->
                            withContext(NonCancellable + Dispatchers.Main.immediate) {
                                devices.recorded()
                                answer = answer.copy(activity = answer.activity + result.description,
                                    files = answer.files + listOfNotNull(result.artifact),
                                    actions = answer.actions + listOfNotNull(result.action))
                                update(answer)
                                val snapshot = current
                                withContext(Dispatchers.IO) { db.save(snapshot, snapshot.entries.lastIndex) }
                            }
                        }, delta = { buffer.append(it) })
                    }
                } finally { live.cancel() }
                answer = answer.copy(text = text, phase = Phase.DONE)
            } catch (_: TimeoutCancellationException) {
                answer = answer.copy(text = buffer.toString(), phase = Phase.FAILED, error = "任务超过 10 分钟，已停止")
            } catch (_: CancellationException) {
                answer = answer.copy(text = buffer.toString(), phase = Phase.STOPPED)
            } catch (e: Exception) {
                answer = answer.copy(text = buffer.toString(), phase = Phase.FAILED, error = when (e) {
                    is ModelError -> e.message
                    is IllegalArgumentException -> e.message?.takeIf { it.firstOrNull()?.code in 0x4E00..0x9FFF }
                    else -> null
                } ?: "无法完成请求，请检查附件、存储空间与网络")
            } finally {
                withContext(NonCancellable) {
                    devices.finish()
                    devices.unrecordedDispatch?.let {
                        answer = answer.copy(activity = answer.activity + it)
                        devices.recorded()
                    }
                    if (saved) {
                        update(answer)
                        val snapshot = current
                        runCatching { withContext(Dispatchers.IO) { db.save(snapshot, snapshot.entries.lastIndex) } }
                            .onFailure { notice("回复尚未保存，请检查剩余存储空间") }
                    } else {
                        chats = chats.filterNot { it.id == new.id }
                        if (old.entries.isEmpty()) current = old else show(old)
                        draft = d
                        notice("无法保存消息，未发送请求")
                    }
                    busy = false
                }
            }
        }
    }
}
