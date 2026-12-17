package ai.universal.agent.net

import ai.universal.agent.Access
import ai.universal.agent.BuildConfig
import ai.universal.agent.Profile
import ai.universal.agent.Protocol
import ai.universal.agent.Protocol.CHAT
import ai.universal.agent.Protocol.MESSAGES
import ai.universal.agent.Protocol.RESPONSES
import ai.universal.agent.ToolSpec
import ai.universal.agent.Turn
import ai.universal.agent.inferenceUrl
import ai.universal.agent.localCatalogFirst
import ai.universal.agent.noCatalogProbe
import kotlinx.coroutines.runBlocking
import okhttp3.Request
import okhttp3.ResponseBody.Companion.toResponseBody
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** No sockets. Expectations are independent of the URL and credential rules in ProviderRoutes. */
class ProviderWireTest {
    private data class Route(
        val access: Access, val host: String, val base: String, val messages: String? = null,
        val responses: String? = base, val catalog: String = base
    )

    private val routes = listOf(
        Route(Access.MINIMAX_PLAN, "api.minimax.cn", "/v1", "/anthropic/v1"),
        Route(Access.QWEN_PLAN, "token-plan.maas.qianwenaiapi.com", "/compatible-mode/v1", "/apps/anthropic/v1"),
        Route(Access.BAILIAN_PLAN, "token-plan.cn-beijing.maas.aliyuncs.com", "/compatible-mode/v1", "/apps/anthropic/v1"),
        Route(Access.BAILIAN_CODING, "coding.dashscope.aliyuncs.com", "/v1", "/apps/anthropic/v1", null),
        Route(Access.GLM_PLAN, "open.bigmodel.cn", "/api/coding/paas/v4", "/api/anthropic/v1", "/api/v1"),
        Route(Access.ARK_AGENT, "ark.cn-beijing.volces.com", "/api/plan/v3", "/api/plan/v1"),
        Route(Access.ARK_CODING, "ark.cn-beijing.volces.com", "/api/coding/v3", "/api/coding/v1"),
        Route(Access.KIMI_CODE, "api.kimi.com", "/coding/v1", "/coding/v1"),
        Route(Access.MIMO_PLAN, "token-plan-cn.xiaomimimo.com", "/v1", "/anthropic/v1"),
        Route(Access.TENCENT_CODING, "api.lkeap.cloud.tencent.com", "/coding/v3", responses = null),
        Route(Access.TENCENT_PLAN, "tokenhub.tencentmaas.com", "/plan/v3", "/plan/anthropic/v1"),
        Route(Access.TENCENT_TEAM, "tokenhub.tencentmaas.com", "/plan/v3", "/plan/anthropic/v1"),
        Route(Access.SPARK_CODING, "maas-coding-api.cn-huabei-1.xf-yun.com", "/v2", "/anthropic/v1", "/v1"),
        Route(Access.BAIDU_CODING, "qianfan.baidubce.com", "/v2/coding", "/anthropic/coding/v1", null),
        Route(Access.SPARK_PLAN, "maas-token-api.cn-huabei-1.xf-yun.com", "/v2", "/anthropic/v1", "/v1"),
        Route(Access.BAIDU_PLAN, "qianfan.baidubce.com", "/v2/tokenplan/personal", "/anthropic/tokenplan/personal/v1", null),
        Route(Access.BAIDU_TEAM, "qianfan.baidubce.com", "/v2/tokenplan/team", "/anthropic/tokenplan/team/v1", null),
        Route(Access.DEEPSEEK, "api.deepseek.com", "", "/anthropic/v1"),
        Route(Access.GLM, "open.bigmodel.cn", "/api/paas/v4", "/api/anthropic/v1", "/api/v1"),
        Route(Access.MIMO, "api.xiaomimimo.com", "/v1", "/anthropic/v1"),
        Route(Access.QWEN, "maas.qianwenaiapi.com", "/compatible-mode/v1", "/apps/anthropic/v1"),
        Route(Access.BAILIAN, "dashscope.aliyuncs.com", "/compatible-mode/v1", "/apps/anthropic/v1"),
        Route(Access.ARK, "ark.cn-beijing.volces.com", "/api/v3", "/api/compatible/v1"),
        Route(Access.MINIMAX, "api.minimax.cn", "/v1", "/anthropic/v1"),
        Route(Access.KIMI, "api.moonshot.cn", "/v1", "/anthropic/v1"),
        Route(Access.TOKENHUB, "tokenhub.tencentmaas.com", "/v1", "/v1"),
        Route(Access.SPARK, "maas-api.cn-huabei-1.xf-yun.com", "/v2", "/anthropic/v1", "/v1"),
        Route(Access.BAIDU, "qianfan.baidubce.com", "/v2", "/anthropic/v1"),
        Route(Access.OPENAI, "api.openai.com", "/v1"),
        Route(Access.ANTHROPIC, "api.anthropic.com", "/v1", "/v1", null),
        Route(Access.GEMINI, "generativelanguage.googleapis.com", "/v1beta/openai", responses = null, catalog = "/v1beta")
    )
    private val keyMessages = setOf(Access.ANTHROPIC, Access.KIMI_CODE, Access.TOKENHUB, Access.TENCENT_PLAN,
        Access.BAIDU, Access.BAIDU_PLAN, Access.BAIDU_TEAM, Access.SPARK, Access.SPARK_PLAN,
        Access.TENCENT_TEAM, Access.BAIDU_CODING, Access.SPARK_CODING)

    private fun checkHeaders(request: Request, key: String, auth: String, version: String?) {
        val label = request.url.toString()
        for (name in listOf("Authorization", "X-API-Key", "x-goog-api-key", "api-key")) {
            val value = if (name == "Authorization") "Bearer $key" else key
            assertEquals("$label $name", if (name == auth) listOf(value) else emptyList<String>(), request.headers(name))
        }
        assertEquals(label, version, request.header("anthropic-version"))
        assertEquals(label, "UniversalAgent/${BuildConfig.VERSION_NAME} (Android)", request.header("User-Agent"))
        assertFalse(label.contains(key))
    }

    @Test fun everyActiveTemplateUsesItsOwnBillingAndProtocolRoute() {
        assertEquals(Access.entries.toSet() - Access.HUNYUAN, routes.map { it.access }.toSet())
        for ((access, host, base, messages, responses) in routes) {
            val paths = buildMap<Protocol, String> {
                if (access != Access.ANTHROPIC) put(CHAT, "$base/chat/completions")
                if (responses != null) put(RESPONSES, "$responses/responses")
                if (messages != null) put(MESSAGES, "$messages/messages")
            }
            assertEquals(access.name, paths.keys, access.protocols.toSet())
            assertEquals(access.name, "https://$host$base", access.fresh().baseUrl)
            for ((protocol, path) in paths) {
                val profile = access.fresh().copy(protocol = protocol, apiKey = "fixture-$access")
                val url = "https://$host$path"
                val version = when {
                    access == Access.ANTHROPIC -> "2026-10-21"
                    protocol != MESSAGES || access in setOf(Access.SPARK, Access.SPARK_PLAN, Access.SPARK_CODING) -> null
                    else -> "2023-06-01"
                }
                val auth = if (protocol == MESSAGES && access in keyMessages) "X-API-Key" else "Authorization"
                val adapter = when (protocol) {
                    CHAT -> ChatAdapter
                    RESPONSES -> ResponsesAdapter
                    MESSAGES -> MessagesAdapter
                }
                assertEquals(url, profile.inferenceUrl)
                for (stream in listOf(true, false)) {
                    val req = Gateway.buildRequest(profile.copy(stream = stream), adapter.path, JSONObject())
                    assertEquals(url, req.url.toString())
                    assertEquals("POST", req.method)
                    assertEquals("application/json", req.body!!.contentType().toString().substringBefore(';'))
                    assertEquals(if (stream) "text/event-stream" else null, req.header("Accept"))
                    checkHeaders(req, profile.apiKey, auth, version)
                }
            }
        }
    }

    @Test fun listRequestsIgnoreInferenceOverridesAndNeverUseTheInferenceOnlyCredential() {
        // Also exercise request construction for offline-only catalogs, without probing the service.
        for (route in routes) for (protocol in route.access.protocols) {
            val access = route.access
            val profile = access.fresh().copy(apiKey = "fixture-$access", protocol = protocol)
            val req = Gateway.buildRequest(profile, "models", null)
            assertEquals("https://${route.host}${route.catalog}/models", req.url.toString())
            assertEquals("GET", req.method)
            assertNull(req.body)
            assertNull(req.header("Accept"))
            val auth = when (access) {
                Access.GEMINI -> "x-goog-api-key"
                Access.ANTHROPIC -> "X-API-Key"
                else -> "Authorization"
            }
            checkHeaders(req, profile.apiKey, auth, if (access == Access.ANTHROPIC) "2026-10-21" else null)
        }
        val gemini = Access.GEMINI.fresh().copy(apiKey = "fixture")
        val paged = Gateway.buildRequest(gemini, "models", null, mapOf("pageToken" to "a+b&x=y"))
        assertEquals("a+b&x=y", paged.url.queryParameter("pageToken"))
        assertEquals(setOf("pageToken"), paged.url.queryParameterNames)
        val ds = Access.DEEPSEEK.fresh().copy(protocol = MESSAGES, apiKey = "fixture")
        assertEquals("https://api.deepseek.com/user/balance", Gateway.buildRequest(ds, "user/balance", null).url.toString())
    }

    @Test fun plansPreferLocalCatalogsAndUnconfirmedDiscoveryRoutesRemainOffline() {
        for (access in Access.entries.filter { it.plan }) assertTrue(access.name, access.localCatalogFirst)
        for (access in listOf(Access.ARK_AGENT, Access.ARK_CODING, Access.BAIDU_PLAN, Access.BAIDU_TEAM,
            Access.BAILIAN_CODING, Access.GLM_PLAN, Access.MIMO_PLAN, Access.SPARK_PLAN,
            Access.TENCENT_CODING, Access.TENCENT_PLAN, Access.TENCENT_TEAM, Access.SPARK_CODING, Access.BAIDU_CODING)) {
            assertTrue(access.name, access.noCatalogProbe)
        }
    }

    @Test fun templateHeadersCannotSpoofClientsOrOverrideTheSelectedCredential() {
        val profile = Access.KIMI_CODE.fresh().copy(protocol = MESSAGES, apiKey = "fixture")
        Gateway.validate(profile, requireModel = false)
        for (header in listOf("uSer-AgEnt", "API-Key", "X-client-name", "x-goog-api-key", "ANTHROPIC-Version",
            "authorization", "X-Api-Key", "Host", "Accept", "Content-Type")) {
            assertThrows(header, IllegalArgumentException::class.java) {
                Gateway.validate(profile.copy(headers = obj(header to "other").toString()), requireModel = false)
            }
        }
    }

    private val turns = listOf(Turn("user", "time"))
    private val tools = listOf(ToolSpec("clock", "Read the time", """{"type":"object","properties":{}}"""))
    private val chatCall = """[{"id":"t","index":0,"type":"function","function":{"name":"clock","arguments":"{}"}}]"""
    private val responseCall = """{"type":"function_call","id":"fc","call_id":"t","name":"clock","arguments":"{}","status":"completed"}"""
    private val ark = listOf(Access.ARK, Access.ARK_AGENT, Access.ARK_CODING)

    private fun sse(vararg frames: String) = frames.joinToString("") { "data: $it\n\n" }

    private fun followUp(adapter: Adapter, profile: Profile, reply: String): JSONObject {
        val body = adapter.payload(profile, turns, tools)
        val step = adapter.decoderFor(profile) { error("private reasoning reached the UI") }.read(reply.toResponseBody())
        assertEquals(listOf(FunctionCall("t", "clock", "{}")), step.calls)
        adapter.append(body, FollowUp(step.replay, listOf(ToolAnswer("t", "12:00"))))
        return body
    }

    @Test fun arkChatReplaysOpaqueFieldAndSummaryOnlyWithTheirOwnToolCall() {
        val stream = sse(
            """{"choices":[{"delta":{"reasoning_content":"brief"}}]}""",
            """{"choices":[{"delta":{"encrypted_content":"opaque"}}]}""",
            """{"choices":[{"delta":{"tool_calls":$chatCall},"finish_reason":"tool_calls"}]}"""
        )
        val json = """{"choices":[{"message":{"encrypted_content":"opaque","reasoning_content":"brief",
            "tool_calls":$chatCall},"finish_reason":"tool_calls"}]}"""
        for (access in ark) for (reply in listOf(stream, json)) {
            val p = access.fresh().copy(protocol = CHAT, tools = true)
            val history = followUp(ChatAdapter, p, reply).getJSONArray("messages")
            val assistant = history.getJSONObject(history.length() - 2)
            assertEquals("opaque", assistant.getString("encrypted_content"))
            assertEquals("brief", assistant.getString("reasoning_content"))
            assertEquals("t", assistant.getJSONArray("tool_calls").getJSONObject(0).getString("id"))
            assertEquals("t", history.getJSONObject(history.length() - 1).getString("tool_call_id"))
            assertFalse(ChatAdapter.payload(p, turns, tools).toString().contains("opaque"))
        }
        val ordinary = followUp(ChatAdapter, Access.KIMI.fresh().copy(tools = true), stream)
        assertFalse(ordinary.toString().contains("encrypted_content"))
    }

    private fun reason(id: String, cipher: String?) =
        obj("type" to "reasoning", "id" to id, "encrypted_content" to (cipher ?: JSONObject.NULL))

    private fun itemEvent(phase: String, index: Int, item: Any) =
        """{"type":"response.output_item.$phase","output_index":$index,"item":$item}"""

    private fun completed(items: String) =
        """{"type":"response.completed","response":{"status":"completed","output":[$items]}}"""

    @Test fun arkResponsesAssociateEachCipherWithTheMatchingItemEvenWhenItsIndexChanges() {
        for (access in ark) {
            val profile = access.fresh().copy(protocol = RESPONSES, tools = true)
            val data = sse(
                itemEvent("added", 0, reason("r1", "from-added")),
                itemEvent("done", 0, reason("r1", null)),
                itemEvent("done", 1, reason("r2", "from-done")),
                itemEvent("added", 2, reason("r3", null)),
                itemEvent("done", 3, responseCall),
                completed("""${reason("r2", null)},${reason("r3", "from-completed")},${reason("r1", null)},$responseCall""")
            )
            val body = followUp(ResponsesAdapter, profile, data)
            assertFalse(body.getBoolean("store"))
            assertEquals("reasoning.encrypted_content", body.getJSONArray("include").getString(0))
            val input = body.getJSONArray("input")
            val start = input.length() - 5
            listOf("r2" to "from-done", "r3" to "from-completed", "r1" to "from-added").forEachIndexed { i, pair ->
                val item = input.getJSONObject(start + i)
                assertEquals(pair.first, item.getString("id"))
                assertEquals(pair.second, item.getString("encrypted_content"))
            }
            assertEquals("function_call", input.getJSONObject(start + 3).getString("type"))
            assertEquals("function_call_output", input.getJSONObject(start + 4).getString("type"))
            assertEquals("t", input.getJSONObject(start + 4).getString("call_id"))
        }
    }

    private fun rejectBeforeExecution(adapter: Adapter, profile: Profile, reply: String) {
        var calls = 0
        assertThrows(ModelError::class.java) {
            runBlocking {
                ToolLoop(setOf("clock")) { _, _ -> calls++; "unexpected" }.run<List<JSONObject>>({}) { emit, _ ->
                    adapter.decoderFor(profile, emit).read(reply.toResponseBody())
                }
            }
        }
        assertEquals(0, calls)
    }

    @Test fun provisionalCallsAndConflictingCiphertextsCannotTriggerTools() {
        val p = Access.ARK_AGENT.fresh().copy(protocol = RESPONSES, tools = true)
        val done = itemEvent("done", 1, responseCall)
        for (end in listOf("[DONE]", """{"type":"response.incomplete"}""", """{"type":"response.cancelled"}""",
            """{"type":"response.failed"}""", completed(responseCall.replace("completed", "in_progress")))) {
            rejectBeforeExecution(ResponsesAdapter, p, sse(done, end))
        }
        rejectBeforeExecution(ResponsesAdapter, p, sse(done))
        rejectBeforeExecution(ResponsesAdapter, p, sse(
            itemEvent("added", 0, reason("r", "first")), done, completed("""${reason("r", "other")},$responseCall""")
        ))
        val partial = """{"choices":[{"delta":{"tool_calls":$chatCall}}]}"""
        val first = """{"choices":[{"delta":{"encrypted_content":"first"}}]}"""
        rejectBeforeExecution(ChatAdapter, p.copy(protocol = CHAT), sse(first, partial))
        rejectBeforeExecution(ChatAdapter, p.copy(protocol = CHAT), sse(first, partial,
            first.replace("first", "other"), """{"choices":[{"delta":{},"finish_reason":"tool_calls"}]}"""))
    }

    @Test fun kimiResponsesUseTypedMessagesAndReplaySummaryEvenWithoutCiphertext() {
        for ((access, model) in listOf(Access.KIMI to "kimi-k3.1-pro", Access.KIMI_CODE to "k3.1-pro")) {
            val p = access.fresh().copy(protocol = RESPONSES, tools = true, model = model, reasoning = "high")
            val summary = """{"type":"reasoning","id":"r","encrypted_content":null,"summary":[{"type":"summary_text","text":"brief"}]}"""
            val body = followUp(ResponsesAdapter, p, sse(completed("$summary,$responseCall")))
            assertFalse(body.has("include"))
            assertFalse(body.has("store"))
            assertEquals("high", body.getJSONObject("reasoning").getString("effort"))
            val input = body.getJSONArray("input")
            assertEquals(5, input.length())
            assertEquals(listOf("message", "message", "reasoning", "function_call", "function_call_output"),
                List(input.length()) { input.getJSONObject(it).getString("type") })
            assertEquals("brief", input.getJSONObject(2).getJSONArray("summary").getJSONObject(0).getString("text"))
            assertEquals("12:00", input.getJSONObject(4).getString("output"))
        }
    }

    @Test fun unsignedThinkingIsAcceptedOnlyForKnownCompatibilityRoutes() {
        val reply = """{"type":"message","role":"assistant","stop_reason":"tool_use","content":[
            {"type":"thinking","thinking":"private"},
            {"type":"tool_use","id":"t","name":"clock","input":{}}]}"""
        val compatible = Access.MINIMAX.fresh().copy(protocol = MESSAGES, tools = true)
        val messages = followUp(MessagesAdapter, compatible, reply).getJSONArray("messages")
        val blocks = messages.getJSONObject(messages.length() - 2).getJSONArray("content")
        assertEquals("private", blocks.getJSONObject(0).getString("thinking"))
        assertEquals("tool_use", blocks.getJSONObject(1).getString("type"))
        val claude = Access.ANTHROPIC.fresh().copy(tools = true)
        rejectBeforeExecution(MessagesAdapter, claude, reply)
        rejectBeforeExecution(MessagesAdapter, Access.ARK.fresh().copy(protocol = MESSAGES, tools = true), reply)
        rejectBeforeExecution(MessagesAdapter, Access.KIMI.fresh().copy(protocol = MESSAGES, tools = true), reply)
        followUp(MessagesAdapter, Access.SPARK.fresh().copy(protocol = MESSAGES, tools = true), reply)
        rejectBeforeExecution(MessagesAdapter, Profile(protocol = MESSAGES, tools = true), reply)
        val signed = reply.replace("\"private\"", "\"private\",\"signature\":\"opaque\"")
        val replay = followUp(MessagesAdapter, claude, signed).getJSONArray("messages")
        assertEquals("opaque", replay.getJSONObject(replay.length() - 2).getJSONArray("content")
            .getJSONObject(0).getString("signature"))
    }

    @Test fun deepSeekMessagesForceThinkingOffOnlyDuringToolUseOrWhenExplicitlyDisabled() {
        val profile = Access.DEEPSEEK.fresh().copy(protocol = MESSAGES, model = "deepseek-flash", reasoning = "high")
        val withTools = MessagesAdapter.payload(profile.copy(tools = true), turns, tools)
        assertEquals("clock", withTools.getJSONArray("tools").getJSONObject(0).getString("name"))
        val manual = MessagesAdapter.payload(profile.copy(reasoning = "none"), turns, emptyList())
        for (body in listOf(withTools, manual)) {
            assertEquals("disabled", body.getJSONObject("thinking").getString("type"))
            assertFalse(body.has("output_config"))
            assertFalse(body.has("reasoning_effort"))
        }
        val plain = MessagesAdapter.payload(profile, turns, emptyList())
        assertEquals("enabled", plain.getJSONObject("thinking").getString("type"))
        assertEquals("high", plain.getJSONObject("output_config").getString("effort"))
    }
}
