package ai.universal.agent.data

import ai.universal.agent.*
import ai.universal.agent.life.LifeAction
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

enum class Phase { RUNNING, DONE, STOPPED, FAILED }

data class Entry(
    val role: String,
    val text: String,
    val files: List<Attachment> = emptyList(),
    val phase: Phase = Phase.DONE,
    val error: String = "",
    val activity: List<String> = emptyList(),
    val engine: String = "",
    val destination: String = "",
    val id: String = UUID.randomUUID().toString(),
    val time: Long = System.currentTimeMillis(),
    val sharedText: String = "",
    val actions: List<LifeAction> = emptyList()
) {
    fun encode() = JSONObject().apply {
        put("role", role); put("text", text); put("phase", phase.name)
        put("error", error); put("engine", engine); put("destination", destination)
        put("id", id); put("time", time); put("activity", JSONArray(activity))
        if (role == "user" && sharedText.isNotBlank()) put("sharedText", sharedText)
        if (role == "assistant" && actions.isNotEmpty()) put("actions", JSONArray(actions.map { it.encode() }))
        put("files", JSONArray().apply {
            files.forEach { f -> put(JSONObject().put("id", f.id).put("mime", f.mime)
                .put("size", f.size).put("name", f.name)) }
        })
    }

    companion object {
        fun decode(obj: JSONObject): Entry = with(obj) {
            val files = getJSONArray("files")
            val steps = getJSONArray("activity")
            Entry(getString("role"), getString("text"), List(files.length()) { i ->
                val f = files.getJSONObject(i)
                Attachment(f.getString("id"), f.getString("name"), f.getString("mime"), f.getLong("size"))
            }, Phase.valueOf(getString("phase")), getString("error"),
                List(steps.length()) { i -> steps.getString(i) }, optString("engine"), optString("destination"),
                getString("id"), getLong("time"),
                if (getString("role") == "user") optString("sharedText") else "",
                if (getString("role") != "assistant") emptyList() else optJSONArray("actions")?.let { array ->
                    (0 until minOf(array.length(), 8)).mapNotNull { i ->
                        runCatching { array.optJSONObject(i)?.let { LifeAction.decode(it) } }.getOrNull()
                    }
                }.orEmpty())
        }
    }
}

data class Chat(val id: String = UUID.randomUUID().toString(), val entries: List<Entry> = emptyList()) {
    val title: String get() = entries.firstOrNull()?.let {
        it.text.trim().ifEmpty { it.files.firstOrNull()?.name.orEmpty() }
            .ifEmpty { if (it.sharedText.isNotBlank()) "来自分享的内容" else "" }
    }?.replace('\n', ' ')?.take(42).orEmpty().ifBlank { "新对话" }

    fun recover() = copy(entries = entries.map {
        if (it.phase == Phase.RUNNING) it.copy(phase = Phase.FAILED,
            error = "上次任务因进程退出而中断，未自动重发。") else it
    })
}

/** Check the original recipient too: a fork at index zero has no preceding context. */
fun Chat.changesDestination(forkAt: Int?, next: String): Boolean {
    val limit = forkAt ?: entries.size
    val original = forkAt?.let { entries.getOrNull(it + 1) }
    val previous = entries.take(limit).lastOrNull { it.role == "assistant" && it.phase == Phase.DONE }
    return listOfNotNull(original, previous).any { it.destination != next }
}

fun Profile.encode() = JSONObject().apply {
    put("accessId", accessId)
    put("id", id); put("provider", provider); put("name", name)
    put("baseUrl", baseUrl); put("apiKey", apiKey); put("model", model)
    put("protocol", protocol.name); put("auth", auth.name)
    put("headers", headers); put("params", params)
    put("timeout", timeout); put("maxTokens", maxTokens); put("temperature", temperature)
    put("reasoning", reasoning); put("stream", stream); put("vision", vision)
    put("pdf", pdf); put("tools", tools); put("contextTurns", contextTurns)
    put("web", web)
}

fun decodeProfile(obj: JSONObject): Profile = with(obj) {
    Profile(getString("id"), getString("provider"), getString("name"), getString("baseUrl"),
        getString("apiKey"), getString("model"), Protocol.valueOf(getString("protocol")),
        Auth.valueOf(getString("auth")), getString("headers"), getString("params"),
        getInt("timeout"), optInt("maxTokens").takeIf { has("maxTokens") },
        optDouble("temperature").takeIf { has("temperature") }, optString("reasoning"),
        getBoolean("stream"), getBoolean("vision"), getBoolean("pdf"), getBoolean("tools"),
        getInt("contextTurns"), optString("accessId", ""), optBoolean("web", false))
}
