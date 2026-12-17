package ai.universal.agent.voice

import ai.universal.agent.Access
import ai.universal.agent.Auth
import ai.universal.agent.Profile
import ai.universal.agent.access
import ai.universal.agent.net.decodeObject
import ai.universal.agent.validatePlanKey
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Base64

/** Fixed, non-streaming speech endpoints. No chat payload, conversation ID or custom headers. */
internal object DirectSpeech {
    private const val HEADER = 44
    private const val GLM_MODEL = "glm-asr-2512"
    private const val MINIMAX_MODEL = "asr-1.0"
    private const val INVALID_REPLY = "语音服务未返回有效的识别文字"

    private fun endpoint(route: Access) = when (route) {
        Access.DEEPSEEK -> "https://api.deepseek.com/v1/tools/asr"
        Access.GLM -> "https://open.bigmodel.cn/api/paas/v4/audio/transcriptions"
        Access.TOKENHUB -> "https://tokenhub.tencentmaas.com/v1/tenlai/asrproxy/hy/sentence_recognition"
        // MiniMax selects the billing product from the caller's key on the same endpoint.
        Access.MINIMAX, Access.MINIMAX_PLAN -> "https://api.minimax.cn/v1/speech_to_text"
        else -> throw IllegalArgumentException("此入口未启用语音识别")
    }

    fun request(profile: Profile, wav: ByteArray): Request {
        val route = requireNotNull(profile.access) { "请使用官方语音识别入口" }
        val url = endpoint(route)
        route.validate(profile)
        profile.validatePlanKey()
        require(profile.auth == Auth.BEARER && profile.apiKey.isNotEmpty() &&
            profile.apiKey.all { it.code in 33..126 }) { "请检查语音服务的 API 密钥" }
        require(profile.headers.isBlank() || runCatching { profile.headers.decodeObject().length() == 0 }.getOrDefault(false)) {
            "语音识别不支持自定义请求头"
        }
        val seconds = profile.limitSeconds
        require(wav.size <= HEADER + seconds * HZ * 2) { "本次录音最长 $seconds 秒" }
        require(isPcmWave(wav)) { "录音格式无效，请重新录制" }
        val body = if (route == Access.TOKENHUB) tencentBody(wav) else multipart(route, wav)
        return Request.Builder().url(url)
            .header("Authorization", "Bearer ${profile.apiKey}")
            .post(body).build()
    }

    private fun multipart(route: Access, wav: ByteArray): RequestBody {
        val form = MultipartBody.Builder().setType(MultipartBody.FORM)
        when (route) {
            Access.DEEPSEEK -> Unit
            Access.GLM -> {
                form.addFormDataPart("model", GLM_MODEL)
                form.addFormDataPart("stream", "false")
            }
            Access.MINIMAX, Access.MINIMAX_PLAN -> form.addFormDataPart("model", MINIMAX_MODEL)
            else -> throw IllegalArgumentException("不支持此语音接口")
        }
        form.addFormDataPart("file", "speech.wav", wav.toRequestBody("audio/wav".toMediaType()))
        return form.build()
    }

    private fun tencentBody(wav: ByteArray): RequestBody {
        val data = Base64.getEncoder().encodeToString(wav)
        require(data.length <= 3_000_000) { "录音超过腾讯语音识别大小限制" }
        return JSONObject().put("model", "hy-asr-3.0")
            .put("source_type", 1).put("voice_encode_format", "wav")
            .put("data_len", wav.size).put("data", data)
            .toString().toRequestBody("application/json; charset=utf-8".toMediaType())
    }

    // Accept only the recorder's fixed PCM header. Reject ancillary chunks and trailing data.
    private fun isPcmWave(wav: ByteArray): Boolean {
        if (wav.size < HEADER + 2 || wav.size % 2 != 0) return false
        val data = ByteBuffer.wrap(wav).order(ByteOrder.LITTLE_ENDIAN)
        fun tag(at: Int, name: String) = name.indices.all { wav[at + it] == name[it].code.toByte() }
        return tag(0, "RIFF") && data.getInt(4) == wav.size - 8 &&
            tag(8, "WAVEfmt ") && data.getInt(16) == 16 &&
            data.getShort(20).toInt() == 1 && data.getShort(22).toInt() == 1 &&
            data.getInt(24) == HZ && data.getInt(28) == HZ * 2 &&
            data.getShort(32).toInt() == 2 && data.getShort(34).toInt() == 16 &&
            tag(36, "data") && data.getInt(40) == wav.size - HEADER
    }

    fun parse(access: Access, body: String): String {
        endpoint(access)
        require(body.length in 2..262_144 && '\u0000' !in body) { INVALID_REPLY }
        val result = try {
            body.removePrefix("\uFEFF").decodeObject()
        } catch (_: Exception) {
            // Android's JSON exceptions may quote the full response, including private speech.
            throw IllegalArgumentException(INVALID_REPLY)
        }
        require(!result.has("error") && !result.has("code") && !result.has("error_code") &&
            !result.has("delta") && !result.has("choices") && !result.has("type")) { INVALID_REPLY }
        if (access == Access.DEEPSEEK && result.has("duration_ms")) {
            val duration = result.opt("duration_ms")
            require((duration is Int || duration is Long) && (duration as Number).toLong() in 0L..120_000L) {
                INVALID_REPLY
            }
        }
        if (access == Access.GLM && result.has("model")) {
            require(result.opt("model") == GLM_MODEL) { INVALID_REPLY }
        }
        if (access.isMiniMax) {
            require(!result.has("finish") && !result.has("base_resp")) { INVALID_REPLY }
            if (result.has("duration")) {
                val duration = result.opt("duration")
                require(duration is Number && duration.toDouble() in 0.0..500.0) { INVALID_REPLY }
            }
        }
        val text = if (access == Access.TOKENHUB) tencentText(result) else result.opt("text")
        require(text is String && text.length <= 64_000 &&
            text.any { !it.isWhitespace() && it.category != CharCategory.FORMAT } &&
            text.none { it.isISOControl() && it !in "\r\n\t" }) { INVALID_REPLY }
        return text.trim()
    }

    private fun tencentText(result: JSONObject): Any? {
        val output = requireNotNull(result.optJSONObject("output")) { INVALID_REPLY }
        require(!output.has("error") && !output.has("code")) { INVALID_REPLY }
        // The field table puts status at the root, the official example nests it in output.
        val statuses = listOfNotNull(result.opt("status"), output.opt("status"))
        require(statuses.isNotEmpty() && statuses.all { it == "completed" }) { INVALID_REPLY }
        return output.opt("text")
    }
}
