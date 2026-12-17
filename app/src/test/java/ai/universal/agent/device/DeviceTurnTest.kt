package ai.universal.agent.device

import ai.universal.agent.*
import ai.universal.agent.data.Entry
import ai.universal.agent.runtime.Agent
import ai.universal.agent.runtime.LocalTools
import ai.universal.agent.runtime.ToolResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.net.InetAddress

class DeviceTurnTest {
    private val app = LaunchTarget("Test", "dev.test.reader")
    private val page = ScreenSnapshot(app.packageName, 6,
        listOf(ScreenNode(1, "Next", listOf("click")), ScreenNode(2, "Find", listOf("input"))))
    private var approved: ScreenSnapshot? = page
    private var opens = 0
    private var actions = 0
    private var reads = 0
    private val port = object : DevicePort {
        override var screenAvailable = true
        override suspend fun chooseAndOpen(suggested: String): LaunchTarget {
            opens++
            if (suggested == "Cancel") throw CancellationException()
            return app
        }
        override suspend fun review(target: LaunchTarget) = approved.also { reads++ }
        override suspend fun confirmAndAct(target: LaunchTarget, screen: ScreenSnapshot, node: ScreenNode,
                                           action: String, text: String): ActResult {
            assertEquals(app, target)
            assertEquals(page, screen)
            actions++
            return ActResult.UNVERIFIED
        }
    }
    private val device = DeviceTurn(port)
    private suspend fun open() = device.execute("open_app", JSONObject().put("app", "Test"))
    private suspend fun preview() = device.execute("read_screen", JSONObject())
    private suspend fun act(revision: Int, id: Int = 1, op: String = "click", value: String = "") =
        device.execute("act_on_screen", JSONObject().put("revision", revision).put("id", id)
            .put("action", op).put("text", value))

    @Test fun screenToolsRequireALiveServiceAndAnOpenedApp() = runBlocking {
        port.screenAvailable = false
        assertEquals(listOf("open_app"), DeviceTurn(port).specs.map { it.name })
        port.screenAvailable = true
        preview()
        act(1)
        open()
        open()
        port.screenAvailable = false
        preview()
        assertEquals(1, opens)
        assertEquals(0, reads)
        assertEquals(0, actions)
    }

    @Test fun approvalsAreSingleUseAndBoundToTheLastSharedRevision() = runBlocking {
        open()
        preview()
        preview()
        act(1)
        act(2)
        assertEquals(0, actions)
        val shared = preview()
        assertEquals(3, JSONObject(shared.value).getInt("revision"))
        assertFalse(shared.description.contains("Next"))
        assertFalse(shared.value.contains(app.packageName))
        assertFalse(shared.value.contains("path"))
        assertTrue(act(3).description.contains("未核实"))
        act(3)
        assertEquals(1, actions)
    }

    @Test fun failedReadInvalidatesAnOlderPreview() = runBlocking {
        open()
        preview()
        approved = null
        preview()
        act(1)
        approved = page.copy(packageName = "org.other")
        preview()
        act(2)
        assertEquals(0, actions)
    }

    @Test fun invalidToolInputsNeverReachAndroid() = runBlocking {
        device.execute("open_app", JSONObject().put("app", "X").put("uri","https://example.org"))
        device.execute("open_app", JSONObject().put("app", "X\u202Eapp"))
        assertEquals(0, opens)
        open()
        preview()
        act(1, 2, "input", "123456")
        preview()
        act(2, 1, "input", "hello")
        preview()
        act(3, 8)
        preview()
        act(4, 1, "click", "unexpected")
        assertEquals(0, actions)
        preview()
        val receipt = act(5, 2, "input", "apple")
        assertFalse(receipt.description.contains("apple"))
        assertEquals(1, actions)
    }

    @Test fun denialPropagatesCancellationWithoutGrantingAccess() {
        assertThrows(CancellationException::class.java) {
            runBlocking { device.execute("open_app", JSONObject().put("app", "Cancel")) }
        }
        assertFalse(device.hasOpenedApp)
    }

    @Test fun gatewayKeepsMemoryOutOfHistoryAndAuditsDeviceStepsWithoutScreenText() {
        MockWebServer().use { server ->
            server.start(InetAddress.getByName("127.0.0.1"), 0)
            fun enqueue(name: String, args: String) {
                val f = JSONObject().put("name", name).put("arguments", args)
                val call = JSONObject().put("id", name).put("type", "function").put("function", f)
                server.enqueue(MockResponse().setBody(
                    """{"choices":[{"finish_reason":"tool_calls","message":{"tool_calls":[$call]}}]}"""))
            }
            enqueue("open_app", """{"app":"Test"}""")
            enqueue("read_screen", "{}")
            enqueue("act_on_screen", """{"revision":1,"id":1,"action":"click"}""")
            server.enqueue(MockResponse().setBody("""{"choices":[{"finish_reason":"stop","message":{"content":"ok"}}]}"""))
            val profile = Profile(baseUrl = "http://127.0.0.1:${server.port}/v1",
                auth = Auth.NONE, tools = true, model = "unit")
            val receipts = mutableListOf<ToolResult>()
            val original = Entry("user", "open")
            val result = runBlocking {
                Agent(LocalTools { _, _ -> error("unexpected") }) { error("unexpected") }.answer(
                    profile, emptyList(), original, "preference\n", device, { receipts.add(it) }, {})
            }
            assertEquals("ok", result)
            assertEquals(1, actions)
            assertEquals(3, receipts.size)
            assertTrue(receipts.none { it.description.contains("Next") })
            assertEquals("open", original.text)
            val payload = JSONObject(server.takeRequest().body.readUtf8())
            assertEquals("preference\nopen",payload.getJSONArray("messages").getJSONObject(1).getString("content"))
            server.takeRequest()
            assertTrue(server.takeRequest().body.readUtf8().contains("Next"))
            assertTrue(server.takeRequest().body.readUtf8().contains("Outcome unknown"))
        }
    }
}
