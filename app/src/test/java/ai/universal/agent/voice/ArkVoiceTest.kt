package ai.universal.agent.voice

import ai.universal.agent.Access
import ai.universal.agent.Auth
import kotlinx.coroutines.*
import kotlinx.coroutines.test.runTest
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import okio.ByteString.Companion.toByteString
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

@OptIn(ExperimentalCoroutinesApi::class)
class ArkVoiceTest {
    private val profile = Access.ARK_AGENT.fresh().copy(apiKey = "fake-ark-plan", model = "chat-only")
    private val ok = """{"result":{"text":"打开相册"}}"""
    private fun response(kind: Int, data: String, gzip: Boolean = true): ByteString {
        val raw = if (!gzip) data.toByteArray() else ByteArrayOutputStream().apply {
            GZIPOutputStream(this).use { it.write(data.toByteArray()) }
        }.toByteArray()
        return ByteBuffer.allocate(16 + raw.size).apply {
            put(0x11).put(kind.toByte()).put((if (gzip) 0x11 else 0x10).toByte()).put(0)
            if (kind and 1 != 0) putInt(if (kind and 2 == 0) 1 else -3)
            if (kind and 4 != 0) putInt(100)
            putInt(raw.size).put(raw)
        }.let { it.array().toByteString(0, it.position()) }
    }

    // No DNS, network, key or microphone. Server events are delivered synchronously to exercise races.
    private class Wire(private val receive: Wire.(Int) -> Unit = {}) : WebSocket.Factory, WebSocket {
        lateinit var initial: Request
        lateinit var events: WebSocketListener
        val sent = mutableListOf<ByteString>()
        var attempts = 0
        var closed = false
        var cancelled = false
        override fun newWebSocket(request: Request, listener: WebSocketListener): WebSocket {
            attempts++
            initial = request
            events = listener
            events.onOpen(this, http(101))
            return this
        }
        fun http(code: Int) = Response.Builder().request(initial).protocol(Protocol.HTTP_1_1)
            .code(code).message("test").build()
        fun reply(data: ByteString) = events.onMessage(this, data)
        override fun request() = initial
        override fun queueSize() = 0L
        override fun send(text: String): Boolean = error("never send text frames")
        override fun send(bytes: ByteString): Boolean {
            sent.add(bytes)
            receive(sent.size)
            return true
        }
        override fun close(code: Int, reason: String?): Boolean { closed = true; return true }
        override fun cancel() { cancelled = true }
    }

    private fun unpack(bytes: ByteString, expectedKind: Int, sequence: Int): ByteArray {
        val buffer = bytes.asByteBuffer()
        assertEquals(0x11, buffer.get().toInt())
        assertEquals(expectedKind, buffer.get().toInt())
        assertEquals(if (expectedKind == 0x11) 0x11 else 0x01, buffer.get().toInt())
        assertEquals(0, buffer.get().toInt())
        assertEquals(sequence, buffer.int)
        val size = buffer.int
        assertEquals(size, buffer.remaining())
        return GZIPInputStream(ByteArray(size).also { buffer.get(it) }.inputStream()).use { it.readBytes() }
    }

    @Test fun planOnlyEndpointFramesAndClock() = runTest {
        val clock = testScheduler
        val times = mutableListOf<Long>()
        val socket = Wire { step ->
            times += clock.currentTime
            reply(when (step) {
                1 -> response(0x91, "{}")
                2, 3 -> response(0x91, """{"result":{"text":"中间稿"}}""")
                else -> response(0x93, ok)
            })
        }
        val samples = ShortArray(6600) { 0x1234 }
        samples[6400] = -2
        assertEquals("打开相册", ArkVoice.exchange(profile, samples, 6401, socket))
        val request = socket.initial
        assertEquals("https://openspeech.bytedance.com/api/v3/plan/sauc/bigmodel_async", request.url.toString())
        assertEquals(profile.apiKey, request.header("X-Api-Key"))
        assertEquals("volc.seedasr.sauc.duration", request.header("X-Api-Resource-Id"))
        assertEquals("-1", request.header("X-Api-Sequence"))
        assertEquals(request.header("X-Api-Request-Id"), request.header("X-Api-Connect-Id"))
        assertNull(request.header("Authorization"))
        assertEquals(listOf(0L, 0L, 200L, 400L), times)
        val config = JSONObject(unpack(socket.sent.first(), 0x11, 1).decodeToString())
        assertFalse(config.toString().contains("fake-ark-plan"))
        assertFalse(config.toString().contains("chat-only"))
        assertEquals("pcm", config.getJSONObject("audio").getString("format"))
        assertEquals(16000, config.getJSONObject("audio").getInt("rate"))
        assertEquals("bigmodel", config.getJSONObject("request").getString("model_name"))
        val first = unpack(socket.sent[1], 0x21, 2)
        assertEquals(6400, first.size)
        assertArrayEquals(byteArrayOf(0x34, 0x12), first.copyOf(2))
        assertEquals(6400, unpack(socket.sent[2], 0x21, 3).size)
        assertArrayEquals(byteArrayOf(-2, -1), unpack(socket.sent[3], 0x23, -4))
        assertTrue(socket.closed && !socket.cancelled)
    }

    @Test fun rejectsOtherCredentialsEndpointsAndLengthsBeforeConnecting() = runTest {
        val wire = Wire()
        for (p in listOf(
            profile.copy(apiKey = ""), profile.copy(apiKey = "sk-sp-unrelated"),
            profile.copy(auth = Auth.NONE), profile.copy(headers = """{"X-Other":"secret"}"""),
            profile.copy(baseUrl = "https://example.org"), profile.copy(accessId = ""),
            Access.ARK.fresh().copy(apiKey = "metered"), Access.ARK_CODING.fresh().copy(apiKey = "coding")
        )) {
            assertTrue(runCatching { ArkVoice.exchange(p, shortArrayOf(10), 1, wire) }.exceptionOrNull() is SpeechFailure)
        }
        for ((pcm, count) in listOf(ShortArray(1) to 0, ShortArray(1) to 2, ShortArray(960001) to 960001)) {
            assertTrue(runCatching { ArkVoice.exchange(profile, pcm, count, wire) }.exceptionOrNull() is SpeechFailure)
        }
        assertEquals(0, wire.attempts)
    }

    @Test fun failureAndTimeoutNeverRetryOrReleaseAudioBeforeAck() = runTest {
        for (wire in listOf(
            Wire(), Wire { reply(response(0x93, ok)) },
            Wire { events.onFailure(this, Exception("private-error"), http(302)) },
            Wire { events.onMessage(this, "private-error") },
            Wire { reply(response(0xf0, "private-error", false)) },
            Wire { reply(response(0x91, """{"code":45000001,"message":"private-error"}""")) }
        )) {
            val error = runCatching { ArkVoice.exchange(profile, ShortArray(320), 320, wire) }.exceptionOrNull()
            assertTrue(error is SpeechFailure)
            assertFalse(error!!.message.orEmpty().contains("private-error"))
            assertEquals(1, wire.attempts)
            assertEquals(1, wire.sent.size)
            assertTrue(wire.cancelled)
        }
    }

    @Test fun cancelledRecordingStopsPacketsAndDiscardsPartialResults() = runTest {
        val wire = Wire { reply(response(0x91, ok)) }
        val job = launch(start = CoroutineStart.UNDISPATCHED) { ArkVoice.exchange(profile, ShortArray(HZ), HZ, wire) }
        assertEquals(2, wire.sent.size)
        job.cancelAndJoin()
        assertTrue(wire.cancelled)
        assertEquals(2, wire.sent.size)
    }

    @Test fun decoderHandlesDocumentedFlagsAndBoundsCompressedAndPlainData() {
        assertNull(ArkVoice.decode(response(0x91, ok)))
        assertEquals("打开相册", ArkVoice.decode(response(0x92, ok, false)))
        assertEquals("打开相册", ArkVoice.decode(response(0x97, ok)))
        assertEquals("中文", ArkVoice.decode(response(0x93, """{"result":[{"text":"中文"}]}""")))
        val large = """{"result":{"text":"x"},"extra":"${"a".repeat(270000)}"}"""
        for (bad in listOf(
            response(0x93, large), response(0x93, large, false), response(0x93, ok).substring(0, 11),
            response(0x93, ok + "invalid"), response(0x93, """{"result":{"text":3}}"""),
            response(0x93, """{"result":{"text":" "}}"""), response(0x93, """{"result":{"text":"a\u202eb"}}""")
        )) assertTrue(runCatching { ArkVoice.decode(bad) }.isFailure)
    }
}
