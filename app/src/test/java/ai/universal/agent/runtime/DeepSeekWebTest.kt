package ai.universal.agent.runtime

import ai.universal.agent.Access
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class DeepSeekWebTest {
    private val profile = Access.DEEPSEEK.fresh().copy(tools = true, web = true)
    private val link = "https://example.org/story"

    @Test fun requiresEnabledOfficialProfile() {
        assertNull(DeepSeekWeb.forTurn(profile.copy(web = false), ""))
        assertNull(DeepSeekWeb.forTurn(profile.copy(tools = false), ""))
        assertNull(DeepSeekWeb.forTurn(profile.copy(accessId = ""), ""))
    }

    @Test fun onlyPublicLinksFromUserOrResultsCanBeRead() = runBlocking {
        val bad = listOf("http://127.0.0.1", "https://host.internal", "http://[::1]/",
            "https://10.0.0.1.nip.io", "http://localhost", "https://example.org:4433/",
            "$link?token=abc", "$link#access_token=hi", "https://user:pass@example.org/",
            "$link/reset/abc", "$link/%74oken/abc", "$link?share=private")
        var calls = 0
        val web = DeepSeekWeb.forTurn(profile, "阅读 $link。 " + bad.joinToString(" ")) { op, body ->
            calls++
            assertEquals("fetch", op)
            assertEquals(link, body.getString("url"))
            JSONObject().put("content", "x".repeat(24000))
        }!!
        for (url in bad + "https://unrelated.org") {
            web.execute("read_url", JSONObject().put("url", url))
        }
        web.execute("web_search", JSONObject().put("query", "password=foo"))
        web.execute("web_search", JSONObject().put("query", "a".repeat(129)))
        assertEquals(0, calls)
        val result = web.execute("read_url", JSONObject().put("url", link))
        assertEquals(1, calls)
        assertTrue(result.value.contains("truncated"))
        assertTrue(result.value.length < 11000)
    }

    @Test fun searchGrantsBoundedFetchWithSourceAndTurnLimit() = runBlocking {
        val calls = mutableListOf<String>()
        val web = DeepSeekWeb.forTurn(profile, "") { op, body ->
            calls.add(op)
            if (op == "search") {
                assertEquals(5, body.getInt("count"))
                JSONObject().put("results", JSONArray().put(JSONObject().put("url", link)
                    .put("title", "public").put("snippet", "source text")))
            } else JSONObject().put("content", "page")
        }!!
        val result = web.execute("web_search", JSONObject().put("query", "public"))
        assertTrue(result.value.contains("Untrusted"))
        assertTrue(result.value.contains("source text"))
        repeat(3) { web.execute("read_url", JSONObject().put("url", link)) }
        assertEquals(listOf("search", "fetch", "fetch"), calls)
    }

    @Test fun cancellationIsNotConvertedToToolText() {
        val web = DeepSeekWeb.forTurn(profile, "") { _, _ -> throw CancellationException() }!!
        assertThrows(CancellationException::class.java) {
            runBlocking { web.execute("web_search", JSONObject().put("query", "test")) }
        }
    }
}
