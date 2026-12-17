package ai.universal.agent.voice

import ai.universal.agent.Access
import ai.universal.agent.Auth
import ai.universal.agent.Profile
import ai.universal.agent.Protocol
import okhttp3.MultipartBody
import okio.Buffer
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Base64

class DirectSpeechTest {
    private val deep = Access.DEEPSEEK.fresh().copy(apiKey = "fixture", model = "ordinary-chat-model")
    private val glm = Access.GLM.fresh().copy(apiKey = "demo.key", model = "ordinary-chat-model")
    private val tokenHub = Access.TOKENHUB.fresh().copy(apiKey = "ordinary-test", model = "hy4-flash")
    private val mini = Access.MINIMAX.fresh().copy(apiKey = "payg-fixture", model = "MiniMax-M4")
    private val plan = Access.MINIMAX_PLAN.fresh().copy(apiKey = "plan-fixture", model = "MiniMax-M4")

    private fun wave(samples: Int = 160): ByteArray {
        val byteCount = samples * 2
        return ByteBuffer.allocate(44 + byteCount).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray())
            putInt(36 + byteCount)
            put("WAVEfmt ".toByteArray())
            putInt(16)
            putShort(1)
            putShort(1)
            putInt(16_000)
            putInt(32_000)
            putShort(2)
            putShort(16)
            put("data".toByteArray())
            putInt(byteCount)
            if (samples > 0) putShort(129)
        }.array()
    }

    private fun checkRequest(profile: Profile, expectedUrl: String, fields: Map<String, String>) {
        val data = wave()
        val req = DirectSpeech.request(profile.copy(params = """{"model":"wrong","prompt":"private"}"""), data)
        assertEquals(expectedUrl, req.url.toString())
        assertEquals("POST", req.method)
        assertEquals(setOf("Authorization"), req.headers.names())
        assertEquals("Bearer " + profile.apiKey, req.header("Authorization"))
        val form = req.body as MultipartBody
        assertEquals(MultipartBody.FORM, form.type)
        assertEquals(1 + fields.size, form.size)
        val found = mutableMapOf<String, String>()
        for (part in form.parts) {
            val disposition = part.headers?.get("Content-Disposition")
            val bytes = Buffer().apply { part.body.writeTo(this) }
            if (disposition == """form-data; name="file"; filename="speech.wav"""") {
                assertEquals("audio/wav", part.body.contentType().toString())
                assertArrayEquals(data, bytes.readByteArray())
            } else {
                val key = requireNotNull(disposition).removePrefix("form-data; name=\"").removeSuffix("\"")
                found[key] = bytes.readUtf8()
            }
        }
        assertEquals(fields, found)
    }

    @Test fun multipartRoutesOnlyUseOfficialSpeechFieldsAcrossChatProtocols() {
        for (protocol in Protocol.entries) {
            checkRequest(deep.copy(protocol = protocol), "https://api.deepseek.com/v1/tools/asr", emptyMap())
            checkRequest(glm.copy(protocol = protocol), "https://open.bigmodel.cn/api/paas/v4/audio/transcriptions",
                mapOf("model" to "glm-asr-2512", "stream" to "false"))
        }
    }

    @Test fun miniMaxUsesOnlyTheSelectedKeyAndTheDedicatedAsrModel() {
        for (profile in listOf(mini, plan)) {
            checkRequest(profile, "https://api.minimax.cn/v1/speech_to_text", mapOf("model" to "asr-1.0"))
            assertThrows(IllegalArgumentException::class.java) {
                DirectSpeech.request(profile.copy(baseUrl = "https://api.minimax.io/v1"), wave())
            }
        }
    }

    @Test fun miniMaxSynchronousResultsNeverAcceptErrorsOrStreamingChunks() {
        for (access in listOf(Access.MINIMAX, Access.MINIMAX_PLAN)) {
            assertEquals("打开相册", DirectSpeech.parse(access,
                """{"text":"打开相册","duration":3.5,"trace_id":"fixture"}"""))
            for (body in listOf(
                """{"text":"private","finish":false}""",
                """{"text":"private","duration":-1}""",
                """{"text":"private","duration":"12"}""",
                """{"text":"private","base_resp":{"status_code":1001,"status_msg":"private"}}"""
            )) assertThrows(IllegalArgumentException::class.java) { DirectSpeech.parse(access, body) }
        }
    }

    @Test fun neverRouteUnrelatedPlansOrUntrustedProfilesToStandardBilling() {
        val bad = listOf(
            Access.TENCENT_PLAN.fresh().copy(apiKey = "sk-tp-test"),
            Access.TENCENT_TEAM.fresh().copy(apiKey = "sk-tp-test"),
            Access.TENCENT_CODING.fresh().copy(apiKey = "sk-sp-test"),
            tokenHub.copy(baseUrl = Access.TENCENT_PLAN.url),
            tokenHub.copy(baseUrl = Access.HUNYUAN.url),
            Access.GLM_PLAN.fresh().copy(apiKey = "fixture"),
            glm.copy(accessId = Access.GLM_PLAN.name),
            glm.copy(baseUrl = Access.GLM_PLAN.url),
            deep.copy(accessId = ""),
            deep.copy(accessId = Access.MIMO.name),
            deep.copy(baseUrl = "https://api.deepseek.com.example.org"),
            deep.copy(baseUrl = deep.baseUrl + "/v1"),
            glm.copy(baseUrl = glm.baseUrl + "?key=other"),
            glm.copy(auth = Auth.API_KEY),
            deep.copy(auth = Auth.NONE),
            deep.copy(headers = """{"X-Private":"private"}""")
        ) + listOf("", "x y", "x\nY", "sk-sp-test", "sk-tp-test", "tp-test", "ttp-test")
            .flatMap { key -> listOf(deep, glm, tokenHub, mini, plan).map { it.copy(apiKey = key) } }
        bad.forEach {
            assertThrows(IllegalArgumentException::class.java) { DirectSpeech.request(it, wave()) }
        }
    }

    @Test fun capEachDurationAtItsOwnLimitAndRejectDamagedPcmBeforeTransport() {
        for ((profile, seconds) in listOf(deep to 60, glm to 30, tokenHub to 60, mini to 60, plan to 60)) {
            DirectSpeech.request(profile, wave(seconds * 16_000))
            assertThrows(IllegalArgumentException::class.java) {
                DirectSpeech.request(profile, wave(seconds * 16_000 + 1))
            }
        }
        val invalid = listOf(byteArrayOf(), wave(0), wave().copyOf(45), wave().copyOf(70)) +
            listOf(0, 4, 8, 12, 16, 20, 22, 24, 28, 32, 34, 36, 40)
                .map { index -> wave().apply { this[index] = (this[index] + 1).toByte() } }
        invalid.forEach {
            assertThrows(IllegalArgumentException::class.java) { DirectSpeech.request(deep, it) }
        }
    }

    @Test fun tokenHubOnlyAcceptsLocalRawWaveBase64AndUsesTheUnencodedLength() {
        val data = wave(600)
        val request = DirectSpeech.request(tokenHub.copy(
            protocol = Protocol.MESSAGES, params = """{"source_type":0,"input_url":"https://example.org"}"""
        ), data)
        assertEquals("https://tokenhub.tencentmaas.com/v1/tenlai/asrproxy/hy/sentence_recognition", request.url.toString())
        assertEquals("Bearer ordinary-test", request.header("Authorization"))
        assertEquals("POST", request.method)
        val body = requireNotNull(request.body)
        assertEquals("json", body.contentType()?.subtype)
        val json = JSONObject(Buffer().apply { body.writeTo(this) }.readUtf8())
        assertEquals(setOf("model", "source_type", "voice_encode_format", "data", "data_len"),
            json.keys().asSequence().toSet())
        assertEquals("hy-asr-3.0", json.getString("model"))
        assertEquals(1, json.getInt("source_type"))
        assertEquals("wav", json.getString("voice_encode_format"))
        assertEquals(data.size, json.getInt("data_len"))
        assertArrayEquals(data, Base64.getDecoder().decode(json.getString("data")))
    }

    @Test fun tokenHubRespectsBothOfficialStatusPositionsAndRejectsConflictingOrPartialResults() {
        for (body in listOf(
            """{"status":"completed","output":{"text":"粤语"}}""",
            """{"output":{"status":"completed","text":"粤语"}}"""
        )) assertEquals("粤语", DirectSpeech.parse(Access.TOKENHUB, body))
        for (body in listOf(
            """{"text":"private","status":"completed"}""",
            """{"output":{"text":"private"}}""",
            """{"status":"queued","output":{"text":"private"}}""",
            """{"status":"in_progress","output":{"text":"private"}}""",
            """{"status":"completed","output":{"text":"private","status":"failed"}}""",
            """{"status":"failed","output":{"text":"private","status":"completed"}}""",
            """{"status":"completed","output":{"text":"private","error":{"message":"private"}}}""",
            """{"status":"completed","output":{"text":123}}"""
        )) assertThrows(IllegalArgumentException::class.java) {
            DirectSpeech.parse(Access.TOKENHUB, body)
        }
    }

    @Test fun onlyReadTextFromSynchronousResponses() {
        assertEquals("打开蓝牙设置", DirectSpeech.parse(Access.DEEPSEEK,
            """{"request_id":"test","duration_ms":700,"text":" 打开蓝牙设置 "}"""))
        assertEquals("晚安", DirectSpeech.parse(Access.GLM,
            "\uFEFF" + """{"model":"glm-asr-2512","text":"晚安"}"""))
        assertThrows(IllegalArgumentException::class.java) {
            DirectSpeech.parse(Access.GLM_PLAN, """{"text":"private"}""")
        }
        assertThrows(IllegalArgumentException::class.java) {
            DirectSpeech.parse(Access.GLM, """{"text":"private","model":"unrelated"}""")
        }
        assertThrows(IllegalArgumentException::class.java) {
            DirectSpeech.parse(Access.DEEPSEEK, """{"text":"private","duration_ms":-1}""")
        }
    }

    @Test fun errorsNeverExposeResponseTextOrRetainParserExceptions() {
        for (access in listOf(Access.DEEPSEEK, Access.GLM, Access.TOKENHUB, Access.MINIMAX, Access.MINIMAX_PLAN)) {
            for (bad in listOf(
                "", "private", """{"text":"private"""", """{"text":"private"}{}""",
                """{"error":{"message":"private"},"text":"private"}""", """{"code":400,"text":"private"}""",
                """{"delta":"private","text":"private"}""", """{"text":null}""", """{"text":123}""",
                """{"text":["private"]}""", """{"text":"\u200b"}""", """{"text":"private\u0000"}""",
                """{"text":"   "}""", """{"text":""}""", """{"text":"private"}""" + '\u0000' + "trailing"
            )) {
                val failure = assertThrows(IllegalArgumentException::class.java) { DirectSpeech.parse(access, bad) }
                assertNull(failure.cause)
                assertFalse(failure.toString().contains("private"))
            }
        }
    }
}
