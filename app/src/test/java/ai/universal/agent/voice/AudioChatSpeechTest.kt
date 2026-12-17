package ai.universal.agent.voice

import ai.universal.agent.Access
import ai.universal.agent.Auth
import ai.universal.agent.Protocol
import okio.Buffer
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class AudioChatSpeechTest {
    private val pcm = byteArrayOf(82, 73, 70, 70, 0, -1)
    private val allowed = linkedMapOf(
        Access.QWEN to "https://maas.qianwenaiapi.com/compatible-mode/v1/chat/completions",
        Access.BAILIAN to "https://dashscope.aliyuncs.com/compatible-mode/v1/chat/completions",
        Access.MIMO to "https://api.xiaomimimo.com/v1/chat/completions",
        Access.QWEN_PLAN to "https://token-plan.maas.qianwenaiapi.com/api/v1/services/aigc/multimodal-generation/generation",
        Access.BAILIAN_PLAN to "https://token-plan.cn-beijing.maas.aliyuncs.com/api/v1/services/aigc/multimodal-generation/generation"
    )

    private fun profile(access: Access) = access.fresh().copy(
        model = "chat-model", apiKey = if (access.plan) "sk-sp-test" else "test-key",
        protocol = Protocol.MESSAGES, stream = true, headers = """{"X-Eval":"untrusted"}""",
        params = """{"model":"other-model","tools":[{}]}"""
    )

    @Test fun fixedOfficialModelsAndHostsIgnoreAllChatOptions() {
        for ((access, url) in allowed) {
            val profile = profile(access)
            val request = AudioChatSpeech.request(profile, pcm)
            assertEquals("POST", request.method)
            assertEquals(url, request.url.toString())
            assertEquals(setOf("Authorization"), request.headers.names())
            assertEquals("Bearer " + profile.apiKey, request.header("Authorization"))
            val body = requireNotNull(request.body)
            assertEquals("application", body.contentType()?.type)
            assertEquals("json", body.contentType()?.subtype)
            val json = JSONObject(Buffer().also(body::writeTo).readUtf8())
            val messages = if (access.plan) {
                assertEquals(setOf("input", "parameters", "model"), json.keys().asSequence().toSet())
                assertEquals("qwen-audio-3.0-asr-flash", json.getString("model"))
                val parameters = json.getJSONObject("parameters")
                assertEquals("wav", parameters.getString("format"))
                assertEquals(16_000, parameters.getInt("sample_rate"))
                json.getJSONObject("input").getJSONArray("messages")
            } else {
                assertEquals(setOf("messages", "stream", "model"), json.keys().asSequence().toSet())
                assertEquals(if (access == Access.MIMO) "mimo-v2.5-asr" else "qwen3-asr-flash", json.getString("model"))
                assertFalse(json.getBoolean("stream"))
                json.getJSONArray("messages")
            }
            assertEquals(1, messages.length())
            val user = messages.getJSONObject(0)
            assertEquals("user", user.getString("role"))
            val content = user.getJSONArray("content")
            assertEquals(1, content.length())
            val part = content.getJSONObject(0)
            assertEquals("input_audio", part.getString("type"))
            assertEquals("data:audio/wav;base64,UklGRgD/", part.getJSONObject("input_audio").getString("data"))
        }
    }

    @Test fun noFallbackForOtherPlansUnknownProvidersWrongKeysOrModifiedUrls() {
        for (access in Access.entries - allowed.keys) {
            assertThrows(IllegalArgumentException::class.java) { AudioChatSpeech.request(profile(access), pcm) }
            assertThrows(IllegalArgumentException::class.java) { AudioChatSpeech.parse(access, """{"output":{"text":"秘密"}}""") }
        }
        for (access in allowed.keys) {
            val p = profile(access)
            val wrongKeys = if (access.plan) listOf("test-key", "sk-sp-") else listOf("sk-sp-key")
            val invalid = listOf(p.copy(accessId = ""), p.copy(accessId = "unknown"), p.copy(auth = Auth.NONE),
                p.copy(baseUrl = p.baseUrl + "?debug=true"), p.copy(baseUrl = "https://example.org"))
            for (bad in invalid + (wrongKeys + listOf("tp-key", "ttp-key", "sk-tp-key", "", "sk-sp-k\ney", "sk-sp-密钥"))
                .map { p.copy(apiKey = it) }) {
                assertThrows(IllegalArgumentException::class.java) { AudioChatSpeech.request(bad, pcm) }
            }
        }
    }

    @Test fun rejectsEmptyAndOversizedRecordings() {
        for (size in listOf(0, 44 + 16_000 * 2 * 60 + 1)) {
            assertThrows(IllegalArgumentException::class.java) {
                AudioChatSpeech.request(profile(Access.BAILIAN), ByteArray(size))
            }
        }
    }

    @Test fun responseEnvelopeDependsOnBillingAccess() {
        val plan = """{"output":{"text":" 西湖博物馆 ","sentence":{"text":"其它"}},"usage":{"duration":3}}"""
        val normal = """{"choices":[{"finish_reason":"stop","message":{"role":"assistant","content":" 西湖博物馆 "}}]}"""
        for (access in allowed.keys) {
            assertEquals("西湖博物馆", AudioChatSpeech.parse(access, "\uFEFF" + if (access.plan) plan else normal))
            assertThrows(IllegalArgumentException::class.java) {
                AudioChatSpeech.parse(access, if (access.plan) normal else plan)
            }
        }
    }

    @Test fun rejectsIncompleteOrInvalidTranscriptsWithoutEchoingResponseText() {
        for (access in allowed.keys) {
            val payload = if (access.plan) """{"output":{"text":"private"}}"""
                else """{"choices":[{"finish_reason":"stop","message":{"content":"private"}}]}"""
            val malformed = listOf(
                "", "null", "[]", "private", "{}", payload + " private", payload.replace("\"private\"", "null"),
                payload.replace("\"private\"", "42"), payload.replace("\"private\"", "[]"),
                payload.replace("private", " \n "), payload.replace("private", "private\\u0000text"),
                payload.replace("private", "a".repeat(64_001)),
                JSONObject(payload).put("error", "private").toString(),
                JSONObject(payload).put("code", "InvalidRequest").toString()
            )
            val partial = if (access.plan) emptyList() else listOf(
                payload.replace("stop", "length"), payload.replace("stop", "content_filter"),
                payload.replace("message", "delta"), payload.replace("content", "refusal")
            )
            for (raw in malformed + partial) {
                val error = assertThrows(IllegalArgumentException::class.java) { AudioChatSpeech.parse(access, raw) }
                assertFalse(error.message.orEmpty().contains("private"))
                assertNull(error.cause)
            }
        }
    }
}
