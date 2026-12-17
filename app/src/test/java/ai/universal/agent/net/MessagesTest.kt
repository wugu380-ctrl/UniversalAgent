package ai.universal.agent.net

import ai.universal.agent.*
import java.net.InetAddress
import kotlinx.coroutines.runBlocking
import okhttp3.ResponseBody.Companion.toResponseBody
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class MessagesTest {
    private val profile = Profile(protocol = Protocol.MESSAGES, model = "example", auth = Auth.API_KEY,
        apiKey = "local-only", tools = true)
    private val prompt = listOf(Turn("user", "hello"))
    private val tools = listOf(ToolSpec("clock", "Time", """{"type":"object","properties":{}}"""))
    private val start = """{"type":"message_start","message":{"role":"assistant","type":"message","usage":{"input_tokens":9}}}"""
    private val stop = """{"type":"message_stop"}"""
    private val beginCall = """{"type":"content_block_start","index":0,"content_block":{"type":"tool_use","id":"call-a","name":"clock","input":{}}}"""
    private val blockStop = """{"type":"content_block_stop","index":0}"""
    private val reason = """{"type":"message_delta","delta":{"stop_reason":"tool_use"},"usage":{"output_tokens":1}}"""

    private fun sse(vararg frames: String) = frames.joinToString("") { "data: $it\n\n" }

    @Test fun multimodalSourcesAndToolSchemaUseMessagesFormat() {
        val files = listOf(InputFile("name.jpg", "image/jpeg", dataUrl = "data:image/jpeg;base64,AA=="),
            InputFile("name.pdf", "application/pdf", dataUrl = "data:application/pdf;base64,AQ=="),
            InputFile("name.txt", "text/plain", text = "untrusted-document"))
        val request = MessagesAdapter.payload(profile.copy(vision = true, pdf = true, reasoning = "medium"),
            listOf(Turn("system", "guide"), Turn("user", "describe", files)), tools)
        assertTrue(request.str("system").contains("guide"))
        assertFalse(request.str("system").contains("untrusted-document"))
        assertEquals(4096, request.getInt("max_tokens"))
        assertEquals("medium", request.getJSONObject("output_config").str("effort"))
        val messages = request.getJSONArray("messages")
        assertEquals(1, messages.length())
        val parts = messages.getJSONObject(0).getJSONArray("content")
        assertEquals("image", parts.getJSONObject(0).str("type"))
        assertEquals("AA==", parts.getJSONObject(0).getJSONObject("source").str("data"))
        assertEquals("document", parts.getJSONObject(1).str("type"))
        assertEquals("application/pdf", parts.getJSONObject(1).getJSONObject("source").str("media_type"))
        assertTrue(parts.getJSONObject(2).str("text").contains("untrusted-document"))
        val tool = request.getJSONArray("tools").getJSONObject(0)
        assertEquals("clock", tool.str("name"))
        assertEquals("object", tool.getJSONObject("input_schema").str("type"))
    }

    @Test fun explicitMaxTokensAndUnsupportedFiles() {
        assertEquals(217, MessagesAdapter.payload(profile.copy(maxTokens = 217), prompt, tools).getInt("max_tokens"))
        val custom = profile.copy(params = """{"max_tokens":333}""")
        assertEquals(333, MessagesAdapter.payload(custom, prompt, tools).getInt("max_tokens"))
        assertThrows(IllegalArgumentException::class.java) { MessagesAdapter.image("data:image/svg+xml;base64,AA==") }
        assertThrows(IllegalArgumentException::class.java) { MessagesAdapter.pdf("invalid", "data:application/pdf;base64,") }
    }

    @Test fun streamAssemblesSignedBlocksAndParallelToolsBeforeSingleFollowUp() {
        val frames = sse(start,
            """{"type":"ping"}""",
            """{"type":"content_block_start","index":0,"content_block":{"type":"thinking","thinking":""}}""",
            """{"type":"content_block_delta","index":0,"delta":{"type":"thinking_delta","thinking":"opaque"}}""",
            """{"type":"content_block_delta","index":0,"delta":{"type":"signature_delta","signature":"signed"}}""",
            blockStop,
            """{"type":"content_block_start","index":1,"content_block":{"type":"text","text":""}}""",
            """{"type":"content_block_delta","index":1,"delta":{"type":"text_delta","text":"开始"}}""",
            """{"type":"content_block_stop","index":1}""",
            """{"type":"content_block_start","index":2,"content_block":{"type":"tool_use","id":"one","name":"clock","input":{}}}""",
            """{"type":"content_block_delta","index":2,"delta":{"type":"input_json_delta","partial_json":"{"}}""",
            """{"type":"content_block_delta","index":2,"delta":{"type":"input_json_delta","partial_json":"}"}}""",
            """{"type":"content_block_stop","index":2}""",
            """{"type":"content_block_start","index":3,"content_block":{"type":"tool_use","id":"two","name":"clock","input":{}}}""",
            """{"type":"content_block_stop","index":3}""",
            reason, stop)
        MockWebServer().use { server ->
            server.start(InetAddress.getByName("127.0.0.1"), 0)
            server.enqueue(MockResponse().setHeader("Content-Type", "text/event-stream").setChunkedBody(frames, 5))
            server.enqueue(MockResponse().setBody("""{"type":"message","role":"assistant","content":[{"type":"text","text":"完成"}],"stop_reason":"end_turn"}"""))
            val local = profile.copy(baseUrl = "http://127.0.0.1:${server.port}/v1")
            val visible = StringBuilder()
            var count = 0
            val answer = runBlocking {
                Gateway.run(local, prompt, tools, { name, args ->
                    assertEquals("clock", name)
                    assertEquals("{}", args)
                    (++count).toString()
                }) { visible.append(it) }
            }
            assertEquals("开始\n\n完成", answer)
            assertEquals(answer, visible.toString())
            assertEquals(2, count)
            val req = server.takeRequest()
            assertEquals("/v1/messages", req.path)
            assertEquals("local-only", req.getHeader("X-API-Key"))
            val next = JSONObject(server.takeRequest().body.readUtf8()).getJSONArray("messages")
            assertEquals(3, next.length())
            val replay = next.getJSONObject(1)
            assertEquals("assistant", replay.str("role"))
            assertEquals("signed", replay.getJSONArray("content").getJSONObject(0).str("signature"))
            val user = next.getJSONObject(2)
            assertEquals("user", user.str("role"))
            val results = user.getJSONArray("content")
            assertEquals(2, results.length())
            assertEquals("tool_result", results.getJSONObject(0).str("type"))
            assertEquals("one", results.getJSONObject(0).str("tool_use_id"))
            assertEquals("two", results.getJSONObject(1).str("tool_use_id"))
            assertEquals("2", results.getJSONObject(1).str("content"))
        }
    }

    @Test fun nonStreamingToolCallsRetainStructuredArguments() {
        val reply = """{"type":"message","role":"assistant","stop_reason":"tool_use","content":[
            {"type":"redacted_thinking","data":"opaque"},
            {"type":"tool_use","name":"clock","id":"t","input":{"offset":8}}]}"""
        val step = MessagesDecoder { error("no visible text") }.read(reply.toResponseBody())
        assertEquals(8, JSONObject(step.calls.single().arguments).getInt("offset"))
        assertEquals("opaque", step.replay.single().getJSONArray("content").getJSONObject(0).str("data"))
    }

    @Test fun toolRequiresCompletedMessageAndAllMatchingBlockBoundaries() {
        listOf(sse(start, beginCall, blockStop, reason),
            sse(start, beginCall, reason, stop),
            sse(start, beginCall, blockStop, stop),
            sse(start, beginCall, blockStop, reason.replace("tool_use","end_turn"), stop),
            sse(start, beginCall, blockStop, reason.replace("tool_use","max_tokens"), stop),
            sse(start, beginCall, blockStop, """{"type":"error","error":{"message":"private"}}""", stop),
            """{"type":"message","role":"user","stop_reason":"tool_use","content":[]}"""
        ).forEach { raw ->
            val failure = assertThrows(ModelError::class.java) { MessagesDecoder {}.read(raw.toResponseBody()) }
            assertFalse(failure.message.orEmpty().contains("private"))
        }
    }
}
