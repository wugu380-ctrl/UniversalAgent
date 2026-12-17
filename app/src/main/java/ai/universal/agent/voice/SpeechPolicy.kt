package ai.universal.agent.voice

import ai.universal.agent.Access
import ai.universal.agent.Profile
import ai.universal.agent.access
import ai.universal.agent.net.Gateway
import org.json.JSONObject
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.sqrt

internal const val HZ = 16_000
internal const val FRAME = 320 // 20 ms
internal const val OFFLINE_NAME = "本机离线 · 中文优先"

internal val Access.asrName: String? get() = when (this) {
    Access.DEEPSEEK -> "DeepSeek ASR"
    Access.GLM -> "glm-asr-2512"
    Access.TOKENHUB -> "hy-asr-3.0"
    Access.MINIMAX, Access.MINIMAX_PLAN -> "asr-1.0"
    Access.ARK_AGENT -> "doubao-seed-asr-2.0"
    Access.BAILIAN, Access.QWEN -> "qwen3-asr-flash"
    Access.MIMO -> "mimo-v2.5-asr"
    Access.BAILIAN_PLAN, Access.QWEN_PLAN -> "qwen-audio-3.0-asr-flash"
    else -> null
}

internal val Profile?.limitSeconds: Int get() = when (this?.access) {
    null -> 90
    Access.GLM -> 30
    else -> 60
}

internal val Profile.speechReady: Boolean get() = model.isNotBlank() && access?.asrName != null && runCatching {
    Gateway.validate(this, requireModel = false)
    require(headers.isBlank() || JSONObject(headers).length() == 0)
}.isSuccess

// A changed or deleted profile must never switch to a different cloud account.
internal fun List<Profile>.voiceAccount(id: String?): Profile? =
    if (id.isNullOrEmpty()) null else singleOrNull { it.id == id }?.takeIf { it.speechReady }

internal data class SpeechRoute(val source: Profile?, val offline: Boolean = false) {
    val visible get() = source != null || offline
}

internal fun speechRoute(current: Profile?, profiles: List<Profile>, pinned: String?, offline: Boolean,
                         unavailable: Set<String> = emptySet()): SpeechRoute = when {
        offline -> SpeechRoute(null, true)
        pinned != null -> SpeechRoute(profiles.voiceAccount(pinned)?.takeUnless { pinned in unavailable })
        else -> SpeechRoute(current?.takeIf { it.id !in unavailable && it.speechReady })
    }

internal fun speechRejected(status: Int, body: String = ""): Boolean {
    if (status in setOf(401, 403, 404, 405, 501)) return true
    if (status !in setOf(400, 422)) return false
    val obj = runCatching { JSONObject(body) }.getOrNull() ?: return false
    val code = (obj.optJSONObject("error") ?: obj).optString("code").lowercase()
    return code in setOf("model_not_found", "model_not_supported", "invalid_api_key", "modelnotfound",
        "permission_denied", "accessdenied", "model_access_denied")
}

internal fun speechText(raw: String): String {
    val clean = raw.trim()
    require(clean.length <= 64000 && clean.none {
        (it.isISOControl() && it !in "\n\r\t") || it in '\u202a'..'\u202e' || it in '\u2066'..'\u2069'
    })
    return clean
}

internal fun wav16(pcm: ShortArray, count: Int): ByteArray {
    require(count in 1..minOf(pcm.size, HZ * 60))
    val bytes = count * 2
    return ByteBuffer.allocate(44 + bytes).order(ByteOrder.LITTLE_ENDIAN).apply {
        put("RIFF".toByteArray()).putInt(36 + bytes).put("WAVEfmt ".toByteArray())
        putInt(16).putShort(1).putShort(1).putInt(HZ).putInt(HZ * 2).putShort(2).putShort(16)
        put("data".toByteArray()).putInt(bytes)
        asShortBuffer().put(pcm, 0, count)
    }.array()
}

// Energy gate for non-streaming APIs. No network request for digital silence or a single click.
internal class SpeechGate(private val tailMs: Int) {
    private var noise = 90.0
    private var active = 0
    private var quiet = 0
    var count = 0
        private set
    var level = 0f
        private set
    val heard get() = active >= HZ / 9
    val timedOut get() = !heard && count >= 8 * HZ
    val ended get() = heard && quiet >= tailMs * (HZ / 1000)

    fun accept(frame: ShortArray) {
        require(frame.isNotEmpty())
        var power = 0.0
        for (v in frame) power += v.toDouble() * v
        val rms = sqrt(power / frame.size)
        level = (sqrt(rms / 5000.0)).toFloat().coerceIn(0f, 1f)
        if (rms > maxOf(105.0, noise * 2.8)) {
            active += frame.size
            quiet = 0
        } else {
            quiet += frame.size
            if (!heard && quiet >= HZ / 4) active = 0
            noise = (noise * 0.94 + rms * 0.06).coerceIn(18.0, 1600.0)
        }
        count += frame.size
    }
}
