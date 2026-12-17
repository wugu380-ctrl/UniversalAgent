package ai.universal.agent.net

import ai.universal.agent.*
import kotlinx.coroutines.runBlocking
import okhttp3.ResponseBody.Companion.toResponseBody
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class DeepSeekTest {
    private val profile = Access.DEEPSEEK.fresh().copy(model = "deepseek-flash", apiKey = "sk-unit-test")
    private val history = listOf(Turn("user", "previous"), Turn("assistant", "answer"), Turn("user", "next"))
    private val clock = ToolSpec("clock", "Time", """{"type":"object","properties":{}}""")

    @Test fun usesMeteredRootAndLetsUserFetchModelsFirst() {
        val p = profile.copy(model = "")
        assertFalse(p.access!!.plan)
        assertTrue(p.access!!.listModels)
        assertEquals(Auth.BEARER, p.auth)
        assertEquals("https://api.deepseek.com", p.baseUrl)
        Gateway.validate(p, requireModel = false)
        assertThrows(IllegalArgumentException::class.java) { Gateway.validate(p) }
        assertThrows(IllegalArgumentException::class.java) { Gateway.validate(profile.copy(apiKey = "sk-sp-unit-test")) }
    }

    @Test fun usesNativeEffortAndTemperatureOptions() {
        for (effort in listOf("", "none", "low", "high", "max")) {
            val p = profile.copy(reasoning = effort, temperature = 0.4)
            Gateway.validate(p)
            val chat = ChatAdapter.payload(p, history, emptyList())
            val resp = ResponsesAdapter.payload(p.copy(protocol = Protocol.RESPONSES), history, emptyList())
            assertEquals(effort == "none", chat.has("temperature"))
            assertEquals(effort == "none", resp.has("temperature"))
            assertEquals(effort !in listOf("", "none"), chat.has("reasoning_effort"))
            if (effort == "") assertFalse(resp.has("reasoning"))
            else assertEquals(effort, resp.getJSONObject("reasoning").getString("effort"))
        }
    }

    @Test fun incompatibleOverridesAndInlinePDFRejectedBeforeSending() {
        listOf(profile.copy(params = """{"thinking":{"type":"enabled"}}""", tools = true),
            profile.copy(params = """{"reasoning_effort":"high"}""", tools = true),
            profile.copy(pdf = true, protocol = Protocol.RESPONSES)).forEach {
            assertThrows(IllegalArgumentException::class.java) { Gateway.validate(it) }
        }
    }

    @Test fun bothProtocolsRunTwoToolCallsThenCompleteWithVisibleHistory() {
        for (protocol in listOf(Protocol.CHAT, Protocol.RESPONSES)) {
            val p = profile.copy(protocol = protocol, reasoning = "high", tools = true, maxTokens = 1500)
            val chat = protocol == Protocol.CHAT
            val adapter: Adapter = if (chat) ChatAdapter else ResponsesAdapter
            val payload = adapter.payload(p, history, listOf(clock))
            if (chat) {
                assertEquals("disabled", payload.getJSONObject("thinking").getString("type"))
                assertFalse(payload.has("reasoning_effort"))
                assertEquals(1500, payload.getInt("max_tokens"))
            } else {
                assertEquals("none", payload.getJSONObject("reasoning").getString("effort"))
                assertFalse(payload.has("include"))
                assertFalse(payload.has("store"))
                assertEquals(1500, payload.getInt("max_output_tokens"))
            }
            var step = 0
            val loop = ToolLoop(setOf("clock")) { name, args ->
                assertEquals("clock", name)
                assertEquals("{}", args)
                "time-$step"
            }
            val result = runBlocking {
                loop.run<List<JSONObject>>({}) { delta, previous ->
                    if (previous != null) {
                        adapter.append(payload, previous)
                        assertTrue(payload.toString().contains("time-$step"))
                    }
                    step++
                    val frame = when {
                        chat && step < 3 -> """{"choices":[{"finish_reason":"tool_calls","message":{"tool_calls":[{"id":"t$step","type":"function","function":{"name":"clock","arguments":"{}"}}]}}]}"""
                        chat -> """{"choices":[{"finish_reason":"stop","message":{"content":"finished"}}]}"""
                        step < 3 -> """{"status":"completed","output":[{"type":"function_call","call_id":"t$step","name":"clock","arguments":"{}"}]}"""
                        else -> """{"status":"completed","output":[{"type":"message","role":"assistant","content":[{"type":"output_text","text":"finished"}]}]}"""
                    }
                    adapter.decoder(delta).read(frame.toResponseBody())
                }
            }
            assertEquals(3, step)
            assertEquals("finished", result)
            assertTrue(payload.toString().contains("previous"))
        }
    }
}
