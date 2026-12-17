package ai.universal.agent.voice

import ai.universal.agent.Access
import ai.universal.agent.Profile
import ai.universal.agent.access
import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import java.util.concurrent.atomic.AtomicBoolean

private fun frames(context: Context) = flow {
    if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED)
        throw SpeechFailure("需要麦克风权限。请在系统设置中允许录音。")
    val min = AudioRecord.getMinBufferSize(HZ, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
    if (min <= 0) throw SpeechFailure("设备不支持当前录音格式。")
    val recorder = AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, HZ,
        AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(min * 2, HZ))
    try {
        if (recorder.state != AudioRecord.STATE_INITIALIZED) throw SpeechFailure("麦克风初始化失败。")
        recorder.startRecording()
        if (recorder.recordingState != AudioRecord.RECORDSTATE_RECORDING)
            throw SpeechFailure("麦克风被占用，请关闭其他录音应用后重试。")
        var missing = 0
        while (true) {
            currentCoroutineContext().ensureActive()
            val samples = ShortArray(FRAME)
            val n = recorder.read(samples, 0, samples.size, AudioRecord.READ_NON_BLOCKING)
            when {
                n < 0 || missing > 240 -> throw SpeechFailure("未收到麦克风数据，请检查录音权限或蓝牙设备。")
                n == 0 -> { missing++; delay(10) }
                else -> {
                    missing = 0
                    emit(if (n == FRAME) samples else samples.copyOf(n))
                }
            }
        }
    } finally {
        runCatching { recorder.stop() }
        recorder.release()
    }
}.buffer(64).flowOn(Dispatchers.IO)

internal data class MicUpdate(val level: Float, val seconds: Int, val text: String)

/** The microphone is released before either final decoding or a cloud request. No audio files. */
internal suspend fun recognizeSpeech(
    context: Context, source: Profile?, dictate: Boolean, finish: AtomicBoolean,
    update: (MicUpdate?) -> Unit
): String = withContext(Dispatchers.Default) {
    val limit = source.limitSeconds * HZ
    val pcm = if (source == null) null else ShortArray(limit)
    val gate = SpeechGate(if (dictate) 1900 else 1400)
    val local = if (source == null) LocalAsr(context.assets, dictate) else null
    try {
        var shown = -HZ
        currentCoroutineContext().ensureActive()
        frames(context).takeWhile { input ->
            currentCoroutineContext().ensureActive()
            val chunk = if (input.size <= limit - gate.count) input else input.copyOf(limit - gate.count)
            if (pcm != null) chunk.copyInto(pcm, gate.count)
            gate.accept(chunk)
            local?.accept(chunk)
            if (gate.count - shown >= HZ / 12) {
                shown = gate.count
                val event = MicUpdate(gate.level, shown / HZ, local?.partial().orEmpty())
                withContext(Dispatchers.Main.immediate) { update(event) }
            }
            !finish.get() && gate.count < limit &&
                (if (local != null) !local.ended() else !gate.ended && !gate.timedOut)
        }.collect()
        currentCoroutineContext().ensureActive()
        withContext(Dispatchers.Main.immediate) { update(null) }
        if (local != null) return@withContext local.finish()
        if (!gate.heard || pcm == null || source == null) return@withContext ""
        currentCoroutineContext().ensureActive()
        if (source.access == Access.ARK_AGENT) {
            if (!source.speechReady) throw SpeechFailure("请检查火山 Agent Plan 配置。")
            return@withContext speechText(ArkVoice.transcribe(source, pcm, gate.count))
        }
        val wav = wav16(pcm, gate.count)
        try { CloudSpeech.transcribe(source, wav) } finally { wav.fill(0) }
    } finally {
        local?.close()
        pcm?.fill(0)
    }
}
