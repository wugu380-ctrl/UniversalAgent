package ai.universal.agent

import ai.universal.agent.data.decodeProfile
import ai.universal.agent.data.encode
import ai.universal.agent.net.ChatAdapter
import ai.universal.agent.net.Gateway
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** Configuration and payload checks only. No request is sent to an external service. */
class AccessTest {
    private val plans = mapOf(
        Access.GLM_PLAN to "https://open.bigmodel.cn/api/coding/paas/v4",
        Access.TENCENT_CODING to "https://api.lkeap.cloud.tencent.com/coding/v3",
        Access.TENCENT_PLAN to "https://tokenhub.tencentmaas.com/plan/v3",
        Access.TENCENT_TEAM to "https://tokenhub.tencentmaas.com/plan/v3",
        Access.SPARK_PLAN to "https://maas-token-api.cn-huabei-1.xf-yun.com/v2",
        Access.SPARK_CODING to "https://maas-coding-api.cn-huabei-1.xf-yun.com/v2",
        Access.BAIDU_PLAN to "https://qianfan.baidubce.com/v2/tokenplan/personal",
        Access.BAIDU_TEAM to "https://qianfan.baidubce.com/v2/tokenplan/team",
        Access.BAIDU_CODING to "https://qianfan.baidubce.com/v2/coding",
        Access.MINIMAX_PLAN to "https://api.minimax.cn/v1",
        Access.QWEN_PLAN to "https://token-plan.maas.qianwenaiapi.com/compatible-mode/v1",
        Access.BAILIAN_PLAN to "https://token-plan.cn-beijing.maas.aliyuncs.com/compatible-mode/v1",
        Access.BAILIAN_CODING to "https://coding.dashscope.aliyuncs.com/v1",
        Access.ARK_AGENT to "https://ark.cn-beijing.volces.com/api/plan/v3",
        Access.ARK_CODING to "https://ark.cn-beijing.volces.com/api/coding/v3",
        Access.KIMI_CODE to "https://api.kimi.com/coding/v1",
        Access.MIMO_PLAN to "https://token-plan-cn.xiaomimimo.com/v1"
    )
    private val metered = mapOf(
        Access.GLM to "https://open.bigmodel.cn/api/paas/v4",
        Access.TOKENHUB to "https://tokenhub.tencentmaas.com/v1",
        Access.HUNYUAN to "https://api.hunyuan.cloud.tencent.com/v1",
        Access.SPARK to "https://maas-api.cn-huabei-1.xf-yun.com/v2",
        Access.BAIDU to "https://qianfan.baidubce.com/v2",
        Access.OPENAI to "https://api.openai.com/v1",
        Access.ANTHROPIC to "https://api.anthropic.com/v1",
        Access.GEMINI to "https://generativelanguage.googleapis.com/v1beta/openai",
        Access.DEEPSEEK to "https://api.deepseek.com",
        Access.MINIMAX to "https://api.minimax.cn/v1",
        Access.QWEN to "https://maas.qianwenaiapi.com/compatible-mode/v1",
        Access.BAILIAN to "https://dashscope.aliyuncs.com/compatible-mode/v1",
        Access.ARK to "https://ark.cn-beijing.volces.com/api/v3",
        Access.KIMI to "https://api.moonshot.cn/v1",
        Access.MIMO to "https://api.xiaomimimo.com/v1"
    )

    private fun configured(route: Access): Profile {
        val key = when (route) {
            Access.TENCENT_CODING, Access.QWEN_PLAN, Access.BAILIAN_PLAN, Access.BAILIAN_CODING -> "sk-sp-unit-test"
            Access.TENCENT_PLAN -> "sk-tp-unit-test"
            Access.MINIMAX_PLAN -> "sk-cp-unit-test"
            Access.MIMO_PLAN -> "tp-unit-test"
            else -> "sk-unit-test"
        }
        return route.fresh().copy(apiKey = key, model = "user-selected-model")
    }

    private fun reject(profile: Profile) {
        val failure = assertThrows(IllegalArgumentException::class.java) { Gateway.validate(profile) }
        assertFalse(failure.message.orEmpty().contains("unit-test"))
    }

    @Test fun templatesStartWithOfficialAddressesAndNoCredentialsOrModels() {
        val expected = plans + metered
        assertEquals(expected.keys, Access.entries.toSet())
        assertEquals(32, expected.size)
        for ((route, address) in expected) {
            val existing = configured(route).copy(headers = """{"X-Private":"secret"}""",
                params = """{"seed":7}""", tools = true, vision = true)
            val form = route.fresh()
            assertEquals(route in plans, route.plan)
            assertNotEquals(existing.id, form.id)
            assertEquals(address, form.baseUrl)
            assertEquals(route, form.access)
            assertEquals(route.title, form.serviceLabel)
            assertEquals(if (route == Access.ANTHROPIC) Auth.API_KEY else Auth.BEARER, form.auth)
            assertEquals(when (route) {
                Access.OPENAI -> Protocol.RESPONSES
                Access.ANTHROPIC -> Protocol.MESSAGES
                else -> Protocol.CHAT
            }, form.protocol)
            assertTrue(listOf(form.model, form.name, form.apiKey, form.headers, form.params).all { it.isEmpty() })
            assertFalse(form.tools || form.vision || form.pdf)
        }
    }

    @Test fun allRoutesSurviveSerializationEvenWhenBillingModesShareAnAddress() {
        for (route in Access.entries) {
            val original = configured(route)
            val restored = decodeProfile(JSONObject(original.encode().toString()))
            assertEquals(original, restored)
            assertEquals(route.name, restored.accessId)
            Gateway.validate(restored)
        }
        assertEquals(Access.MINIMAX.url, Access.MINIMAX_PLAN.url)
        assertNotEquals(Access.MINIMAX.title, Access.MINIMAX_PLAN.title)
    }

    @Test fun oldProfilesKeepTheirCustomSettingsEvenIfTheirAddressMatchesATemplate() {
        val old = Profile(provider = "Existing provider", baseUrl = Access.KIMI_CODE.url, auth = Auth.API_KEY,
            apiKey = "legacy-unit-test", model = "existing-model", headers = """{"X-Client":"legacy"}""",
            params = """{"top_p":0.7}""", stream = false, tools = true, contextTurns = 7)
        val json = old.encode().apply { remove("accessId") }
        val restored = decodeProfile(JSONObject(json.toString()))
        assertEquals(old, restored)
        assertNull(restored.access)
        assertEquals(old.provider, restored.serviceLabel)
        Gateway.validate(restored)
    }

    @Test fun templatesRejectEndpointSubstitutionAndChangesToAuthentication() {
        for (route in Access.entries) {
            val profile = configured(route)
            reject(profile.copy(baseUrl = "https://example.org/v1"))
            reject(profile.copy(baseUrl = route.url + "/other"))
            reject(profile.copy(auth = if (profile.auth == Auth.API_KEY) Auth.BEARER else Auth.API_KEY))
            reject(profile.copy(auth = Auth.NONE, apiKey = ""))
            for (alternative in Access.entries.filter { it.company == route.company && it.url != route.url }) {
                reject(profile.copy(baseUrl = alternative.url))
            }
        }
    }

    @Test fun protocolRestrictionsAreAppliedBeforeSending() {
        val visible = Access.entries.filter { it.listModels }
        assertEquals(30, visible.count { Protocol.CHAT in it.protocols })
        assertEquals(24, visible.count { Protocol.RESPONSES in it.protocols })
        assertEquals(28, visible.count { Protocol.MESSAGES in it.protocols })
        assertEquals(82, visible.sumOf { it.protocols.size })
        for (route in Access.entries) {
            val chat = configured(route).copy(protocol = Protocol.CHAT)
            if (route == Access.ANTHROPIC) reject(chat) else Gateway.validate(chat)
            val responses = configured(route).copy(protocol = Protocol.RESPONSES)
            if (route.responses) Gateway.validate(responses) else reject(responses)
            val messages = configured(route).copy(protocol = Protocol.MESSAGES)
            if (route.messagesPath != null) Gateway.validate(messages) else reject(messages)
        }
    }

    @Test fun bailianKeepsBeijingBillingHostsAndSeparatePlanKeysAcrossProtocols() {
        val hosts = mapOf(
            Access.BAILIAN to "dashscope.aliyuncs.com",
            Access.BAILIAN_PLAN to "token-plan.cn-beijing.maas.aliyuncs.com",
            Access.BAILIAN_CODING to "coding.dashscope.aliyuncs.com"
        )
        for ((route, host) in hosts) {
            val p = configured(route)
            val base = "https://$host" + if (route == Access.BAILIAN_CODING) "/v1" else "/compatible-mode/v1"
            assertEquals("$base/chat/completions", p.inferenceUrl)
            assertEquals("https://$host/apps/anthropic/v1/messages", p.copy(protocol = Protocol.MESSAGES).inferenceUrl)
            if (route == Access.BAILIAN_CODING) {
                assertFalse(route.responses)
                reject(p.copy(protocol = Protocol.RESPONSES))
            } else {
                assertTrue(route.responses)
                assertEquals("$base/responses", p.copy(protocol = Protocol.RESPONSES).inferenceUrl)
            }
            reject(p.copy(baseUrl = Access.QWEN_PLAN.url))
            reject(p.copy(baseUrl = "https://dashscope-intl.aliyuncs.com/compatible-mode/v1"))
            if (route.plan) {
                reject(p.copy(apiKey = "sk-unit-test"))
                reject(p.copy(apiKey = "sk-sp-"))
            } else reject(p.copy(apiKey = "sk-sp-unit-test"))
        }
    }

    @Test fun mismatchedKeysAndPlanOnlyRoutingNamesAreRejected() {
        reject(configured(Access.QWEN_PLAN).copy(apiKey = "sk-unit-test"))
        reject(configured(Access.QWEN_PLAN).copy(apiKey = "sk-sp-"))
        reject(configured(Access.QWEN).copy(apiKey = "sk-sp-unit-test"))
        reject(configured(Access.MIMO).copy(apiKey = "tp-unit-test"))
        reject(configured(Access.MIMO_PLAN).copy(apiKey = "sk-unit-test"))
        reject(configured(Access.ARK).copy(model = "ark-code-latest"))
        Gateway.validate(configured(Access.ARK_AGENT).copy(model = "ark-code-latest"))
        Gateway.validate(configured(Access.ARK_CODING).copy(model = "ark-code-latest"))
    }

    @Test fun baiduTeamAndPersonalUseSeparateInferencePathsAndAccounts() {
        val seat = configured(Access.BAIDU_TEAM)
        val personal = configured(Access.BAIDU_PLAN)
        assertFalse(seat.sameAccount(personal))
        assertFalse(seat.sameAccount(configured(Access.BAIDU)))
        assertEquals("https://qianfan.baidubce.com/v2/tokenplan/team/chat/completions", seat.inferenceUrl)
        assertEquals("https://qianfan.baidubce.com/anthropic/tokenplan/team/v1/messages",
            seat.copy(protocol = Protocol.MESSAGES).inferenceUrl)
        reject(seat.copy(protocol = Protocol.RESPONSES))
        reject(seat.copy(baseUrl = personal.baseUrl))
        assertFalse("qianfan-code-latest" in Access.BAIDU_TEAM.referenceIds)
        assertTrue("deepseek-v4-pro-0813" in Access.BAIDU_TEAM.referenceIds)
        assertFalse("unlimited-ocr-2" in Access.BAIDU_TEAM.referenceIds)
    }

    @Test fun legacyBaiduAndSparkCodingKeepTheirOwnHostsAndRoutes() {
        val legacy = configured(Access.BAIDU_CODING)
        assertEquals(Access.BAIDU_CODING, Access.entries.last { it.plan && it.listModels })
        assertEquals("https://qianfan.baidubce.com/v2/coding/chat/completions", legacy.inferenceUrl)
        assertEquals("https://qianfan.baidubce.com/anthropic/coding/v1/messages",
            legacy.copy(protocol = Protocol.MESSAGES).inferenceUrl)
        reject(legacy.copy(protocol = Protocol.RESPONSES))
        assertEquals(listOf("qianfan-code-latest", "deepseek-v4-pro", "glm-5.1"), Access.BAIDU_CODING.referenceIds)
        val spark = configured(Access.SPARK_CODING)
        val host = "https://maas-coding-api.cn-huabei-1.xf-yun.com"
        assertEquals("$host/v2/chat/completions", spark.inferenceUrl)
        assertEquals("$host/v1/responses", spark.copy(protocol = Protocol.RESPONSES).inferenceUrl)
        assertEquals("$host/anthropic/v1/messages", spark.copy(protocol = Protocol.MESSAGES).inferenceUrl)
        assertTrue(Access.SPARK_CODING.referenceIds.containsAll(listOf("xsparkx2agent", "auto", "astron-code-latest")))
    }

    @Test fun unknownTemplatesAndIdentityOverridesDoNotBypassValidation() {
        val profile = configured(Access.KIMI_CODE)
        reject(profile.copy(accessId = "UNKNOWN"))
        for (name in listOf("USER-Agent", "Api-Key", "X-Client-Name", "Authorization", "X-API-Key")) {
            reject(profile.copy(headers = JSONObject().put(name, "unit-test").toString()))
        }
        reject(configured(Access.MINIMAX_PLAN).copy(params = """{"reasoning_split":false}"""))
    }

    @Test fun chatUsesOnlyTheApplicableTokenLimitParameter() {
        val legacy = setOf(Access.GLM, Access.GLM_PLAN, Access.DEEPSEEK, Access.ARK_AGENT, Access.ARK_CODING, Access.ARK, Access.QWEN_PLAN, Access.QWEN,
            Access.BAILIAN, Access.BAILIAN_PLAN, Access.BAILIAN_CODING,
            Access.TENCENT_PLAN, Access.TENCENT_TEAM, Access.TENCENT_CODING, Access.TOKENHUB, Access.HUNYUAN,
            Access.BAIDU, Access.BAIDU_PLAN, Access.BAIDU_TEAM, Access.BAIDU_CODING, Access.GEMINI)
        for (route in Access.entries.filter { it != Access.ANTHROPIC }) {
            val profile = configured(route).copy(maxTokens = 512)
            val body = ChatAdapter.payload(profile, listOf(Turn("user", "test")), emptyList())
            val expected = if (route in legacy) "max_tokens" else "max_completion_tokens"
            assertEquals(512, body.getInt(expected))
            assertFalse(body.has("max_tokens") && body.has("max_completion_tokens"))
        }
    }

    @Test fun miniMaxChatSeparatesReasoningWithoutChangingOtherProvidersOrChosenModels() {
        for (route in Access.entries.filter { it != Access.ANTHROPIC }) {
            val profile = configured(route)
            val body = ChatAdapter.payload(profile, listOf(Turn("user", "test")), emptyList())
            assertEquals(profile.model, body.getString("model"))
            assertFalse(body.toString().contains(profile.apiKey))
            if (route == Access.MINIMAX || route == Access.MINIMAX_PLAN) {
                assertTrue(body.getBoolean("reasoning_split"))
            } else {
                assertFalse(body.has("reasoning_split"))
            }
        }
    }

    @Test fun tencentRoutesHaveSeparateKeysAndCapabilities() {
        reject(configured(Access.TENCENT_CODING).copy(apiKey = "sk-tp-unit-test"))
        reject(configured(Access.TENCENT_CODING).copy(vision = true))
        reject(configured(Access.TENCENT_PLAN).copy(apiKey = "sk-sp-unit-test"))
        Gateway.validate(configured(Access.TENCENT_PLAN).copy(model = "tc-code-latest"))
        reject(configured(Access.TOKENHUB).copy(model = "tc-code-latest"))
        for (route in listOf(Access.TOKENHUB, Access.HUNYUAN)) {
            reject(configured(route).copy(apiKey = "sk-tp-unit-test"))
            reject(configured(route).copy(apiKey = "sk-sp-unit-test"))
        }
    }
    @Test fun tencentTeamKeepsTheGuangzhouEndpointWithoutAssumingKeyPrefix() {
        val old = configured(Access.TENCENT_PLAN).copy(provider = "腾讯混元 · Token Plan")
        val restored = decodeProfile(JSONObject(old.encode().toString()))
        assertEquals(old, restored)
        assertEquals(Access.TENCENT_PLAN, restored.access)
        assertTrue(restored.serviceLabel.contains("个人版"))
        val team = configured(Access.TENCENT_TEAM).copy(model = "auto")
        Gateway.validate(team.copy(apiKey = "enterprise-unit-test"))
        Gateway.validate(team.copy(apiKey = old.apiKey))
        assertFalse(team.copy(apiKey = old.apiKey).sameAccount(old))
        assertEquals("https://tokenhub.tencentmaas.com/plan/v3/chat/completions", team.inferenceUrl)
        assertEquals("https://tokenhub.tencentmaas.com/plan/v3/responses", team.copy(protocol = Protocol.RESPONSES).inferenceUrl)
        assertEquals("https://tokenhub.tencentmaas.com/plan/anthropic/v1/messages",
            team.copy(protocol = Protocol.MESSAGES).inferenceUrl)
        reject(team.copy(baseUrl = "https://tokenhub-intl.tencentmaas.com/plan/v3"))
        val ids = Access.TENCENT_TEAM.referenceIds
        assertEquals("auto", ids.first())
        assertTrue(ids.containsAll(listOf("hy4-flash", "glm-5.4", "kimi-k3.1-pro", "step-5")))
        assertTrue(ids.none { it in setOf("hy4-preview", "minimax-m2.7", "tc-code-latest", "deepseek/deepseek-v4-flash") })
    }

    @Test fun searchMatchesAcrossBillingAndAliases() {
        fun matches(s:String) = Access.entries.filter { it.matches(s) }.toSet()
        assertEquals(setOf(Access.BAIDU, Access.BAIDU_PLAN, Access.BAIDU_TEAM, Access.BAIDU_CODING), matches("飞桨"))
        assertEquals(setOf(Access.BAIDU_TEAM), matches("千帆 团队"))
        assertEquals(setOf(Access.BAIDU_TEAM), matches("百度 企业版"))
        assertEquals(setOf(Access.BAIDU_CODING), matches("千帆 存量"))
        assertEquals(setOf(Access.TENCENT_CODING, Access.TENCENT_PLAN, Access.TENCENT_TEAM, Access.TOKENHUB, Access.HUNYUAN), matches("混元"))
        assertEquals(setOf(Access.TENCENT_TEAM), matches("腾讯 轻享"))
        assertEquals(setOf(Access.TENCENT_PLAN), matches("混元 个人版"))
        assertEquals(setOf(Access.SPARK_PLAN), matches("讯飞 TokenPlan"))
        assertEquals(setOf(Access.SPARK_CODING), matches("Astron Coding Plan"))
        assertEquals(setOf(Access.BAILIAN, Access.BAILIAN_PLAN, Access.BAILIAN_CODING), matches("百炼 北京"))
        assertEquals(setOf(Access.BAILIAN_PLAN), matches("DashScope Token Plan"))
        assertEquals(setOf(Access.BAILIAN_CODING), matches("阿里云 CodingPlan"))
        assertEquals(setOf(Access.GEMINI), matches("gEMini"))
        assertEquals(setOf(Access.ANTHROPIC), matches("Claude"))
        assertTrue(matches("GPT").contains(Access.OPENAI))
    }
    @Test fun claudeRejectsInvalidParamsAndHeaderOverrides() {
        val p = configured(Access.ANTHROPIC)
        reject(p.copy(temperature = 1.0))
        for (k in listOf("temperature","top_p","top_k","system")) reject(p.copy(params = JSONObject().put(k,1).toString()))
        reject(p.copy(headers = """{"Anthropic-Version":"2023-06-01"}"""))
        reject(p.copy(reasoning = "high", params = """{"output_config":{"effort":"low"}}"""))
        reject(configured(Access.GEMINI).copy(headers = """{"X-Goog-Api-Key":"unit-test"}"""))
    }
}
