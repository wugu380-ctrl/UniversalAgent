package ai.universal.agent

import org.junit.Assert.*
import org.junit.Test

class ProviderBrandTest {
    @Test fun eachVendorHasOneDistinctMarkAcrossBillingRoutes() {
        val routes = Access.entries.filter { it.listModels }
        assertEquals(31, routes.size)
        assertEquals(13, routes.map { it.brand }.distinct().size)
        assertEquals(ProviderBrand.entries.toSet() - ProviderBrand.Doubao, routes.map { it.brand }.toSet())
        assertEquals(14, ProviderBrand.entries.map { it.light }.distinct().size)
        assertEquals(14, ProviderBrand.entries.map { it.dark }.distinct().size)
        for (route in routes.filter { it.plan }) {
            val metered = routes.single { !it.plan && (it.company == route.company ||
                (route.brand == ProviderBrand.Hunyuan && it == Access.TOKENHUB)) }
            assertEquals(metered.brand, route.brand)
        }
        assertEquals(setOf(Access.QWEN, Access.QWEN_PLAN, Access.BAILIAN, Access.BAILIAN_PLAN, Access.BAILIAN_CODING),
            routes.filter { it.brand == ProviderBrand.Qwen }.toSet())
        assertNotEquals(Access.QWEN.company, Access.BAILIAN.company)
        assertEquals(Access.TOKENHUB.brand, Access.HUNYUAN.brand)
    }

    @Test fun brandingDependsOnTheSavedConnectionNotFreeTextOrModelName() {
        val qwen = Access.QWEN_PLAN.fresh().copy(model = "deepseek-v4-pro", name = "OpenAI")
        assertEquals(ProviderBrand.Qwen, qwen.access?.brand)
        val custom = Profile(provider = "OpenAI", baseUrl = Access.OPENAI.url, model = "gpt-6-luna")
        assertNull(custom.access?.brand)
    }

    @Test fun productLogosFollowTheModelWhileTheAccountKeepsItsBillingSource() {
        assertEquals("豆包 · 火山方舟", Access.ARK.entryName)
        assertEquals("Kimi · 月之暗面", Access.KIMI.entryName)
        assertEquals(ProviderBrand.Doubao, Access.ARK.entryBrand)
        assertEquals(ProviderBrand.Volcengine, Access.ARK_AGENT.entryBrand)
        assertEquals(ProviderBrand.Doubao, Access.ARK_CODING.modelBrand("Doubao-Seed-2.1-Pro"))
        assertEquals(ProviderBrand.Volcengine, Access.ARK.modelBrand("ep-1234"))
        assertEquals(ProviderBrand.Volcengine, Access.ARK_CODING.modelBrand("ark-code-latest"))
        assertEquals(ProviderBrand.Kimi, Access.ARK.modelBrand("kimi-k3-1-pro-261024"))
        assertEquals(ProviderBrand.Kimi, Access.SPARK_PLAN.modelBrand("xopkimik26"))
        assertEquals(ProviderBrand.DeepSeek, Access.SPARK_CODING.modelBrand("xopdeepseekv4pro"))
        assertEquals(ProviderBrand.MiniMax, Access.SPARK_CODING.modelBrand("xminimaxm25"))
        assertEquals(ProviderBrand.Hunyuan, Access.TENCENT_TEAM.modelBrand("auto"))
        assertEquals(ProviderBrand.BaiduCloud, Access.BAIDU_CODING.modelBrand("qianfan-code-latest"))
        assertEquals(ProviderBrand.DeepSeek, Access.TENCENT_PLAN.modelBrand("deepseek/deepseek-flash"))
        assertEquals(ProviderBrand.Zhipu, Access.QWEN_PLAN.modelBrand("glm-5.4"))
        assertTrue(Access.ARK.matches("Seed"))
    }

    @Test fun shortTitlesPreserveRequestIdsAndUserAliases() {
        val id = "doubao-seed-2-1-lite-260915"
        val ark = Access.ARK.fresh().copy(model = id)
        assertEquals(id, ark.model)
        assertEquals("豆包 Seed 2.1 Lite", ark.label)
        assertEquals("火山方舟 · 按量 API", ark.serviceLabel)
        assertEquals("自定义名称", ark.copy(name = "自定义名称").label)
        assertEquals(id, Profile(model = id).label)
        assertEquals("Kimi K3.1 Pro", Access.KIMI.fresh().copy(model = "kimi-k3.1-pro").label)
    }

    @Test fun lightAndDarkMarksAreDistinctWhenNeeded() {
        val variants = ProviderBrand.entries.filter { it.light != it.dark }.toSet()
        assertEquals(setOf(ProviderBrand.Kimi, ProviderBrand.OpenAI, ProviderBrand.Zhipu, ProviderBrand.MiMo), variants)
        assertTrue(ProviderBrand.entries.all { it.light != 0 && it.dark != 0 })
    }
}
