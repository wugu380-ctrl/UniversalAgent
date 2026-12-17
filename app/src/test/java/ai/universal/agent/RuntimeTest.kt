package ai.universal.agent

import ai.universal.agent.data.*
import ai.universal.agent.runtime.*
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class RuntimeTest {
    @Test fun draftRetainsTheForkAndSelectedFiles() {
        val d = Draft("draft", listOf(sample), 0)
        assertEquals(d, Draft.decode(d.encode()))
        assertNull(Draft.decode(Draft("abc").encode()).forkAt)
    }
    @Test fun resendingFirstQuestionToANewRecipientRequiresConsentEvenAfterFailure() {
        val chat = Chat(entries = listOf(Entry("user", "hi"),
            Entry("assistant", "", phase = Phase.FAILED, destination = "A")))
        assertTrue(chat.changesDestination(0, "B"))
        assertFalse(chat.changesDestination(0, "A"))
        assertFalse(Chat().changesDestination(null, "B"))
    }

    private val local = LocalTools { name, content -> Attachment("test", name, "text/plain", content.length.toLong()) }
    private val sample = Attachment("abc", "image.png", "image/png", 4096L)

    @Test fun profileEncodingPreservesOptionsAndNeverPrintsSecrets() {
        val p = Profile(provider = "Custom", baseUrl = "https://example.org/v1", apiKey = "unit-test-key",
            headers = """{"X-Private":"unit-private"}""", params = """{"top_p":0.85}""",
            tools = true, vision = true, timeout = 29, maxTokens = 123, temperature = 0.65, reasoning = "low")
        assertEquals(p, decodeProfile(JSONObject(p.encode().toString())))
        assertFalse(p.toString().contains("unit-"))
        assertNull(decodeProfile(Profile().encode()).temperature)
    }

    @Test fun interruptedWorkIsNeverResent() {
        val msg = Entry("assistant", "partial", listOf(sample), Phase.RUNNING, activity = listOf("read"))
        val recovered = Chat(entries = listOf(Entry.decode(JSONObject(msg.encode().toString())))).recover()
        assertEquals(Phase.FAILED, recovered.entries.single().phase)
        assertEquals(msg.files, recovered.entries.single().files)
        assertEquals("partial", recovered.entries.single().text)
        assertEquals(recovered, recovered.recover())
    }

    @Test fun historyUsesOnlyRecentCompletePairsWithoutAttachmentData() {
        val history = listOf(Entry("user", "old"), Entry("assistant", "earlier"),
            Entry("user", "question", listOf(sample)), Entry("assistant", "answer"),
            Entry("user", "failed"), Entry("assistant", "timeout", phase = Phase.FAILED))
        val turns = contextTurns(history, 1)
        assertEquals(listOf("user", "assistant"), turns.map { it.role })
        assertTrue(turns[0].text.startsWith("question"))
        assertEquals("answer", turns[1].text)
        assertTrue(turns.all { it.files.isEmpty() })
    }

    @Test fun arithmeticIsDecimalAndBounded() {
        fun calc(x: String, op: String, y: String) = local.execute("calculate",
            JSONObject().put("left", x).put("op", op).put("right", y).toString()).value
        assertEquals("0.3", calc("0.1", "+", "0.2"))
        assertEquals("-15", calc("-5", "*", "3"))
        assertThrows(IllegalArgumentException::class.java) { calc("1E200000", "*", "9") }
        assertThrows(ArithmeticException::class.java) { calc("1", "/", "0") }
        assertThrows(IllegalArgumentException::class.java) { local.execute("external", "{}") }
    }

    @Test fun serviceRequestsLocalFileThenReceivesVerifiedOutcome() {
        MockWebServer().use { server ->
            server.start(java.net.InetAddress.getByName("127.0.0.1"), 0)
            server.enqueue(MockResponse().setBody("""{"choices":[{"finish_reason":"tool_calls","message":{"tool_calls":[{"id":"abc","type":"function","function":{"name":"write_document","arguments":"{\"filename\":\"result.txt\",\"content\":\"test\"}"}}]}}]}"""))
            server.enqueue(MockResponse().setBody("""{"choices":[{"finish_reason":"stop","message":{"content":"done"}}]}"""))
            val p = Profile(baseUrl = "http://127.0.0.1:${server.port}/v1", model = "unit", auth = Auth.NONE, tools = true)
            val published = mutableListOf<ToolResult>()
            val result = runBlocking {
                Agent(local) { error("no file input") }.answer(p, emptyList(), Entry("user", "write"),
                    publish = { published.add(it) }, delta = {})
            }
            assertEquals("done", result)
            assertEquals("result.txt", published.single().artifact?.name)
            assertEquals(2, server.requestCount)
            server.takeRequest()
            val context = JSONObject(server.takeRequest().body.readUtf8()).getJSONArray("messages")
            val message = context.getJSONObject(context.length() - 1)
            assertEquals("tool", message.getString("role"))
            assertEquals("abc", message.getString("tool_call_id"))
            assertTrue(message.getString("content").contains("4 bytes"))
        }
    }

    @Test fun http10EndpointClosingAfterEveryReplyDoesNotLoseTheSecondRequest() {
        MockWebServer().use { server ->
            server.start(java.net.InetAddress.getByName("127.0.0.1"), 0)
            repeat(2) {
                server.enqueue(MockResponse().setStatus("HTTP/1.0 200 OK")
                    .setSocketPolicy(okhttp3.mockwebserver.SocketPolicy.DISCONNECT_AT_END)
                    .setBody("""{"choices":[{"message":{"content":"OK"},"finish_reason":"stop"}]}"""))
            }
            val model = Profile(baseUrl = "http://127.0.0.1:${server.port}/v1", auth = Auth.NONE, model = "test")
            runBlocking {
                ai.universal.agent.net.Gateway.test(model)
                kotlinx.coroutines.delay(90)
                ai.universal.agent.net.Gateway.test(model)
            }
            assertEquals(2, server.requestCount)
        }
    }
}
