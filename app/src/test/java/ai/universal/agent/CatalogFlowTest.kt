package ai.universal.agent

import ai.universal.agent.models.ModelForm
import ai.universal.agent.models.eligibleIds
import ai.universal.agent.models.toggleGroup
import ai.universal.agent.net.CatalogModel
import ai.universal.agent.net.Gateway
import ai.universal.agent.net.ModelError
import ai.universal.agent.net.chatProfiles
import ai.universal.agent.net.parseModelCatalog
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class CatalogFlowTest {
    private fun template(route: Access) = route.fresh().copy(apiKey = when (route) {
        Access.TENCENT_CODING, Access.QWEN_PLAN, Access.BAILIAN_PLAN, Access.BAILIAN_CODING -> "sk-sp-unit-test"
        Access.TENCENT_PLAN -> "sk-tp-unit-test"
        Access.MIMO_PLAN -> "tp-unit-test"
        else -> "test-only"
    })

    @Test fun everyActiveRouteHasSelectableDocumentedOptionsButNoPreinstalledModel() {
        assertEquals(31, Access.entries.count { it.listModels })
        assertEquals(17, Access.entries.count { it.listModels && it.plan })
        assertEquals(14, Access.entries.count { it.listModels && !it.plan })
        for (route in Access.entries) {
            assertTrue(route.fresh().model.isBlank() && route.fresh().apiKey.isBlank())
            val reference = route.referenceModels()
            if (route == Access.HUNYUAN) {
                assertFalse(route.listModels)
                assertTrue(reference.isEmpty())
                continue
            }
            assertTrue(route.name, route.listModels && reference.isNotEmpty())
            assertEquals(route.referenceIds.distinct(), reference.map { it.id })
            assertTrue(route.name, reference.all { it.documented && it.bulkAllowed })
            val imports = reference.chatProfiles(template(route))
            assertEquals(route.name, reference.size, imports.size)
            assertTrue(imports.all { it.sameAccount(template(route)) && it.access == route && !it.tools })
            assertTrue(route.name, route.referenceIds.all { CatalogModel(it, access = route).bulkAllowed })
        }
        Gateway.validate(template(Access.QWEN_PLAN).copy(model = "auto", protocol = Protocol.RESPONSES))
    }

    @Test fun bailianUsesItsOwnAccountAndDocumentedModelListPerPlan() {
        val routes = listOf(Access.BAILIAN, Access.BAILIAN_PLAN, Access.BAILIAN_CODING, Access.QWEN, Access.QWEN_PLAN)
        val sameModel = routes.map { template(it).copy(model = "qwen3.7-plus") }
        assertEquals(sameModel, emptyList<Profile>().newModels(sameModel))
        assertEquals("auto", Access.BAILIAN_PLAN.referenceIds.first())
        assertFalse("auto" in Access.BAILIAN.referenceIds)
        assertEquals(listOf("qwen3.7-plus", "qwen3.6-plus", "kimi-k2.5", "glm-5", "MiniMax-M2.5", "qwen3.5-plus"),
            Access.BAILIAN_CODING.referenceIds)
        Gateway.validate(template(Access.BAILIAN_PLAN).copy(model = "auto", protocol = Protocol.RESPONSES))
    }

    @Test fun chooseOnlyVisibleChatRowsAndKeepPriorSelections() {
        val rows = listOf("auto", "qwen3.8-flash", "wan3.0-video", "unrecognised", "qwen4-max")
            .map { CatalogModel(it, access = Access.QWEN_PLAN) }
        val ids = rows.eligibleIds(setOf("qwen3.8-flash"))
        assertEquals(setOf("auto", "qwen4-max"), ids)
        assertEquals(setOf("auto"), ids.toggleGroup(setOf("qwen4-max")))
        assertEquals(ids, setOf("auto").toggleGroup(ids))
        assertTrue(ids.toggleGroup(ids).isEmpty())
    }

    @Test fun skipDuplicatesOnlyWithinTheSameConnection() {
        val original = Profile(baseUrl = "https://example.org/v1/", apiKey = "test", model = "a")
        val duplicate = original.newModelDraft().copy(model = "a", baseUrl = "https://example.org/v1")
        val otherKey = duplicate.copy(apiKey = "other")
        val otherHost = duplicate.copy(baseUrl = "https://example.com/v1")
        val otherPath = duplicate.copy(baseUrl = "https://example.org/other")
        val otherHeaders = duplicate.copy(headers = """{"X-Scope":"b"}""")
        val variants = listOf(otherKey, otherHost, otherPath, otherHeaders)
        assertEquals(variants, listOf(original).newModels(variants + duplicate + otherKey))
        assertFalse(template(Access.MINIMAX).sameAccount(template(Access.MINIMAX_PLAN)))
    }

    @Test fun changingModelsDoesNotTransferSettingsOrGrants() {
        val original = template(Access.QWEN_PLAN).copy(model = "auto", name = "auto", tools = true,
            web = true, params = """{"n_custom":2}""", maxTokens = 256, temperature = 0.7)
        val draft = original.newModelDraft()
        assertNotEquals(original.id, draft.id)
        assertTrue(draft.sameAccount(original))
        assertTrue(draft.model.isEmpty() && !draft.tools && !draft.web && draft.params.isEmpty())
        val selection = CatalogModel("qwen3.8-flash", access = Access.QWEN_PLAN).select(original)
        val form = ModelForm(original).withProfile(selection, fromList = true)
        assertTrue(form.tokens.isEmpty() && form.temperature.isEmpty())
        val next = form.validated(true)
        assertTrue(next.vision && !next.tools && !next.web && next.name.isBlank())
        assertNull(next.maxTokens)
        assertNull(next.temperature)
    }

    @Test fun googleNativePaginationUsesOnlyPageTokensAndHandlesMethods() = runBlocking {
        val queries = mutableListOf<Map<String, String>>()
        val rows = Gateway.readCatalogPages(template(Access.GEMINI)) { query ->
            queries.add(query)
            if (queries.size == 1) JSONObject("""{"models":[{"name":"models/gemini-4-neon",
                "supportedGenerationMethods":["generateContent"],"inputTokenLimit":1000}],
                "nextPageToken":"test-page"}""")
            else JSONObject("""{"models":[{"name":"models/gemini-4-neon"},
                {"name":"models/vec","supportedGenerationMethods":["embedContent"]},
                {"name":"models/gemini-4-live"},{"name":"models/gemini-3.8-flash-tts"}]}""")
        }
        assertEquals(listOf(mapOf("pageSize" to "100"), mapOf("pageSize" to "100", "pageToken" to "test-page")), queries)
        assertEquals(4, rows.size)
        assertEquals("gemini-4-neon", rows.single { it.bulkAllowed }.id)
        assertEquals(1000L, rows.first().context)
        assertTrue(rows.drop(1).none { it.chatAllowed })
    }

    @Test fun repeatedCursorFailsWithoutReturningAPartialCatalog() {
        assertThrows(ModelError::class.java) {
            runBlocking {
                Gateway.readCatalogPages(template(Access.ANTHROPIC)) {
                    JSONObject("""{"data":[{"id":"claude-sonnet-5-5"}],"has_more":true,"last_id":"stuck"}""")
                }
            }
        }
    }

    @Test fun doNotMergeReferenceRowsIntoLiveLists() = runBlocking {
        val rows = Gateway.readCatalogPages(template(Access.QWEN_PLAN)) {
            assertTrue(it.isEmpty())
            JSONObject("""{"data":[{"id":"auto"},{"id":"auto"},{"id":"sk-sp-unit-test"}]}""")
        }
        assertEquals(listOf("auto"), rows.map { it.id })
        assertFalse(rows.first().documented)
    }
}
