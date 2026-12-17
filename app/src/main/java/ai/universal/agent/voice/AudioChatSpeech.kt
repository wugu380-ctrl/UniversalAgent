package ai.universal.agent.voice

import ai.universal.agent.Access
import ai.universal.agent.Profile
import ai.universal.agent.access
import ai.universal.agent.net.decodeObject
import ai.universal.agent.validatePlanKey
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.Base64

/** One short recording. No chat context, caller-supplied request options or alternate billing route. */
internal object AudioChatSpeech {
    private const val PLAN_PATH = "/api/v1/services/aigc/multimodal-generation/generation"

    // Validate the original profile, but never construct a destination from its URL or model.
    private fun endpoint(access: Access): String = when (access) {
        Access.BAILIAN, Access.QWEN, Access.MIMO -> access.url + "/chat/completions"
        Access.BAILIAN_PLAN -> "https://token-plan.cn-beijing.maas.aliyuncs.com$PLAN_PATH"
        Access.QWEN_PLAN -> "https://token-plan.maas.qianwenaiapi.com$PLAN_PATH"
        else -> throw IllegalArgumentException("此入口未启用语音识别")
    }

    fun request(profile: Profile, wav: ByteArray): Request {
        val access = requireNotNull(profile.access) { "请使用官方语音识别入口" }
        val url = endpoint(access)
        access.validate(profile)
        profile.validatePlanKey()
        val key = profile.apiKey.trim()
        require(key.isNotEmpty() && key.all { it.code in 33..126 }) { "请检查语音识别密钥" }
        require(wav.isNotEmpty() && wav.size <= 44 + 16_000 * 2 * 60) { "录音为空或超过一分钟" }

        val data = "data:audio/wav;base64," + Base64.getEncoder().encodeToString(wav)
        val part = JSONObject().put("type", "input_audio")
            .put("input_audio", JSONObject().put("data", data))
        val messages = JSONArray().put(JSONObject().put("role", "user").put("content", JSONArray().put(part)))
        val body = JSONObject()
        if (access.plan) {
            // DashScope Token Plan has a separate model, envelope and response format.
            body.put("model", "qwen-audio-3.0-asr-flash")
                .put("input", JSONObject().put("messages", messages))
                .put("parameters", JSONObject().put("format", "wav").put("sample_rate", 16_000))
        } else {
            // Automatic language detection keeps mixed Chinese/English app names intact.
            body.put("model", if (access == Access.MIMO) "mimo-v2.5-asr" else "qwen3-asr-flash")
                .put("messages", messages).put("stream", false)
        }
        return Request.Builder().url(url)
            .header("Authorization", "Bearer $key")
            .post(body.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
            .build()
    }

    fun parse(access: Access, body: String): String {
        endpoint(access)
        val response = try {
            body.removePrefix("\uFEFF").decodeObject()
        } catch (_: Exception) {
            // JSON parsing errors can contain the original response text.
            invalid()
        }
        if (!response.isNull("error") || !response.isNull("code")) invalid()
        val value = if (access.plan) {
            response.optJSONObject("output")?.opt("text")
        } else {
            val choices = response.optJSONArray("choices") ?: invalid()
            if (choices.length() != 1) invalid()
            val choice = choices.optJSONObject(0) ?: invalid()
            if (choice.opt("finish_reason") != "stop") invalid()
            val message = choice.optJSONObject("message") ?: invalid()
            if (!message.isNull("refusal") || !message.isNull("tool_calls") ||
                (message.has("role") && message.opt("role") != "assistant")) invalid()
            message.opt("content")
        }
        val result = (value as? String)?.trim() ?: invalid()
        if (result.isBlank() || result.length > 64_000 ||
            result.any { it.isISOControl() && it !in "\t\r\n" }) invalid()
        return result
    }

    private fun invalid(): Nothing = throw IllegalArgumentException("未取得完整的语音识别文字")
}
