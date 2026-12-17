package ai.universal.agent.net

import ai.universal.agent.Auth
import ai.universal.agent.Profile
import ai.universal.agent.ToolSpec
import ai.universal.agent.Turn
import java.net.InetAddress
import kotlinx.coroutines.runBlocking
import okhttp3.ResponseBody.Companion.toResponseBody
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ReasoningReplayTest {
    private val call = """[{"index":0,"id":"t","type":"function","function":{"name":"clock","arguments":"{}"}}]"""
    private val tool = ToolSpec("clock", "Read the time", """{"type":"object","properties":{}}""")

    private fun events(vararg choices: String) = choices.joinToString("") {
        "data: {\"choices\":[${it}]}\n\n"
    }

    @Test fun streamedFragmentsAreReplayedOnlyInsideTheActiveToolLoop() {
        MockWebServer().use { server ->
            server.start(InetAddress.getByName("127.0.0.1"), 0)
            val profile = Profile(model = "unit", auth = Auth.NONE, tools = true,
                baseUrl = "http://127.0.0.1:${server.port}/v1")
            val first = events(
                """{"delta":{"reasoning_content":"opaque-"}}""",
                """{"delta":{"reasoning_content":"fragment","content":"checking"}}""",
                """{"delta":{"tool_calls":$call},"finish_reason":"tool_calls"}"""
            )
            server.enqueue(MockResponse().setHeader("Content-Type", "text/event-stream").setChunkedBody(first, 7))
            val completed = """{"choices":[{"message":{"reasoning_content":"opaque-final","content":"done"},"finish_reason":"stop"}]}"""
            repeat(2) { server.enqueue(MockResponse().setBody(completed)) }

            val visible = StringBuilder()
            val prompt = listOf(Turn("user", "time"))
            val answer = runBlocking {
                Gateway.run(profile, prompt, listOf(tool), { name, args ->
                    assertEquals("clock", name)
                    assertEquals("{}", args)
                    "10:00"
                }) { visible.append(it) }
            }
            assertEquals("checking\n\ndone", answer)
            assertEquals(answer, visible.toString())
            assertFalse(server.takeRequest().body.readUtf8().contains("opaque-"))
            val followUp = JSONObject(server.takeRequest().body.readUtf8()).getJSONArray("messages")
            val assistant = followUp.getJSONObject(followUp.length() - 2)
            assertEquals("opaque-fragment", assistant.getString("reasoning_content"))
            assertEquals("checking", assistant.getString("content"))
            assertEquals("t", assistant.getJSONArray("tool_calls").getJSONObject(0).getString("id"))
            assertEquals("10:00", followUp.getJSONObject(followUp.length() - 1).getString("content"))

            runBlocking {
                val next = prompt + Turn("assistant", answer) + Turn("user", "next")
                Gateway.run(profile, next, listOf(tool), { _, _ -> error("unexpected tool") }) {}
            }
            val nextBody = server.takeRequest().body.readUtf8()
            assertFalse(nextBody.contains("opaque-"))
            assertFalse(nextBody.contains("reasoning_content"))
        }
    }

    @Test fun jsonToolResponsePreservesOptionalOpaqueStringButNoUnrelatedFields() {
        listOf("opaque", "", null).forEach { marker ->
            val field = marker?.let { JSONObject.quote(it) } ?: "null"
            val data = """{"choices":[{"message":{"content":null,"reasoning_content":$field,
                "unrelated":"drop","tool_calls":$call},"finish_reason":"tool_calls"}]}"""
            val step = ChatDecoder { error("unexpected visible text") }.read(data.toResponseBody())
            val replay = step.replay.single()
            assertEquals(marker, replay.opt("reasoning_content"))
            assertTrue(replay.isNull("content"))
            assertFalse(replay.has("unrelated"))
            assertEquals("assistant", replay.getString("role"))
            assertEquals("clock", step.calls.single().name)
        }
    }

    @Test fun noToolMeansNoReplayOrVisibleReasoning() {
        val data = """{"choices":[{"message":{"reasoning_content":"opaque","content":"answer"},"finish_reason":"stop"}]}"""
        val visible = StringBuilder()
        val step = ChatDecoder { visible.append(it) }.read(data.toResponseBody())
        assertTrue(step.replay.isEmpty())
        assertEquals("answer", visible.toString())
    }

    @Test fun oversizeFragmentsAreRejectedBeforeReturningToolCalls() {
        val data = events(
            """{"delta":{"reasoning_content":"${"x".repeat(512_000)}"}}""",
            """{"delta":{"reasoning_content":"opaque","tool_calls":$call},"finish_reason":"tool_calls"}"""
        )
        val error = assertThrows(ModelError::class.java) {
            ChatDecoder { error("unexpected visible text") }.read(data.toResponseBody())
        }
        assertFalse(error.message.orEmpty().contains("opaque"))
    }
}
