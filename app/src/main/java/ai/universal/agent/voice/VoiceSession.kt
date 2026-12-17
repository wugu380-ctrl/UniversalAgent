package ai.universal.agent.voice

import ai.universal.agent.Profile
import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.compose.runtime.*
import kotlinx.coroutines.*
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

internal enum class VoiceState(val label: String) {
    READY("开始语音聊天"), OPENING("正在准备麦克风…"), LISTENING("我在听"),
    RECOGNIZING("正在识别…"), WAITING("等待回复…"), SPEAKING("正在朗读"), PAUSED("继续语音聊天")
}

/** One live turn owns the microphone. Only its final text can cross into the composer. */
internal class VoiceSession(
    private val context: Context, private val source: Profile?, private val dictate: Boolean,
    private val unavailable: (Profile) -> Unit,
    private val send: (String) -> Unit
) {
    var state by mutableStateOf(VoiceState.READY)
        private set
    var level by mutableFloatStateOf(0f)
        private set
    var seconds by mutableIntStateOf(0)
        private set
    var caption by mutableStateOf("")
        private set
    var ttsAvailable by mutableStateOf<Boolean?>(null)
        private set
    var audio by mutableStateOf(true)
        private set

    private val main = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var capture: Job? = null
    private var finish = AtomicBoolean()
    private var tts: TextToSpeech? = null
    private var utterance = 0L
    private var closed = false

    fun setup() {
        if (dictate) return
        tts = runCatching {
            TextToSpeech(context) { result ->
                main.post {
                    if (closed) return@post
                    ttsAvailable = result == TextToSpeech.SUCCESS && runCatching {
                        tts?.voices.orEmpty().any { !it.isNetworkConnectionRequired && it.locale.language == "zh" }
                    }.getOrDefault(false)
                    if (ttsAvailable == false) audio = false
                }
            }
        }.getOrNull()
        if (tts == null) {
            ttsAvailable = false
            audio = false
        }
    }

    fun hasPermission() = context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) ==
        PackageManager.PERMISSION_GRANTED

    fun listen() {
        if (closed) return
        val previous = capture
        pause()
        if (!hasPermission()) return pause("需要麦克风权限。请在系统设置中允许录音。")
        state = VoiceState.OPENING
        seconds = 0
        val id = utterance
        val ending = AtomicBoolean()
        finish = ending
        capture = scope.launch {
            previous?.join()
            if (closed || id != utterance) return@launch
            val text = try {
                recognizeSpeech(context, source, dictate, ending) { event ->
                    if (id == utterance && !closed) {
                        if (event == null) {
                            level = 0f
                            state = VoiceState.RECOGNIZING
                        } else {
                            state = VoiceState.LISTENING
                            level = event.level
                            seconds = event.seconds
                            caption = event.text
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: SpeechFailure) {
                if (id == utterance && !closed && e.unavailable && source != null) unavailable(source)
                return@launch pause(e.message ?: "未取得转写结果。")
            } catch (_: LinkageError) {
                return@launch pause("本机语音组件无法加载，请检查安装包或选择云端识别。")
            } catch (_: Exception) {
                return@launch pause("无法识别语音，请检查麦克风是否被占用，或切换识别方式。")
            }
            ensureActive()
            if (id != utterance || closed) return@launch
            if (text.isBlank()) return@launch pause("没有听清，请检查麦克风或再说一次。")
            caption = text
            state = if (dictate) VoiceState.PAUSED else VoiceState.WAITING
            send(text)
        }
    }

    fun finishListening() {
        if (state == VoiceState.LISTENING) finish.set(true)
    }

    fun toggleAudio() {
        audio = !audio
        if (!audio && state == VoiceState.SPEAKING) pause(caption)
    }

    fun answer(text: String) {
        if (closed || state != VoiceState.WAITING) return
        val engine = tts
        if (!audio || ttsAvailable != true || engine == null) return pause(text)
        caption = text
        state = VoiceState.SPEAKING
        val id = ++utterance
        fun fail() = pause("系统无法朗读本次回复，请查看文字对话。")
        val chunks = text.chunked(TextToSpeech.getMaxSpeechInputLength() - 1)
        try {
            val language = if (text.any { it in '一'..'鿿' }) Locale.SIMPLIFIED_CHINESE else Locale.getDefault()
            val voice = engine.voices.orEmpty().filter { !it.isNetworkConnectionRequired && it.locale.language == language.language }
                .maxByOrNull { if (it.locale.country == language.country) 1 else 0 } ?: return fail()
            if (engine.setVoice(voice) != TextToSpeech.SUCCESS) return fail()
            engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) = Unit
                override fun onDone(utteranceId: String?) {
                    if (utteranceId == "$id-${chunks.lastIndex}") {
                        main.postDelayed({ if (utterance == id) {
                            if (source == null) listen() else pause(caption)
                        } }, 300)
                    }
                }
                @Deprecated("Called by older engines")
                override fun onError(utteranceId: String?) {
                    if (utteranceId?.startsWith("$id-") == true) main.post { if (utterance == id) fail() }
                }
                override fun onStop(utteranceId: String?, interrupted: Boolean) {
                    if (utteranceId?.startsWith("$id-") == true) main.post { if (utterance == id) pause(caption) }
                }
            })
            chunks.forEachIndexed { index, chunk ->
                if (engine.speak(chunk, TextToSpeech.QUEUE_ADD, null, "$id-$index") != TextToSpeech.SUCCESS) {
                    return fail()
                }
            }
        } catch (_: RuntimeException) {
            fail()
        }
    }

    fun pause(message: String = "") {
        utterance++
        capture?.cancel()
        if (state == VoiceState.SPEAKING) tts?.stop()
        state = VoiceState.PAUSED
        level = 0f
        caption = message
    }

    fun close() {
        closed = true
        pause()
        main.removeCallbacksAndMessages(null)
        scope.cancel()
        tts?.shutdown()
        tts = null
    }
}
