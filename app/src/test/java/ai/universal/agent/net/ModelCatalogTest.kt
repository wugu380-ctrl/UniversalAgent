package ai.universal.agent.net

import ai.universal.agent.Access
import ai.universal.agent.data.decodeProfile
import ai.universal.agent.data.encode
import ai.universal.agent.referenceModels
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class ModelCatalogTest {
    private val deepSeek = Access.DEEPSEEK.fresh()
    private fun catalog(rows: String) = parseModelCatalog(JSONObject("""{"data":[$rows]}"""), true)

    @Test fun arkNestedCapabilitiesDescribeTheModelWithoutGrantingTools() {
        val body = JSONObject("""{"data":[{"id":"new-model","domain":"VLM","status":"Published",
            "task_type":["VisualQuestionAnswering","TextGeneration"],
            "modalities":{"input_modalities":["text","image","video"],"output_modalities":["text"]},
            "token_limits":{"context_window":1048576,"max_output_token_length":262144},
            "features":{"tools":{"function_calling":true,"web_search":true},"thinking":{"type":"enabled"}},
            "effort":{"supported_levels":["low","high"],"default_level":"low"}}]}""")
        val row = parseModelCatalog(body, false, access = Access.ARK).single()
        assertEquals(1048576L, row.context)
        assertEquals(262144L, row.maxOutput)
        assertEquals(listOf("text","image","video"), row.inputs)
        assertEquals(listOf("text"), row.outputs)
        assertEquals(listOf("low","high"), row.efforts)
        assertEquals("low", row.defaultEffort)
        assertTrue(row.bulkAllowed && row.summary.contains("工具调用") && row.summary.contains("服务端支持搜索"))
        val profile = row.select(Access.ARK.fresh())
        assertTrue(profile.vision)
        assertFalse(profile.tools || profile.web)
    }

    @Test fun arkFlatLimitsAndExplicitInputsOverrideDocumentedVision() {
        val body = JSONObject("""{"data":[{"id":"doubao-seed-evolving","status":"Retiring",
            "context_window":8192,"max_output_tokens":2048,"task_type":["TextGeneration"],
            "modalities":{"input_modalities":["text"],"output_modalities":["text"]}}]}""")
        for (route in listOf(Access.ARK, Access.ARK_AGENT, Access.ARK_CODING)) {
            val row = parseModelCatalog(body, false, access = route).single()
            assertEquals(8192L, row.context)
            assertEquals(2048L, row.maxOutput)
            assertTrue(row.bulkAllowed && row.summary.contains("即将下线"))
            val profile = row.select(route.fresh().copy(model = row.id, vision = true))
            assertFalse(profile.vision)
            assertThrows(IllegalArgumentException::class.java) { row.validateChoice(profile.copy(vision = true)) }
        }
    }

    @Test fun arkSpecialistsStayOutOfChatEvenWithFamiliarNames() {
        val body = JSONObject("""{"data":[
            {"id":"doubao-seed-evolving","task_type":["VideoGeneration"]},
            {"id":"doubao-seed-2.1-lite","task_type":["AudioGeneration"]},
            {"id":"doubao-seed-2.1-pro","domain":"ImageGeneration","task_type":["TextGeneration"]},
            {"id":"doubao-seed-2.0-mini","modalities":{"input_modalities":["text"],"output_modalities":["audio"]}},
            {"id":"other","modalities":{"output_modalities":["video"]}}]}""")
        val rows = parseModelCatalog(body, false, access = Access.ARK_AGENT)
        assertEquals(5, rows.size)
        assertTrue(rows.none { it.chatAllowed || it.bulkAllowed })
    }

    @Test fun kimiHonorsExplicitFlagsAndKeepsThemScopedToKimi() {
        val body = JSONObject("""{"data":[
            {"id":"future","supports_image_in":true,"supports_video_in":true,
             "supports_reasoning":true,"context_length":1048576},
            {"id":"kimi-k3.1-pro","supports_image_in":false,"supports_video_in":true},
            {"id":"k3.1-pro","supports_image_in":false,"supports_reasoning":false}]}""")
        for (route in listOf(Access.KIMI, Access.KIMI_CODE)) {
            val rows = parseModelCatalog(body, false, access = route).associateBy { it.id }
            val future = rows.getValue("future")
            assertEquals(1048576L, future.context)
            assertTrue(future.select(route.fresh()).vision)
            assertTrue(future.summary.contains("视频") && future.summary.contains("支持推理"))
            val other = rows.getValue(if (route == Access.KIMI) "kimi-k3.1-pro" else "k3.1-pro")
            val selected = other.select(route.fresh().copy(model = other.id, vision = true))
            assertFalse(selected.vision)
            assertThrows(IllegalArgumentException::class.java) { other.validateChoice(selected.copy(vision = true)) }
        }
        val generic = parseModelCatalog(body, false).single { it.id == "future" }
        assertFalse(generic.select(Access.QWEN.fresh()).vision)
    }

    @Test fun documentedSeedAndKimiModelsAcceptImagesButAutoDoesNotAssumeVision() {
        for (route in listOf(Access.ARK, Access.ARK_AGENT, Access.ARK_CODING)) {
            val rows = route.referenceModels()
            val mini = if (route == Access.ARK) "doubao-seed-2-0-mini-260428" else "doubao-seed-2.0-mini"
            for (id in listOf("doubao-seed-evolving", mini)) {
                assertTrue(rows.single { it.id == id }.select(route.fresh()).vision)
            }
            if (route != Access.ARK) assertFalse(rows.single { it.id == "ark-code-latest" }.select(route.fresh()).vision)
        }
        for (route in listOf(Access.KIMI, Access.KIMI_CODE)) {
            assertTrue(route.referenceModels().all { it.select(route.fresh()).vision })
        }
        assertTrue(Access.KIMI_CODE.referenceModels().none { it.id == "k3" || it.id == "k3-256k" })
    }

    @Test fun qianfanUsesDeclaredArchitectureAndRoutes() {
        val body = JSONObject("""{"data":[{"id":"v","model_name":"Vision","architecture":{"input_modalities":["image","text"],"output_modalities":["text"]},"context_length":8000,"endpoints":["/v2/responses"],"features":["function_call"]},{"id":"dead","status":"offline"}]}""")
        val rows = parseModelCatalog(body, false, access = Access.BAIDU)
        assertFalse(rows[0].chatAllowed)
        assertTrue(rows[1].summary.contains("工具调用"))
        assertTrue(rows[1].select(Access.BAIDU.fresh()).vision)
        assertEquals(ai.universal.agent.Protocol.RESPONSES,rows[1].select(Access.BAIDU.fresh()).protocol)
        assertThrows(IllegalArgumentException::class.java) { rows[1].validateChoice(Access.BAIDU.fresh()) }
    }

    @Test fun idAndStatusNormalizationIsProviderSpecific() {
        val row = JSONObject("""{"data":[{"id":"models/next","status":"pre-offline","display_name":"Sample","max_input_tokens":8192,"max_tokens":1024}]}""")
        assertEquals("next",parseModelCatalog(row, false, access = Access.GEMINI).single().id)
        val c = parseModelCatalog(row,false,access = Access.ANTHROPIC).single()
        assertEquals("models/next",c.id)
        assertEquals("Sample",c.name)
        assertEquals(8192L,c.context)
        assertTrue(parseModelCatalog(row,false,access = Access.TOKENHUB).single().summary.contains("即将下线"))
    }

    @Test fun batchIsTextOnlySelectsFlashAndAssignsDistinctProfiles() {
        val list = catalog("""{"id":"a","input_modalities":["text"],"output_modalities":["text"]},
            {"id":"audio","input_modalities":["text"],"output_modalities":["audio"]},
            {"id":"unverified"},
            {"id":"deepseek-flash","input_modalities":["image","text"],"output_modalities":["text"]}""")
        val p = list.chatProfiles(deepSeek.copy(apiKey = "unit-dev-local-secret"))
        assertEquals(listOf("deepseek-flash", "a"), p.map { it.model })
        assertNotEquals(p.first().id, p.last().id)
        assertTrue(p.first().vision)
        assertFalse(p.last().vision)
        assertTrue(p.none { it.web })
    }

    @Test fun webIsOptInForOldVaults() {
        val saved = deepSeek.copy(tools = true, web = true).encode()
        assertTrue(decodeProfile(saved).web)
        saved.remove("web")
        assertFalse(decodeProfile(saved).web)
    }

    @Test fun readsDeclaredMetadataAndAppliesVisionToKnownAndNewIds() {
        val model = catalog("""{
            "id":"new-flash","name":"Next Flash","context_window":1048576,"max_output_tokens":393216,
            "input_modalities":["text","image"],"output_modalities":["text"],
            "effort":{"supported_levels":["low","high","max"],"default_level":"high"},
            "api_capabilities":{"anthropic_messages":{"system_prompt_update":"in-history","tool_update":"addition-only"}}
        }""").single()
        assertEquals("Next Flash", model.name)
        assertEquals(1048576L, model.context)
        assertEquals(393216L, model.maxOutput)
        assertEquals("high", model.defaultEffort)
        assertTrue(model.summary.contains("in-history"))
        assertTrue(model.summary.contains("addition-only"))
        val p = model.select(deepSeek.copy(reasoning = "low"))
        assertTrue(p.vision)
        assertEquals("low", p.reasoning)
        assertEquals("new-flash", p.model)
    }

    @Test fun incompatibleCopiedSettingsAreResetAndBadOverridesRejected() {
        val model = catalog("""{"id":"pro","input_modalities":["text"],"effort":{"supported_levels":["high"]}}""").single()
        val p = model.select(deepSeek.copy(vision = true, reasoning = "max"))
        assertFalse(p.vision)
        assertEquals("", p.reasoning)
        model.validateChoice(p)
        assertThrows(IllegalArgumentException::class.java) { model.validateChoice(p.copy(vision = true)) }
        assertThrows(IllegalArgumentException::class.java) { model.validateChoice(p.copy(reasoning = "low")) }
    }

    @Test fun nonChatEntriesRemainVisibleAndMissingMetadataIsTolerated() {
        val models = catalog("""null,{},{"id":"z","context_window":-1,"effort":false,"input_modalities":[null]},
            {"id":"z"},{"id":"a","output_modalities":["audio"]}""")
        assertEquals(listOf("a","z"), models.map { it.id })
        assertFalse(models.first().chatAllowed)
        assertTrue(models.first().summary.contains("非文本输出"))
        assertThrows(IllegalArgumentException::class.java) { models.first().select(deepSeek) }
        assertNull(models.last().context)
        assertTrue(models.last().chatAllowed)
    }

    @Test fun doesNotDisplayEchoedKeyOrInterpretOtherProvidersAsDeepSeek() {
        val body = JSONObject("""{"data":[{"id":"echo-unit"},{"id":"m","name":"echo-unit","output_modalities":["audio"]}]}""")
        val listed = parseModelCatalog(body, true, "echo-unit").single()
        assertEquals("m", listed.id)
        assertFalse(listed.summary.contains("echo-unit"))
        val generic = parseModelCatalog(body, false, "echo-unit").single()
        assertTrue(generic.chatAllowed)
        assertFalse(generic.select(Access.QWEN.fresh()).vision)
    }
}
