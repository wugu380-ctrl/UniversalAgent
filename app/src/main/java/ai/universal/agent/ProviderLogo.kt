package ai.universal.agent

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.imageResource
import androidx.core.graphics.BitmapCompat
import androidx.compose.ui.unit.Dp

// Keep the billing platform separate from the product represented by a model ID.
internal enum class ProviderBrand(
    @DrawableRes val light: Int,
    @DrawableRes val dark: Int = light
) {
    DeepSeek(R.drawable.brand_deepseek),
    Zhipu(R.drawable.brand_zhipu, R.drawable.brand_zhipu_dark),
    MiMo(R.drawable.brand_mimo, R.drawable.brand_mimo_dark),
    Qwen(R.drawable.brand_qwen),
    Volcengine(R.drawable.brand_volcengine),
    Doubao(R.drawable.brand_doubao),
    MiniMax(R.drawable.brand_minimax),
    Kimi(R.drawable.brand_kimi, R.drawable.brand_kimi_dark),
    Hunyuan(R.drawable.brand_hunyuan),
    Spark(R.drawable.brand_spark),
    BaiduCloud(R.drawable.brand_baiducloud),
    OpenAI(R.drawable.brand_openai, R.drawable.brand_openai_dark),
    Claude(R.drawable.brand_claude),
    Gemini(R.drawable.brand_gemini)
}

internal val Access.brand: ProviderBrand get() = when (this) {
    Access.DEEPSEEK -> ProviderBrand.DeepSeek
    Access.GLM, Access.GLM_PLAN -> ProviderBrand.Zhipu
    Access.MIMO, Access.MIMO_PLAN -> ProviderBrand.MiMo
    Access.QWEN, Access.QWEN_PLAN, Access.BAILIAN, Access.BAILIAN_PLAN, Access.BAILIAN_CODING -> ProviderBrand.Qwen
    Access.ARK, Access.ARK_CODING, Access.ARK_AGENT -> ProviderBrand.Volcengine
    Access.MINIMAX, Access.MINIMAX_PLAN -> ProviderBrand.MiniMax
    Access.KIMI, Access.KIMI_CODE -> ProviderBrand.Kimi
    Access.TOKENHUB, Access.TENCENT_CODING, Access.TENCENT_PLAN, Access.TENCENT_TEAM, Access.HUNYUAN -> ProviderBrand.Hunyuan
    Access.SPARK, Access.SPARK_PLAN, Access.SPARK_CODING -> ProviderBrand.Spark
    Access.BAIDU, Access.BAIDU_PLAN, Access.BAIDU_TEAM, Access.BAIDU_CODING -> ProviderBrand.BaiduCloud
    Access.OPENAI -> ProviderBrand.OpenAI
    Access.ANTHROPIC -> ProviderBrand.Claude
    Access.GEMINI -> ProviderBrand.Gemini
}

internal val Access.entryBrand get() = if (this == Access.ARK) ProviderBrand.Doubao else brand

// Only recognised ID families on built-in routes carry product marks.
// Opaque endpoint IDs and automatic routers keep their platform logo.
internal fun Access.modelBrand(id: String): ProviderBrand {
    val key = id.trim().substringAfterLast('/').lowercase().replace('_', '-')
    return when {
        key.startsWith("doubao-") -> ProviderBrand.Doubao
        key.startsWith("kimi-") || key.startsWith("moonshot-") || key.startsWith("xopkimi") -> ProviderBrand.Kimi
        key.startsWith("deepseek-") || key.startsWith("xopdeepseek") -> ProviderBrand.DeepSeek
        key.startsWith("glm-") || key.startsWith("xopglm") -> ProviderBrand.Zhipu
        key.startsWith("minimax-") || key.startsWith("xminimax") -> ProviderBrand.MiniMax
        key.startsWith("qwen") || key.startsWith("xopqwen") || key.startsWith("xop3qwen") -> ProviderBrand.Qwen
        key.startsWith("mimo-v") -> ProviderBrand.MiMo
        key.startsWith("claude-") -> ProviderBrand.Claude
        key.startsWith("gemini-") -> ProviderBrand.Gemini
        key.startsWith("gpt-") -> ProviderBrand.OpenAI
        else -> brand
    }
}

@Composable
internal fun ProviderLogo(access: Access?, size: Dp, modelId: String? = null) {
    val brand = if (modelId == null) access?.entryBrand else access?.modelBrand(modelId)
    if (brand == null) {
        Icon(Icons.Outlined.Tune, null, Modifier.size(size), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        return
    }
    // App appearance can differ from the device's night-mode configuration.
    val darkSurface = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val bitmap = ImageBitmap.imageResource(if (darkSurface) brand.dark else brand.light)
    val pixels = with(LocalDensity.current) { size.roundToPx() }
    // Downsample in stages to keep the fine strokes legible at toolbar size.
    val scaled = remember(bitmap, pixels) {
        BitmapCompat.createScaledBitmap(bitmap.asAndroidBitmap(), pixels, pixels, null, false).asImageBitmap()
    }
    Image(
        bitmap = scaled,
        contentDescription = null, // the adjacent provider or model label names the item
        modifier = Modifier.size(size)
    )
}
