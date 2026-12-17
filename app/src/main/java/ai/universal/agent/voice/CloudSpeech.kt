package ai.universal.agent.voice

import ai.universal.agent.Access
import ai.universal.agent.Profile
import ai.universal.agent.access
import ai.universal.agent.net.Gateway
import ai.universal.agent.net.ModelError
import kotlinx.coroutines.*
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.TimeUnit

internal class SpeechFailure(message: String, val unavailable: Boolean = false) : IOException(message)

internal object CloudSpeech {
    private const val MAX_RESPONSE = 512L * 1024L
    private val client = OkHttpClient.Builder()
        .followRedirects(false).followSslRedirects(false).retryOnConnectionFailure(false)
        .connectTimeout(15, TimeUnit.SECONDS).writeTimeout(40, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS).build()

    internal fun request(profile: Profile, wav: ByteArray): Request {
        require(profile.speechReady && wav.size in 46..(44 + profile.limitSeconds * HZ * 2))
        return when (profile.access) {
            Access.DEEPSEEK, Access.GLM, Access.TOKENHUB, Access.MINIMAX, Access.MINIMAX_PLAN ->
                DirectSpeech.request(profile, wav)
            Access.BAILIAN, Access.QWEN, Access.BAILIAN_PLAN, Access.QWEN_PLAN, Access.MIMO ->
                AudioChatSpeech.request(profile, wav)
            else -> error("未适配此语音服务")
        }
    }

    suspend fun transcribe(profile: Profile, wav: ByteArray): String = withContext(Dispatchers.IO) {
        val request = try {
            request(profile, wav)
        } catch (_: Exception) {
            throw SpeechFailure("此语音配置不可用，请核对密钥与服务入口。")
        }
        execute(request, requireNotNull(profile.access), profile.timeout)
    }

    // The production URL only comes from a provider adapter. Tests inject a loopback endpoint.
    internal suspend fun execute(request: Request, access: Access, timeout: Int): String = coroutineScope {
        val call = client.newCall(request)
        call.timeout().timeout(timeout.coerceIn(5, 120).toLong(), TimeUnit.SECONDS)
        val watcher = launch(Dispatchers.Unconfined, start = CoroutineStart.UNDISPATCHED) {
            try { awaitCancellation() } finally { call.cancel() }
        }
        try {
            currentCoroutineContext().ensureActive()
            call.execute().use { response ->
                if (!response.isSuccessful) {
                    if (response.code in 300..399) throw SpeechFailure("语音接口要求跳转，已停止上传。")
                    val errorBody = response.peekBody(16384).string()
                    if (speechRejected(response.code, errorBody)) {
                        throw SpeechFailure("当前配置的语音服务不可用，请核对权限、密钥或套餐。", unavailable = true)
                    }
                    throw Gateway.httpError(response.code, errorBody)
                }
                val bytes = response.peekBody(MAX_RESPONSE + 1).bytes()
                if (bytes.size > MAX_RESPONSE) throw SpeechFailure("语音服务返回内容过大，请缩短录音。")
                val payload = bytes.toString(Charsets.UTF_8)
                val result = when (access) {
                    Access.DEEPSEEK, Access.GLM, Access.TOKENHUB, Access.MINIMAX, Access.MINIMAX_PLAN ->
                        DirectSpeech.parse(access, payload)
                    else -> AudioChatSpeech.parse(access, payload)
                }
                speechText(result)
            }
        } catch (e: Exception) {
            currentCoroutineContext().ensureActive()
            throw when (e) {
                is CancellationException, is SpeechFailure -> e
                is ModelError -> SpeechFailure("语音识别 · " + e.message)
                is IOException -> SpeechFailure("语音服务连接中断或超时。没有自动重试，可切换到本机离线。")
                else -> SpeechFailure("未取得有效的转写文字，请核对服务权限或换用本机离线。")
            }
        } finally {
            watcher.cancel()
        }
    }
}
