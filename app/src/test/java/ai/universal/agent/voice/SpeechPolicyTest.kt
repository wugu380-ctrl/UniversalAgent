package ai.universal.agent.voice

import ai.universal.agent.Access
import ai.universal.agent.Profile
import kotlinx.coroutines.*
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.*
import org.junit.Test
import java.net.InetAddress
import java.util.concurrent.TimeUnit

class SpeechPolicyTest {
    private fun saved(access: Access) = access.fresh().copy(
        apiKey = if (access == Access.BAILIAN_PLAN || access == Access.QWEN_PLAN) "sk-sp-test" else "local-test",
        model = "chat", name = "本地测试"
    )
    private val ds = saved(Access.DEEPSEEK)
    private val kimi = saved(Access.KIMI_CODE)
    private val plan = saved(Access.BAILIAN_PLAN)
    private val accounts = listOf(ds, kimi, plan)
    private val audio = wav16(ShortArray(HZ) { 1500 }, HZ)

    @Test fun defaultRouteFollowsTheSelectionAndNeverBorrowsAnotherKey() {
        assertFalse(speechRoute(null, accounts, null, false).visible)
        assertFalse(speechRoute(kimi, accounts, null, false).visible)
        assertEquals(ds, speechRoute(ds, accounts, null, false).source)
        assertEquals(plan, speechRoute(kimi, accounts, plan.id, false).source)
        assertFalse(speechRoute(ds, accounts - plan, plan.id, false).visible)
        assertFalse(speechRoute(ds, accounts + plan, plan.id, false).visible)
        assertTrue(speechRoute(null, emptyList(), null, true).visible)
        assertNull(speechRoute(ds, accounts, null, true).source)
        assertFalse(speechRoute(ds, accounts, null, false, setOf(ds.id)).visible)
        assertFalse(speechRoute(ds, accounts, plan.id, false, setOf(plan.id)).visible)
        assertEquals(ds, speechRoute(ds, accounts, null, false, setOf(plan.id)).source)
    }

    @Test fun onlySupportedOfficialAccountsAppear() {
        val supported = setOf(Access.DEEPSEEK, Access.GLM, Access.MIMO, Access.QWEN, Access.BAILIAN,
            Access.TOKENHUB, Access.MINIMAX, Access.MINIMAX_PLAN, Access.QWEN_PLAN, Access.BAILIAN_PLAN,
            Access.ARK_AGENT)
        assertEquals(supported, Access.entries.filter { saved(it).speechReady }.toSet())
        for (access in supported - Access.ARK_AGENT) {
            val req = CloudSpeech.request(saved(access), audio)
            assertTrue(req.url.isHttps)
            assertEquals("POST", req.method)
            assertFalse(req.url.toString().contains("local-test"))
        }
        for (wrong in listOf(Profile(), ds.copy(model = ""), ds.copy(apiKey = ""), ds.copy(accessId = ""),
                ds.copy(baseUrl = "https://example.invalid"), ds.copy(apiKey = "sk-sp-fake"),
                ds.copy(headers = """{"X-Extra":"private"}"""), plan.copy(apiKey = "normal"), kimi)) {
            assertFalse(wrong.speechReady)
            assertThrows(IllegalArgumentException::class.java) { CloudSpeech.request(wrong, audio) }
        }
    }

    @Test fun silenceNeverStartsCloudSpeechAndAQuietTailEndsAnUtterance() {
        val quiet = ShortArray(FRAME)
        val signal = ShortArray(FRAME) { if (it % 2 == 0) 2048 else -2048 }
        val empty = SpeechGate(1400)
        empty.accept(signal)
        repeat(400) { empty.accept(quiet) }
        assertFalse(empty.heard)
        assertTrue(empty.timedOut)
        val speech = SpeechGate(1400)
        repeat(10) { speech.accept(quiet) }
        repeat(30) { speech.accept(signal) }
        assertTrue(speech.heard)
        repeat(69) { speech.accept(quiet) }
        assertFalse(speech.ended)
        speech.accept(quiet)
        assertTrue(speech.ended)
        assertEquals(FRAME*110, speech.count)
    }

    @Test fun waveIsLittleEndianAndBoundedPerProvider() {
        val wav = wav16(shortArrayOf(0x1234, -1, 10), 2)
        assertEquals(48, wav.size)
        assertArrayEquals(byteArrayOf(0x34,0x12,-1,-1), wav.sliceArray(44..47))
        assertEquals("WAVE", String(wav, 8, 4))
        assertEquals(90, (null as Profile?).limitSeconds)
        assertEquals(60, ds.limitSeconds)
        assertEquals(30, saved(Access.GLM).limitSeconds)
        assertThrows(IllegalArgumentException::class.java) { wav16(shortArrayOf(0), 2) }
        assertThrows(IllegalArgumentException::class.java) { wav16(ShortArray(60*HZ+1), 60*HZ+1) }
        assertThrows(IllegalArgumentException::class.java) { speechText("x\u202ey") }
    }

    @Test fun rejectionHidesOnlyDefinitiveFailures() {
        assertTrue(speechRejected(400, """{"error":{"code":"model_not_found"}}"""))
        assertTrue(speechRejected(403))
        assertTrue(speechRejected(404))
        for (status in listOf(400,402,408,413,429,500,503)) assertFalse(speechRejected(status))
    }

    @Test fun networkNeverRedirectsReplaysOrEchoesAServerError() = runBlocking {
        MockWebServer().use { server ->
            server.start(InetAddress.getByName("127.0.0.1"), 0)
            val request = CloudSpeech.request(ds, audio).newBuilder().url(server.url("/asr")).build()
            server.enqueue(MockResponse().setBody("""{"text":"打开微信"}"""))
            server.enqueue(MockResponse().setResponseCode(307).setHeader("Location", server.url("/other")))
            server.enqueue(MockResponse().setResponseCode(403).setBody("""{"error":"private-audio"}"""))
            server.enqueue(MockResponse().setResponseCode(429).setBody("private-audio"))
            server.enqueue(MockResponse().setBody("private-audio"))
            server.enqueue(MockResponse().setBody("x".repeat(524289)))
            suspend fun call() = withContext(Dispatchers.IO) {
                CloudSpeech.execute(request, Access.DEEPSEEK, 5)
            }
            assertEquals("打开微信",call())
            for (hide in listOf(false,true,false,false,false)) {
                val failure = runCatching { call() }.exceptionOrNull() as SpeechFailure
                assertEquals(hide, failure.unavailable)
                assertFalse(failure.message.orEmpty().contains("private-audio"))
            }
            assertEquals(6,server.requestCount)
            repeat(6) { assertEquals("/asr",server.takeRequest().path) }
        }
    }

    @Test fun cancellationTerminatesTheSingleRequest() = runBlocking {
        MockWebServer().use { server ->
            server.start(InetAddress.getByName("127.0.0.1"), 0)
            server.enqueue(MockResponse().setBody("{}").setBodyDelay(3, TimeUnit.SECONDS))
            val request = CloudSpeech.request(ds, audio).newBuilder().url(server.url("/asr")).build()
            val job = launch(Dispatchers.IO) { CloudSpeech.execute(request, Access.DEEPSEEK, 15) }
            assertNotNull(server.takeRequest(3,TimeUnit.SECONDS))
            withTimeout(2000) { job.cancelAndJoin() }
            assertEquals(1,server.requestCount)
        }
    }
}
