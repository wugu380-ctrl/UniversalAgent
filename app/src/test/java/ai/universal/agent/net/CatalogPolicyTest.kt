package ai.universal.agent.net

import ai.universal.agent.Access
import ai.universal.agent.Auth
import ai.universal.agent.Profile
import ai.universal.agent.Protocol
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class CatalogPolicyTest {
    @Test fun providerTypesOverrideIdsAndRespectServiceStatus() {
        val ark = JSONObject("""{"data":[{"id":"gpt-4o","domain":"ImageGeneration"},
            {"id":"m1","domain":"VideoGeneration"},{"id":"m2","domain":"3DGeneration"},
            {"id":"m3","domain":"Audio"},{"id":"m4","domain":"Embedding"},
            {"id":"qwen4-max","status":"Shutdown"}]}""")
        val items = parseModelCatalog(ark, false, access = Access.ARK)
        assertEquals(6, items.size)
        assertTrue(items.none { it.chatAllowed })
        val baidu = JSONObject("""{"data":[{"id":"a","type":"chat","status":"active"},
            {"id":"b","type":"chat","status":"new"},{"id":"c","type":"chat","status":"soon_offline"},
            {"id":"d","type":"chat","status":"offline"}]}""")
        assertEquals(listOf("a", "b", "c"), parseModelCatalog(baidu, false, access = Access.BAIDU)
            .filter { it.bulkAllowed }.map { it.id })
        for (access in listOf(Access.TENCENT_CODING, Access.TENCENT_PLAN)) {
            assertTrue(ids(access, listOf("tc-code-latest")).single().bulkAllowed)
        }
    }

    private fun ids(access: Access?, ids: List<String>): List<CatalogModel> {
        val data = JSONArray()
        ids.forEach { data.put(JSONObject().put("id", it)) }
        return parseModelCatalog(JSONObject().put("data", data), false, access = access)
    }

    @Test fun qwenPlanSeparatesFifteenChatModelsFromTenSpecialists() {
        val chat = listOf("qwen3.8-flash", "auto", "qwen4-max", "qwen3.8-max", "qwen3.7-max",
            "qwen3.7-plus", "qwen3.6-flash", "deepseek-v4.1-flash", "deepseek-v4.1-flash-1017",
            "deepseek-v4-pro", "deepseek-v4-pro-0813", "deepseek-v4-flash-0731", "glm-5.4", "glm-5.3", "glm-5.2")
        val other = listOf("decision-model", "decision-model-preview", "wan2.7-image", "wan2.7-image-pro",
            "qwen-image-3.0-pro", "wan3.0-video", "happywan", "qwen-audio-3.0-tts-plus",
            "qwen-audio-3.0-asr-flash", "qwen-audio-3.0-realtime-plus")
        val rows = ids(Access.QWEN_PLAN, chat + other + "auto")
        assertEquals(25, rows.size)
        assertEquals(chat.sorted(), rows.filter { it.bulkAllowed }.map { it.id })
        assertEquals(mapOf("图片" to 3, "语音" to 3, "视频" to 2, "决策" to 2),
            rows.filterNot { it.chatAllowed }.groupingBy { it.kindLabel }.eachCount())
        val base = Access.QWEN_PLAN.fresh().copy(apiKey = "sk-sp-test", model = "auto",
            tools = true, web = true, vision = true, params = """{"extra":1}""", reasoning = "high",
            maxTokens = 32, temperature = 0.5)
        val profiles = rows.chatProfiles(base)
        assertEquals(15, profiles.map { it.id }.distinct().size)
        assertTrue(profiles.all { it.name == it.model && !it.tools && !it.web && !it.pdf &&
            it.params.isEmpty() && it.maxTokens == null && it.temperature == null && it.reasoning.isEmpty() })
        assertTrue(profiles.single { it.model == "qwen3.8-flash" }.vision)
        assertFalse(profiles.single { it.model == "auto" }.vision)
        assertThrows(IllegalArgumentException::class.java) { rows.chatProfiles(base.copy(apiKey = "")) }
    }

    @Test fun customProxyKeepsUnknownManualAndHonoursExplicitArchitecture() {
        val body = JSONObject("""{"data":[{"id":"custom","architecture":{"input_modalities":["image","text"],
            "output_modalities":["text"]}},{"id":"not-specified"},{"id":"gpt-4o","status":"OFFLINE"}]}""")
        val rows = parseModelCatalog(body, false)
        val base = Profile(baseUrl = "https://example.org/v1", auth = Auth.NONE, protocol = Protocol.RESPONSES,
            model = "previous", params = """{"old":true}""", pdf = true, vision = true, tools = true)
        val only = rows.chatProfiles(base).single()
        assertEquals("custom", only.model)
        assertTrue(only.vision)
        assertFalse(rows.single { it.id == "gpt-4o" }.chatAllowed)
        val manual = rows.single { it.id == "not-specified" }.select(base)
        assertTrue(!manual.vision && !manual.pdf && !manual.tools && manual.params.isEmpty())
    }

    @Test fun specialistIdsStayVisibleButCannotBeSelectedEvenInFallbacks() {
        val other = listOf("text-embedding-3-small", "BAAI/bge-reranker-v2-m3", "gpt-image-1",
            "gemini-2.5-flash-preview-tts", "doubao-seedance-1-0", "whisper-1", "gpt-4o-realtime-preview")
        for (row in ids(null, other) + other.map { fallbackModel(it, Access.OPENAI) }) {
            assertFalse(row.id, row.bulkAllowed)
            assertTrue(row.summary.contains(row.kindLabel))
            assertThrows(IllegalArgumentException::class.java) { row.select(Profile()) }
        }
    }
}
