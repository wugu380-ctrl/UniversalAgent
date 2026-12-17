package ai.universal.agent.net

import ai.universal.agent.Access
import ai.universal.agent.Protocol
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class CatalogMetadataTest {
    private fun rows(access: Access, data: String) =
        parseModelCatalog(JSONObject("""{"data":[$data]}"""), false, access = access)

    @Test fun readsOnlyAnthropicCapabilityDeclarationsAndKeepsGrantsOff() {
        val entry = """{
            "id":"claude-next","display_name":"Claude","max_input_tokens":200000,"max_tokens":8192,
            "capabilities":{
                "image_input":{"supported":true},"pdf_input":{"supported":true},
                "server_tools":{"supported":true,"web_search":{"supported":true},"code_execution":{"supported":true}},
                "structured_outputs":{"supported":true},"thinking":{"supported":true},
                "effort":{"supported":true,"low":{"supported":true},"medium":{"supported":false},
                    "high":{"supported":true},"xhigh":{"supported":true},"max":{"supported":true}}
            }}"""
        val model = rows(Access.ANTHROPIC, entry).single()
        assertEquals(listOf("text", "image", "pdf"), model.inputs)
        assertEquals(listOf("low", "high", "xhigh", "max"), model.efforts)
        assertTrue(model.summary.contains("最大输入 200000"))
        assertTrue(model.summary.contains("最大输出 8192"))
        assertTrue(model.summary.contains("服务端支持搜索"))
        val p = model.select(Access.ANTHROPIC.fresh().copy(model = "previous", pdf = true, tools = true, web = true))
        assertTrue(p.vision)
        assertFalse(p.pdf || p.tools || p.web)
        model.validateChoice(p.copy(reasoning = "xhigh", maxTokens = 8192, pdf = true))
        assertThrows(IllegalArgumentException::class.java) { model.validateChoice(p.copy(maxTokens = 8193)) }
        assertThrows(IllegalArgumentException::class.java) { model.validateChoice(p.copy(reasoning = "medium", tools = true)) }
        val foreign = rows(Access.OPENAI, entry).single()
        assertTrue(foreign.inputs.isEmpty() && foreign.features.isEmpty() && foreign.efforts.isEmpty())
    }

    @Test fun falseOverridesFallbackAndMalformedCapabilitiesDoNotGrantAccess() {
        val entry = """{"id":"claude-sonnet-5-5","lifecycle":"deprecated","capabilities":{
            "image_input":{"supported":false},"pdf_input":{"supported":"true"},
            "server_tools":{"supported":false,"web_search":{"supported":true}},
            "effort":{"supported":false,"high":{"supported":true}}}}"""
        val model = rows(Access.ANTHROPIC, entry).single()
        val p = model.select(Access.ANTHROPIC.fresh().copy(model = model.id, vision = true, pdf = true, reasoning = "high"))
        assertFalse(p.vision || p.pdf)
        assertEquals("", p.reasoning)
        assertTrue(model.efforts.isEmpty() && model.features.isEmpty())
        assertTrue(model.summary.contains("即将下线"))
        assertThrows(IllegalArgumentException::class.java) { model.validateChoice(p.copy(vision = true)) }
        assertThrows(IllegalArgumentException::class.java) { model.validateChoice(p.copy(pdf = true)) }
        assertThrows(IllegalArgumentException::class.java) { model.validateChoice(p.copy(reasoning = "high")) }
        val other = rows(Access.ANTHROPIC, """{"id":"claude-future","capabilities":null}""").single()
        assertFalse(other.bulkAllowed || other.select(p).vision)
        assertFalse(rows(Access.ANTHROPIC, """{"id":"claude-haiku-5-5","lifecycle":"retired"}""").single().chatAllowed)
    }

    @Test fun qianfanKeepsSeparateLimitsAndUsesOnlyAdvertisedEndpoints() {
        val row = rows(Access.BAIDU, """{"id":"future","model_name":"Next","type":"chat","status":"new",
            "context_length":131072,"max_completions_tokens":8192,"max_tokens":4096,"prompt_tokens":126976,
            "rpm":165,"tpm":50000,"features":"function_call, prompt_caching, structured_output, web_search",
            "endpoints":"/anthropic/v1/messages","architecture":{"input_modalities":["text"],"output_modalities":["text"]}}""").single()
        assertEquals(131072L, row.context)
        assertEquals(8192L, row.maxCompletion)
        assertEquals(4096L, row.maxOutput)
        assertEquals(126976L, row.maxInput)
        assertEquals(165L, row.rpm)
        assertEquals(50000L, row.tpm)
        assertTrue(row.summary.contains("前缀缓存"))
        val p = row.select(Access.BAIDU.fresh().copy(model = row.id, tools = true, web = true, params = """{"x":1}"""))
        assertEquals(Protocol.MESSAGES, p.protocol)
        assertFalse(p.tools || p.web)
        assertTrue(p.params.isBlank())
        row.validateChoice(p)
        assertThrows(IllegalArgumentException::class.java) { row.validateChoice(p.copy(protocol = Protocol.CHAT)) }
    }

    @Test fun qianfanPreservesChosenProtocolAndRejectsNonChatPathsAndTypes() {
        val byId = rows(Access.BAIDU, """
            {"id":"a","endpoints":["/v2/chat/completions","/v2/responses","/anthropic/v1/messages"]},
            {"id":"b","endpoints":["/v2/embeddings"]},
            {"id":"c","type":"image2image"},
            {"id":"d","type":"chat","endpoints":["https://example.org/v2/responses"]}""").associateBy { it.id }
        val p = Access.BAIDU.fresh().copy(protocol = Protocol.MESSAGES)
        assertEquals(Protocol.MESSAGES, byId.getValue("a").select(p).protocol)
        assertEquals(listOf("a"), byId.values.filter { it.chatAllowed }.map { it.id })
    }

    @Test fun baiduTeamModelRestrictionsStayWithTheSeat() {
        val access = Access.BAIDU_TEAM
        val row = fallbackModel("glm-5.3-flash", access)
        val p = row.select(access.fresh().copy(model = row.id, protocol = Protocol.MESSAGES, pdf = true))
        assertFalse(p.pdf)
        assertTrue(row.summary.contains("暂不支持文件输入"))
        assertThrows(IllegalArgumentException::class.java) { row.validateChoice(p.copy(pdf = true)) }
        assertFalse(fallbackModel("unlimited-ocr-2", access).chatAllowed)
        assertFalse(fallbackModel("glm-5.3-flash", Access.BAIDU).summary.contains("企业版"))
    }

    @Test fun deepSeekDeclaredCapabilitiesApplyEvenWhenOnlyProviderIsSpecified() {
        val model = rows(Access.DEEPSEEK, """{"id":"deepseek-flash","context_window":1048576,
            "max_output_tokens":393216,"input_modalities":["text","image"],"output_modalities":["text"],
            "effort":{"supported_levels":["low","high","max"],"default_level":"high"},
            "api_capabilities":{"anthropic_messages":{"system_prompt_update":"in-history","tool_update":"addition-only"}}}""").single()
        val p = model.select(Access.DEEPSEEK.fresh())
        assertEquals("high", model.defaultEffort)
        assertTrue(p.vision)
        assertTrue(model.summary.contains("in-history") && model.summary.contains("addition-only"))
        model.validateChoice(p.copy(reasoning = "none"))
        assertThrows(IllegalArgumentException::class.java) { model.validateChoice(p.copy(maxTokens = 393217)) }
    }

    @Test fun tokenHubOnlineStatusIsNotAnEntitlementOrAVisionDeclaration() {
        val models = rows(Access.TOKENHUB, """{"id":"hy4","name":"HY 4","status":"online"},
            {"id":"future","status":"pre-offline"},{"id":"hy3","status":"offline"}""").associateBy { it.id }
        val hy = models.getValue("hy4")
        assertTrue(hy.summary.contains("需开通模型服务"))
        assertFalse(hy.select(Access.TOKENHUB.fresh()).vision)
        assertTrue(models.getValue("future").summary.contains("即将下线"))
        assertFalse(models.getValue("future").bulkAllowed)
        assertFalse(models.getValue("hy3").chatAllowed)
    }

    @Test fun bailianVisionFallbacksAreRouteSpecificAndSparkTextModelsRejectImages() {
        fun vision(access: Access, id: String) = fallbackModel(id, access).select(access.fresh()).vision
        assertTrue(vision(Access.BAILIAN, "qwen4-max"))
        for (access in listOf(Access.BAILIAN_PLAN, Access.QWEN_PLAN)) {
            for (id in listOf("qwen3.8-flash", "qwen3.7-plus", "qwen3.6-flash", "deepseek-v4.1-flash",
                    "glm-5.4", "kimi-k3.1-pro")) {
                assertTrue(id, vision(access, id))
            }
            for (id in listOf("auto", "qwen3.7-max", "glm-5.3", "deepseek-v4-pro")) {
                assertFalse(id, vision(access, id))
            }
        }
        for (id in listOf("qwen3.7-plus", "qwen3.6-plus", "kimi-k2.5", "qwen3.5-plus")) {
            assertTrue(vision(Access.BAILIAN_CODING, id))
        }
        assertFalse(vision(Access.BAILIAN_CODING, "qwen4-max"))
        for (access in listOf(Access.SPARK, Access.SPARK_PLAN)) {
            val model = fallbackModel("spark-x2.6", access)
            val p = model.select(access.fresh().copy(model = model.id, vision = true))
            assertFalse(p.vision)
            assertThrows(IllegalArgumentException::class.java) { model.validateChoice(p.copy(vision = true)) }
        }
    }
}
