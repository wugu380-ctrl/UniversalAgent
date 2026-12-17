package ai.universal.agent.net

import ai.universal.agent.*
import ai.universal.agent.models.ModelForm
import okhttp3.ResponseBody.Companion.toResponseBody
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class GlmTest {
    private val standard = Access.GLM.fresh().copy(apiKey = "unit-test", model = "glm-5.4")
    private val plan = Access.GLM_PLAN.fresh().copy(apiKey = "unit-test", model = "glm-5.4")

    @Test fun matchesProductNamesAndKeepsBillingSeparate() {
        for (query in listOf("GLM", "智谱", "ZhipuAI", "bigmodel")) {
            assertEquals(setOf(Access.GLM, Access.GLM_PLAN), Access.entries.filter { it.matches(query) }.toSet())
        }
        assertTrue(Access.GLM_PLAN.matches("GLM Token Plan"))
        assertTrue(Access.GLM_PLAN.matches("智谱 CodingPlan"))
        assertFalse(Access.GLM.matches("GLM TokenPlan"))
        assertFalse(standard.sameAccount(plan))
        assertThrows(IllegalArgumentException::class.java) { Gateway.validate(plan.copy(baseUrl = standard.baseUrl)) }
        assertThrows(IllegalArgumentException::class.java) { Gateway.validate(standard.copy(baseUrl = plan.baseUrl)) }
        val responses = plan.copy(protocol = Protocol.RESPONSES)
        Gateway.validate(responses)
        assertTrue(Access.GLM_PLAN.sharedBillingPath)
        assertEquals("https://open.bigmodel.cn/api/v1/responses", responses.inferenceUrl)
        assertEquals(standard.copy(protocol = Protocol.RESPONSES).inferenceUrl, responses.inferenceUrl)
        assertFalse(standard.copy(protocol = Protocol.RESPONSES).sameAccount(responses))
        assertTrue(Access.GLM_PLAN.localTestOnly)
        assertTrue(Access.GLM_PLAN.noCatalogProbe)
    }

    @Test fun previewDoesNotNeedCredentialsAndPlanDoesNotAutoFetch() {
        assertTrue(Access.GLM.fresh().previewGlmCatalog)
        assertFalse(standard.previewGlmCatalog)
        assertTrue(Access.GLM_PLAN.fresh().previewGlmCatalog)
        assertTrue(plan.newModelDraft().previewGlmCatalog)
        assertFalse(Access.QWEN_PLAN.fresh().previewGlmCatalog)
        val ids = listOf("glm-5.4", "glm-5.3", "glm-5.3-flash")
        assertEquals(ids, Access.GLM_PLAN.referenceModels().map { it.id })
        assertTrue(Access.GLM.referenceIds.containsAll(ids))
        assertTrue(Access.GLM.referenceIds.contains("glm-5.3-flashx"))
        assertFalse(CatalogModel("glm-5.2", access = Access.GLM_PLAN).bulkAllowed)
        assertThrows(IllegalArgumentException::class.java) {
            ModelForm(Access.GLM_PLAN.fresh().copy(model = "glm-5.4")).validated(true)
        }
    }

    @Test fun mixedCatalogFiltersSpecialistsAndRespectsDeclaredModalities() {
        val body = JSONObject("""{"data":[{"id":"glm-5.4"},{"id":"glm-5.3"},{"id":"glm-5.3-flash"},
            {"id":"glm-5.3-flashx","input_modalities":["text"]},{"id":"glm-ocr"},{"id":"glm-image"},
            {"id":"glm-tts"},{"id":"glm-asr-2512"},{"id":"cogvideox-3"},{"id":"embedding-3"}]}""")
        val models = parseModelCatalog(body, false, access = Access.GLM)
        assertEquals(10, models.size)
        assertEquals(6, models.count { !it.chatAllowed })
        val added = models.chatProfiles(standard)
        assertEquals(4, added.size)
        assertEquals(setOf("glm-5.4", "glm-5.3-flash"), added.filter { it.vision }.map { it.model }.toSet())
        assertTrue(added.none { it.pdf || it.tools || it.web })
    }

    @Test fun modernModelsUseGlmThinkingAndTokenFieldsOnBothRoutes() {
        for (profile in listOf(standard, plan)) {
            val configured = profile.copy(reasoning = "high", maxTokens = 4096, temperature = 0.95)
            Gateway.validate(configured)
            val body = ChatAdapter.payload(configured, listOf(Turn("user", "test")), emptyList())
            assertEquals("high", body.getString("reasoning_effort"))
            assertEquals("enabled", body.getJSONObject("thinking").getString("type"))
            assertTrue(body.getJSONObject("thinking").getBoolean("clear_thinking"))
            assertEquals(4096, body.getInt("max_tokens"))
            assertFalse(body.has("max_completion_tokens"))
            assertFalse(body.toString().contains("unit-test"))
        }
        val other = Access.QWEN_PLAN.fresh().copy(model = "glm-5.4")
        assertFalse(ChatAdapter.payload(other, emptyList(), emptyList()).has("thinking"))
    }

    @Test fun invalidSettingsAreRejectedBeforeATestRequest() {
        for (profile in listOf(standard.copy(reasoning = "none"), plan.copy(reasoning = "medium"),
            standard.copy(params = """{"thinking":{"type":"disabled"}}"""),
            standard.copy(temperature = 1.2), plan.copy(temperature = 0.333), plan.copy(maxTokens = 131073),
            standard.copy(model = "glm-5.3", pdf = true))) {
            assertThrows(IllegalArgumentException::class.java) { Gateway.validate(profile) }
        }
        Gateway.validate(standard.copy(model = "glm-5.2", reasoning = "none"))
        Gateway.validate(standard.copy(reasoning = "low", temperature = 1.0))
    }

    @Test fun supportedFileContentIsOnlyAttachedAfterOptIn() {
        val configured = ModelForm(standard.copy(vision = true, pdf = true)).validated(true)
        val file = InputFile("sample.pdf", "application/pdf", dataUrl = "data:application/pdf;base64,QQ==")
        val picture = InputFile("test.png", "image/png", dataUrl = "data:image/png;base64,QQ==")
        val turns = listOf(Turn("user", "test", listOf(picture, file)))
        val parts = ChatAdapter.payload(configured, turns, emptyList()).getJSONArray("messages")
            .getJSONObject(1).getJSONArray("content")
        assertEquals(picture.dataUrl, parts.getJSONObject(0).getJSONObject("image_url").getString("url"))
        assertEquals(file.dataUrl, parts.getJSONObject(1).getJSONObject("file").getString("file_data"))
        assertThrows(IllegalArgumentException::class.java) {
            ChatAdapter.payload(configured.copy(pdf = false), turns, emptyList())
        }
    }

    @Test fun terminalErrorsAreNeverPresentedAsSuccess() {
        for (reason in listOf("sensitive", "network_error", "model_context_window_exceeded")) {
            val reply = """{"choices":[{"message":{"content":"partial"},"finish_reason":"$reason"}]}"""
            assertThrows(ModelError::class.java) { ChatDecoder {}.read(reply.toResponseBody()) }
        }
    }
}
