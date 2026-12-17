package ai.universal.agent

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class GlobalModelRulesTest {
    private val luna = Access.OPENAI.fresh().copy(model = "gpt-6-luna")
    private val claude = Access.ANTHROPIC.fresh().copy(model = "claude-sonnet-5-5")
    private val gemini = Access.GEMINI.fresh().copy(model = "gemini-4-carbon")

    private fun Profile.check(params: String = "{}") = validateGlobalModel(JSONObject(params))
    private fun Profile.reject(params: String = "{}") {
        assertThrows(IllegalArgumentException::class.java) { check(params) }
    }

    @Test fun customProxiesFutureModelsAndNamesakesDoNotInheritRules() {
        val other = listOf(Profile(provider = "OpenAI", model = luna.model),
            Access.ARK.fresh().copy(model = claude.model), luna.copy(model = "gpt-6.8-terra"),
            gemini.copy(model = "gemini-4-carbon-other"))
        for (p in other) {
            assertNull(p.globalEfforts)
            p.copy(tools = true, reasoning = "vendor-specific").check()
        }
    }

    @Test fun responsesSupportThinkingWithToolsWhereChatRequiresNone() {
        for (name in listOf("gpt-6-luna", "gpt-6-sol")) {
            val p = luna.copy(model = name, tools = true)
            p.copy(reasoning = "max").check()
            val chat = p.copy(protocol = Protocol.CHAT)
            chat.reject()
            chat.copy(reasoning = "none", temperature = 0.7).check()
            chat.check("""{"reasoning_effort":"none","logprobs":true}""")
            chat.reject("""{"reasoning_effort":"low"}""")
        }
    }

    @Test fun textChatRemainsAvailableWhenFunctionCallsRequireResponses() {
        for (name in listOf("gpt-6-astra", "gpt-6.1-sol", "gpt-6.1-terra", "gpt-6.2-astra", "gpt-6.2-sol", "gpt-6.3-astra")) {
            val p = luna.copy(model = name)
            p.copy(tools = true).check()
            val chat = p.copy(protocol = Protocol.CHAT)
            chat.check()
            chat.copy(tools = true).reject()
            if (name == "gpt-6.1-terra") {
                chat.copy(reasoning = "none").check()
                chat.copy(reasoning = "none", tools = true).reject()
            } else {
                p.copy(reasoning = "none").reject()
                chat.reject("""{"reasoning_effort":"none"}""")
            }
        }
    }

    @Test fun gptEffortChecksFormAndRawFieldsAndDoesNotRewriteParams() {
        luna.reject("""{"reasoning_effort":"high"}""")
        luna.copy(protocol = Protocol.CHAT).reject("""{"reasoning":{"effort":"low"}}""")
        luna.copy(reasoning = "medium").reject("""{"reasoning":{"effort":"low"}}""")
        luna.copy(temperature = 0.1).reject()
        luna.reject("""{"temperature":0.1}""")
        luna.reject("""{"top_p":1}""")
        luna.reject("""{"reasoning":{"effort":"high"},"top_logprobs":5}""")
        luna.reject("""{"include":["reasoning.encrypted_content","message.output_text.logprobs"]}""")
        luna.copy(protocol = Protocol.CHAT).reject("""{"logprobs":true}""")
        val params = JSONObject("""{"reasoning":{"effort":"none"},"temperature":0.2}""")
        val original = params.toString()
        luna.validateGlobalModel(params)
        assertEquals(original, params.toString())
    }

    @Test fun newerTiersAndPersistentReasoningAreGuardedOnTheirModelsOnly() {
        val astra = luna.copy(model = "gpt-6.3-astra")
        astra.reject("""{"service_tier":"ultrafast"}""")
        astra.check("""{"service_tier":"fast"}""")
        astra.reject("""{"reasoning":{"mode":"pro"}}""")
        astra.reject("""{"reasoning":{"experimental":{"persistent":{"deadline":"24h"}}}}""")
        val earlier = luna.copy(model = "gpt-6.2-astra")
        earlier.check("""{"reasoning":{"mode":"pro"}}""")
        earlier.reject("""{"service_tier":"flex"}""")
        earlier.check("""{"service_tier":"default"}""")
    }

    @Test fun claudeEffortAndThinkingModesAreIndependent() {
        val disabled = """{"thinking":{"type":"disabled"}}"""
        val between = """{"thinking":{"type":"between_tools"}}"""
        claude.check(between)
        claude.reject(disabled)
        claude.copy(reasoning = "xhigh").reject(between)
        claude.reject("""{"thinking":{"type":"enabled","budget_tokens":1024}}""")
        claude.copy(model = "claude-opus-5-5").reject(disabled)
        claude.copy(model = "claude-fable-5-2").reject(disabled)
        val haiku = claude.copy(model = "claude-haiku-5-5")
        haiku.check(disabled)
        haiku.reject(between)
        haiku.reject("""{"output_config":{"effort":"max"},"thinking":{"type":"disabled"}}""")
        haiku.copy(reasoning = "max").check("""{"thinking":{"type":"adaptive"}}""")
        claude.copy(model = "claude-sonnet-4-6", reasoning = "max").check()
        claude.copy(model = "claude-sonnet-4-6", reasoning = "xhigh").reject()
    }

    @Test fun claudeOnlyAcceptsManualBudgetsWithMatchingModelsAndModes() {
        val older = claude.copy(model = "claude-sonnet-4-6")
        older.reject("""{"thinking":{"type":"enabled"}}""")
        older.reject("""{"thinking":{"type":"enabled","budget_tokens":1023}}""")
        older.check("""{"thinking":{"type":"enabled","budget_tokens":1024}}""")
        older.reject("""{"thinking":{"type":"adaptive","budget_tokens":1024}}""")
        older.reject("""{"thinking":"adaptive"}""")
        claude.copy(model = "claude-mythos-preview").reject("""{"thinking":{"type":"disabled"}}""")
        claude.reject("""{"reasoning":{"effort":"low"}}""")
    }

    @Test fun geminiCompatibilityMapsMinimalAndRestrictsXhigh() {
        gemini.copy(reasoning = "minimal").check()
        gemini.copy(reasoning = "none").reject()
        gemini.reject("""{"reasoning_effort":"xhigh"}""")
        gemini.copy(model = "gemini-4-neon", reasoning = "xhigh").check()
        gemini.copy(model = "gemini-4-hydrogen", reasoning = "xhigh").check()
        gemini.copy(model = "gemini-3.1-flash-lite", reasoning = "xhigh").reject()
        val flash = gemini.copy(model = "gemini-3.8-flash")
        assertEquals(listOf("low", "medium", "high"), flash.globalEfforts)
        flash.copy(reasoning = "none").reject()
        flash.copy(reasoning = "minimal").reject()
        gemini.copy(model = "gemini-3.6-flash", reasoning = "minimal").check()
        gemini.copy(model = "gemini-3.5-flash-lite", reasoning = "none").reject()
    }

    @Test fun geminiShutdownModelsAndLiveAliasesAreHandledSeparately() {
        gemini.copy(model = "gemini-3-pro-preview").reject()
        gemini.copy(model = "gemini-3.1-flash-lite-preview").reject()
        gemini.copy(model = "gemini-3.1-pro-preview", reasoning = "medium").check()
        gemini.copy(model = "gemini-3.7-flash", reasoning = "low").check()
        gemini.copy(model = "gemini-3.7-flash", reasoning = "minimal").reject()
        gemini.copy(model = "gemini-4-argon", reasoning = "minimal").check()
        Profile(model = "gemini-3-pro-preview").check()
    }

    @Test fun googleCustomThoughtSummaryDoesNotConflictWithEffort() {
        val p = gemini.copy(reasoning = "high")
        p.check("""{"extra_body":{"google":{"thinking_config":{"include_thoughts":true}}}}""")
        p.reject("""{"extra_body":{"google":{"thinking_config":{"thinking_level":"low"}}}}""")
        gemini.reject("""{"reasoning_effort":"low","extra_body":{"google":{"thinking_config":{"thinking_budget":8000}}}}""")
        gemini.check("""{"extra_body":{"google":{"thinking_config":{"thinking_level":"high"}}}}""")
        gemini.reject("""{"extra_body":{"google":{"thinking_config":{"thinking_level":"minimal"}}}}""")
        gemini.reject("""{"extra_body":{"google":{"thinking_config":{"thinking_level":"high","thinking_budget":4000}}}}""")
        gemini.check("""{"extra_body":{"google":{"thinking_config":{"thinking_budget":4000}}}}""")
        gemini.copy(model = "gemini-4-neon").check("""{"extra_body":{"google":{"thinking_config":{"thinking_level":"XHIGH"}}}}""")
    }
}
