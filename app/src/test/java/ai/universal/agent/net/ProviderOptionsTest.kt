package ai.universal.agent.net

import ai.universal.agent.*
import ai.universal.agent.models.ModelForm
import org.junit.Assert.*
import org.junit.Test
import org.json.JSONObject

class ProviderOptionsTest {
    private fun profile(access: Access, model: String, key: String = "fixture") =
        access.fresh().copy(model = model, apiKey = key)
    private fun reject(profile: Profile, withModel: Boolean = true) {
        assertThrows(IllegalArgumentException::class.java) { Gateway.validate(profile, withModel) }
    }
    private fun payload(p: Profile): JSONObject {
        Gateway.validate(p)
        val adapter = when (p.protocol) {
            Protocol.CHAT -> ChatAdapter
            Protocol.MESSAGES -> MessagesAdapter
            Protocol.RESPONSES -> ResponsesAdapter
        }
        return adapter.payload(p, listOf(Turn("user", "hello")), emptyList())
    }

    @Test fun everyTemplateBuildsRealisticPayloadWithoutStartingANetworkCall() {
        val routes = Access.entries.filter { it.listModels }
        assertEquals(31, routes.size)
        assertEquals(17, routes.count { it.plan })
        assertEquals(82, routes.sumOf { it.protocols.size })
        for (a in routes) for (protocol in a.protocols) {
            val key = when (a) {
                Access.QWEN_PLAN, Access.BAILIAN_PLAN, Access.BAILIAN_CODING, Access.TENCENT_CODING -> "sk-sp-fixture"
                Access.TENCENT_PLAN, Access.TENCENT_TEAM -> "sk-tp-fixture"
                Access.MIMO_PLAN -> "ttp-fixture"
                else -> "fixture"
            }
            val p = profile(a, a.referenceIds.first(), key).copy(protocol = protocol, maxTokens = 512)
            val body = payload(p)
            assertEquals(p.model, body.getString("model"))
            assertEquals(1, listOf("max_output_tokens", "max_tokens", "max_completion_tokens").count { body.has(it) })
            assertFalse(body.toString().contains(key))
        }
    }

    @Test fun wrongProductIsRejectedBeforeOnlineDiscoveryAndCustomGatewaysRemainCustom() {
        val base = profile(Access.OPENAI, "select-later")
        for (key in listOf("sk-sp-fixture", "tp-fixture", "ttp-fixture", "sk-tp-fixture")) {
            reject(base.copy(apiKey = key, model = ""), false)
            Gateway.validate(Profile(baseUrl = "https://gateway.example/v1", apiKey = key, model = "test"))
        }
        Gateway.validate(profile(Access.MIMO_PLAN, "mimo-v2.6-pro", "ttp-fixture"))
        Gateway.validate(profile(Access.TENCENT_TEAM, "auto", "enterprise-fixture"))
    }

    @Test fun planAcceptanceIsSessionOnlyAndBoundToAnUnchangedConfiguration() {
        val p = profile(Access.QWEN_PLAN, "auto", "sk-sp-fixture")
        val other = p.copy(id = "other")
        val gate = PlanChecks()
        assertFalse(gate.required(null))
        assertFalse(gate.required(profile(Access.QWEN, "qwen4-max")))
        assertTrue(gate.required(p))
        assertFalse(gate.accept(p, p.copy(model = "qwen4-max")))
        assertTrue(gate.required(p))
        assertTrue(gate.accept(p, p))
        assertFalse(gate.required(p))
        assertTrue(gate.required(other))
        gate.invalidate(p.id)
        assertTrue(gate.required(p))
        gate.accept(other, other)
        gate.clear()
        assertTrue(gate.required(other))
        for (a in Access.entries.filter { it.codingOnly }) {
            assertTrue(a.name, a.localTestOnly && a.noCatalogProbe && a.requiresClientApproval)
        }
    }

    @Test fun discoveryMetadataSurvivesProtocolChangesAndKnownSpecialistsCannotBypassThePicker() {
        val ordinary = profile(Access.BAIDU, "new-profile")
        val row = CatalogModel(ordinary.model, access = Access.BAIDU, endpoints = listOf("/v2/responses"))
        val selected = row.select(ordinary)
        assertEquals(Protocol.RESPONSES, selected.protocol)
        assertEquals(ordinary.catalogProtocol, selected.catalogProtocol)
        assertThrows(IllegalArgumentException::class.java) { row.validateChoice(ordinary) }
        reject(profile(Access.QWEN, "qwen-image-3.0-pro"))
        reject(profile(Access.OPENAI, "text-embedding-3-small"))
        Gateway.validate(ordinary)
        val custom = Profile(baseUrl = "https://example.org/v1", apiKey = "fixture", model = "my-image-assistant")
        Gateway.validate(custom)
        assertNotEquals(custom.catalogProtocol, custom.copy(protocol = Protocol.MESSAGES).catalogProtocol)
    }

    @Test fun qwenRejectsAmbiguousThinkingBudgetAndInvalidRanges() {
        val p = profile(Access.QWEN_PLAN, "qwen4-max", "sk-sp-fixture")
        val field = """{"thinking_budget":256}"""
        Gateway.validate(p.copy(params = field))
        reject(p.copy(model = "auto", params = field))
        reject(p.copy(model = "auto", protocol = Protocol.MESSAGES, params = """{"thinking":{"budget_tokens":256}}"""))
        reject(p.copy(reasoning = "high", params = field))
        reject(p.copy(params = """{"thinking_budget":32,"reasoning_effort":"low"}"""))
        reject(p.copy(params = """{"thinking_budget":0}"""))
        reject(p.copy(params = """{"thinking_budget":262145}"""))
        Gateway.validate(p.copy(model = "qwen3.8-flash", params = """{"thinking_budget":0}"""))
        reject(p.copy(params = """{"thinking_budget":1.5}"""))
    }

    @Test fun responsesMergesReasoningWithoutOverwritingAdditionalOptions() {
        val p = profile(Access.OPENAI, "gpt-6.3-astra").copy(protocol = Protocol.RESPONSES, reasoning = "high")
        val config = payload(p.copy(params = """{"reasoning":{"summary":"auto"}}""")).getJSONObject("reasoning")
        assertEquals("auto", config.getString("summary"))
        assertEquals("high", config.getString("effort"))
        reject(p.copy(params = """{"reasoning":{"effort":"low"}}"""))
        reject(p.copy(params = """{"reasoning":"low"}"""))
        reject(p.copy(params = """{"max_tokens":128}"""))
    }

    @Test fun sparkAndMimoUseSwitchesWithoutInventingEffortFields() {
        for (p in listOf(profile(Access.MIMO, "mimo-v2.6-pro"),
            profile(Access.SPARK, "spark-x2.6"), profile(Access.SPARK_PLAN, "spark-x2.6"))) {
            val enabled = payload(p.copy(reasoning = "enabled", temperature = 0.4))
            assertFalse(enabled.has("temperature"))
            assertFalse(enabled.has("reasoning_effort"))
            assertEquals("enabled", enabled.getJSONObject("thinking").getString("type"))
            assertEquals("disabled", payload(p.copy(reasoning = "none")).getJSONObject("thinking").getString("type"))
            reject(p.copy(reasoning = "enabled", params = """{"thinking":{"type":"disabled"}}"""))
        }
        val m = profile(Access.MIMO, "mimo-v2.6-flash").copy(reasoning = "none")
        assertEquals(0.4, payload(m.copy(temperature = 0.4)).getDouble("temperature"), 0.0001)
        val msg = payload(m.copy(protocol = Protocol.MESSAGES))
        assertEquals("disabled", msg.getJSONObject("thinking").getString("type"))
        assertFalse(msg.has("output_config"))
        assertEquals("none", payload(m.copy(protocol = Protocol.RESPONSES)).getJSONObject("reasoning").getString("effort"))
        val s = profile(Access.SPARK, "spark-x2.6")
        assertEquals("auto", payload(s.copy(reasoning = "auto")).getJSONObject("thinking").getString("type"))
        reject(s.copy(vision = true))
        reject(s.copy(protocol = Protocol.RESPONSES, pdf = true))
        assertFalse(ModelForm(s.copy(protocol = Protocol.MESSAGES, pdf = true)).validated(true).pdf)
    }

    @Test fun alwaysThinkingModelsUseTheirOwnEffortDomains() {
        val m = profile(Access.MINIMAX_PLAN, "MiniMax-M4")
        assertTrue(payload(m.copy(reasoning = "xhigh")).getBoolean("reasoning_split"))
        reject(m.copy(reasoning = "none"))
        reject(m.copy(params = """{"thinking":{"type":"disabled"}}"""))
        reject(m.copy(model = "MiniMax-Internal-Model"))
        Gateway.validate(m.copy(model = "MiniMax-Internal-Model", protocol = Protocol.RESPONSES))
        val k = profile(Access.KIMI_CODE, "k3.1-pro")
        reject(k.copy(reasoning = "medium"))
        reject(k.copy(params = """{"thinking":{"type":"enabled"}}"""))
        assertEquals("max", payload(k.copy(reasoning = "max")).getString("reasoning_effort"))
    }

    @Test fun onlyRecognizedErrorCategoriesReachTheInterface() {
        val raw = """{"error":{"code":"token_plan_person_api_key_required","message":"privateValue"}}"""
        val message = Gateway.httpError(403, raw).message!!
        assertTrue(message.contains("密钥与套餐入口不符"))
        assertFalse(message.contains("privateValue"))
        assertFalse(Gateway.httpError(400, """{"error":{"code":"privateValue"}}""").message!!.contains("privateValue"))
        assertTrue(Gateway.httpError(429, "<html>privateValue</html>").message!!.startsWith("HTTP 429"))
    }

    @Test fun optOutOfStorageWhenSupportedAndOnlyEnableInlineFilesOnMatchingRoutes() {
        for (route in listOf(Access.ARK, Access.GLM, Access.BAIDU, Access.BAILIAN, Access.QWEN)) {
            val ordinary = profile(route, route.referenceIds.first()).copy(protocol = Protocol.RESPONSES)
            assertEquals(false, payload(ordinary).getBoolean("store"))
            if (route == Access.BAILIAN || route == Access.QWEN) reject(ordinary.copy(pdf = true))
        }
        val tc = profile(Access.TOKENHUB, "hy4").copy(protocol = Protocol.RESPONSES)
        assertTrue(tc.supportsPdfInput)
        assertFalse(tc.copy(protocol = Protocol.CHAT).supportsPdfInput)
    }
}
