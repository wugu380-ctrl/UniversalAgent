package ai.universal.agent.voice

import ai.universal.agent.Access
import ai.universal.agent.Profile
import ai.universal.agent.access
import ai.universal.agent.net.decodeObject
import kotlinx.coroutines.*
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import okio.ByteString.Companion.toByteString
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.UUID
import java.util.concurrent.TimeUnit
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

/** Agent Plan has its own speech host and /plan/ path. Never substitute a metered URL. */
internal object ArkVoice {
    private const val URL = "wss://openspeech.bytedance.com/api/v3/plan/sauc/bigmodel_async"
    private const val RESOURCE = "volc.seedasr.sauc.duration"
    private const val SAMPLES = HZ / 5
    private const val MAX_FRAME = 256 * 1024
    private const val INVALID = "方舟语音返回格式异常，未采用本次结果。"
    private const val INTERRUPTED = "方舟语音连接中断，未重试。"
    private val client = OkHttpClient.Builder()
        .followRedirects(false).followSslRedirects(false).retryOnConnectionFailure(false)
        .connectTimeout(12, TimeUnit.SECONDS).writeTimeout(15, TimeUnit.SECONDS).build()

    suspend fun transcribe(profile: Profile, pcm: ShortArray, count: Int): String =
        withContext(Dispatchers.IO) { exchange(profile, pcm, count, client) }

    // Tests provide an in-memory transport. No caller supplies an endpoint or request headers.
    internal suspend fun exchange(
        profile: Profile, pcm: ShortArray, count: Int, sockets: WebSocket.Factory
    ): String {
        if (profile.access != Access.ARK_AGENT || !profile.speechReady)
            throw SpeechFailure("请使用方舟 Agent Plan 专属配置和密钥。")
        if (count !in 1..minOf(pcm.size, HZ * 60))
            throw SpeechFailure("方舟语音每次最多录制 60 秒。")
        currentCoroutineContext().ensureActive()
        try {
            val id = UUID.randomUUID().toString()
            val request = Request.Builder().url(URL)
                .header("X-Api-Key", profile.apiKey)
                .header("X-Api-Resource-Id", RESOURCE)
                .header("X-Api-Request-Id", id)
                .header("X-Api-Connect-Id", id)
                .header("X-Api-Sequence", "-1").build()
            val timeout = profile.timeout.coerceIn(5, 60) * 1000L + count * 1000L / HZ
            return withTimeoutOrNull(timeout) {
                val listener = Session()
                val socket = sockets.newWebSocket(request, listener)
                var success = false
                try {
                    // Wait for the server to accept the config before transmitting any audio.
                    withTimeoutOrNull(15_000) { listener.accepted.await() }
                        ?: throw SpeechFailure("方舟语音未确认连接，请检查网络及套餐权限。")
                    var sequence = 2
                    for (offset in 0 until count step SAMPLES) {
                        currentCoroutineContext().ensureActive()
                        if (listener.result.isCompleted) return@withTimeoutOrNull listener.result.await()
                        val length = minOf(SAMPLES, count - offset)
                        val last = offset + length == count
                        val raw = ByteBuffer.allocate(length * 2).order(ByteOrder.LITTLE_ENDIAN)
                        raw.asShortBuffer().put(pcm, offset, length)
                        val packet = if (last) packet(0x23, -sequence, raw.array())
                            else packet(0x21, sequence, raw.array())
                        sequence++
                        listener.finalQueued = last
                        if (!socket.send(packet)) throw SpeechFailure(INTERRUPTED)
                        if (!last) delay(200)
                    }
                    listener.result.await().also { success = true }
                } finally {
                    if (!success || !socket.close(1000, null)) socket.cancel()
                }
            } ?: throw SpeechFailure("方舟语音识别超时，未重试。")
        } catch (e: CancellationException) {
            throw e
        } catch (e: SpeechFailure) {
            throw e
        } catch (_: Exception) {
            currentCoroutineContext().ensureActive()
            throw SpeechFailure(INTERRUPTED)
        }
    }

    // V1 header and sequence/size are big-endian. Only the PCM samples are little-endian.
    private fun packet(typeAndFlags: Int, sequence: Int, raw: ByteArray): ByteString {
        val out = ByteArrayOutputStream()
        GZIPOutputStream(out).use { it.write(raw) }
        return ByteBuffer.allocate(12 + out.size()).put(0x11).put(typeAndFlags.toByte())
            .put(if (typeAndFlags == 0x11) 0x11.toByte() else 0x01.toByte()).put(0)
            .putInt(sequence).putInt(out.size()).put(out.toByteArray()).array().toByteString()
    }

    private class Session : WebSocketListener() {
        val accepted = CompletableDeferred<Unit>()
        val result = CompletableDeferred<String>()
        @Volatile var finalQueued = false

        private fun fail(reason: String, unavailable: Boolean = false) {
            val error = SpeechFailure(reason, unavailable)
            accepted.completeExceptionally(error)
            result.completeExceptionally(error)
        }

        override fun onOpen(webSocket: WebSocket, response: Response) {
            val config = """{"user":{"uid":"${UUID.randomUUID()}"},"audio":{"format":"pcm","codec":"raw","rate":16000,"bits":16,"channel":1},"request":{"model_name":"bigmodel","result_type":"full","enable_itn":true,"enable_punc":true,"show_utterances":false}}"""
            try {
                if (!webSocket.send(packet(0x11, 1, config.toByteArray()))) fail(INTERRUPTED)
            } catch (_: Exception) {
                fail(INTERRUPTED)
            }
        }

        override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
            if (result.isCompleted) return
            try {
                val text = decode(bytes)
                if (text == null) accepted.complete(Unit)
                else if (finalQueued) result.complete(text)
                else fail(INVALID)
            } catch (e: SpeechFailure) {
                fail(e.message ?: INVALID)
            } catch (_: Exception) {
                fail(INVALID)
            }
        }

        override fun onMessage(webSocket: WebSocket, text: String) = fail(INVALID)
        override fun onClosing(webSocket: WebSocket, code: Int, reason: String) = fail(INTERRUPTED)
        override fun onClosed(webSocket: WebSocket, code: Int, reason: String) = fail(INTERRUPTED)
        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
            fail(when (response?.code ?: 0) {
                in 300..399 -> "方舟语音请求跳转，已停止上传。"
                401, 403 -> "方舟语音鉴权失败，请检查 Agent Plan 专属密钥和语音权限。"
                429 -> "方舟语音已限流，请检查套餐额度或稍后再试。"
                else -> INTERRUPTED
            }, unavailable = speechRejected(response?.code ?: 0))
        }
    }

    // Only the final full result is a transcript. Partial sentences must never trigger commands.
    internal fun decode(bytes: ByteString): String? {
        require(bytes.size in 8..MAX_FRAME)
        val buf = bytes.asByteBuffer()
        require(buf.get().toInt() == 0x11)
        val type = buf.get().toInt() and 0xff
        if (type ushr 4 == 15) throw SpeechFailure("方舟语音拒绝请求，请核对套餐、语音权限与音频。")
        require(type in 0x90..0x97)
        val format = buf.get().toInt()
        require(format in 0x10..0x11 && buf.get().toInt() == 0)
        if (type and 1 != 0) buf.int // Sequence may be signed. The final bit is authoritative.
        if (type and 4 != 0) buf.int // Optional event identifier.
        val size = buf.int
        require(size > 0 && size == buf.remaining())
        val data = ByteArray(size).also { buf.get(it) }
        val payload = if (format == 0x10) data else GZIPInputStream(data.inputStream()).use { input ->
            val output = ByteArrayOutputStream()
            val scratch = ByteArray(4096)
            while (true) {
                val n = input.read(scratch)
                if (n < 0) break
                require(output.size() + n <= MAX_FRAME)
                output.write(scratch, 0, n)
            }
            output.toByteArray()
        }
        val json = payload.decodeToString(throwOnInvalidSequence = true).decodeObject()
        if (json.has("error") || json.has("code") && json.optInt("code", -1) !in setOf(0, 20000000))
            throw SpeechFailure("方舟语音未能完成识别，请检查语音权限和套餐额度。")
        if (type and 2 == 0) return null
        val result = json.optJSONObject("result")
            ?: json.optJSONArray("result")?.takeIf { it.length() == 1 }?.optJSONObject(0)
        val text = speechText(requireNotNull(result?.opt("text") as? String))
        if (text.isBlank()) throw SpeechFailure("没有听清，请再说一次。")
        return text
    }
}
