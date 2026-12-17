package ai.universal.agent.net

import java.io.EOFException
import okhttp3.ResponseBody
import okio.BufferedSource
import org.json.JSONArray
import org.json.JSONObject

private const val MAX_BODY = 8L * 1024 * 1024
private const val MAX_REASONING_CHARS = 512_000
private fun tooLarge(): Nothing = throw ModelError("服务响应过大，已停止接收")
private fun interrupted(): Nothing = throw ModelError("回复提前中断，未执行未完成的工具调用")

internal fun ResponseBody.readObject(): JSONObject {
    val source = source()
    // Also cap chunked and compressed bodies whose decoded length is not known in advance.
    if (contentLength() > MAX_BODY || source.request(MAX_BODY + 1)) tooLarge()
    return source.readUtf8().removePrefix("\uFEFF").decodeObject()
}

private fun JSONArray.objects(): List<JSONObject> = List(length()) { getJSONObject(it) }

internal abstract class Decoder(protected val emit: (String) -> Unit) {
    protected var complete = false
    protected abstract fun accept(data: JSONObject, event: String, stream: Boolean)
    protected abstract fun result(): ModelStep<List<JSONObject>>

    fun read(body: ResponseBody): ModelStep<List<JSONObject>> {
        val source = body.source()
        // Some compatible providers ignore stream=true or omit a correct Content-Type.
        val peek = source.peek()
        var isJson = body.contentType()?.subtype == "json"
        for (i in 0..32) {
            if (peek.exhausted()) break
            val char = peek.readByte().toInt().and(255).toChar()
            if (char.code > 127 || char.isWhitespace()) continue
            isJson = char == '{'
            break
        }
        if (isJson) {
            dispatch(body.readObject(), "", false)
        } else {
            events(source)
        }
        if (!complete) interrupted()
        return result()
    }

    private fun dispatch(data: JSONObject, event: String, stream: Boolean) {
        if (!data.isNull("error") || event == "error" || data.str("type") == "error") {
            throw ModelError("服务返回错误，请检查模型权限、额度及请求参数")
        }
        accept(data, event, stream)
    }

    private fun events(source: BufferedSource) {
        val pending = StringBuilder()
        var event = ""
        var size = 0L
        fun flush(): Boolean {
            if (pending.isNotEmpty()) {
                val frame = pending.toString().trim()
                if (frame == "[DONE]") {
                    if (this is ChatDecoder) complete = true
                    return true
                }
                if (frame.isNotBlank()) dispatch(frame.decodeObject(), event, true)
                pending.clear()
            }
            event = ""
            return complete
        }

        while (!source.exhausted()) {
            val line = try {
                source.readUtf8LineStrict(MAX_BODY)
            } catch (_: EOFException) {
                if (source.request(MAX_BODY + 1)) tooLarge()
                source.readUtf8()
            }.removePrefix("\uFEFF")
            size += line.length + 1
            if (size > MAX_BODY) tooLarge()
            when {
                line.isEmpty() -> if (flush()) return
                line.startsWith("event:") -> event = line.drop(6).trim()
                line.startsWith("data:") -> {
                    if (pending.isNotEmpty()) pending.append('\n')
                    pending.append(line.drop(5).removePrefix(" "))
                }
                // Ignore keepalives, comments, event IDs, and vendor extensions.
            }
        }
        flush()
    }
}

internal class ChatDecoder(emit: (String) -> Unit) : Decoder(emit) {
    var arkEncryption = false
    private var encrypted: String? = null
    private class PartialCall {
        var id = ""
        var signature: String? = null
        val name = StringBuilder()
        val arguments = StringBuilder()
    }

    private val text = StringBuilder()
    // Some Chat providers require this opaque field when resuming a tool call.
    // Each decoder belongs to one HTTP response. Never send this to emit() or app history.
    private var reasoning: StringBuilder? = null
    private val calls = sortedMapOf<Int, PartialCall>()
    private var toolFinish = false
    override fun accept(data: JSONObject, event: String, stream: Boolean) {
        val choice = data.optJSONArray("choices")?.optJSONObject(0) ?: return
        val msg = choice.optJSONObject("delta") ?: choice.optJSONObject("message")
        if (msg != null) {
            if (arkEncryption) {
                val value = msg.str("encrypted_content")
                if (value.isNotEmpty()) {
                    if (value.length > MAX_REASONING_CHARS) tooLarge()
                    if (encrypted != null && encrypted != value) interrupted()
                    encrypted = value
                }
            }
            (msg.opt("reasoning_content") as? String)?.let { part ->
                val buffer = reasoning ?: StringBuilder().also { reasoning = it }
                if (part.length > MAX_REASONING_CHARS - buffer.length) tooLarge()
                buffer.append(part)
            }
            val piece = msg.str("content").ifEmpty { msg.str("refusal") }
            if (piece.isNotEmpty()) {
                text.append(piece)
                emit(piece)
            }
            msg.optJSONArray("tool_calls")?.objects()?.forEachIndexed { ordinal, item ->
                val index = item.optInt("index", ordinal)
                val call = calls.getOrPut(index) { PartialCall() }
                // Gemini signs individual function calls. Replay only this opaque field for this turn.
                val signed = item.optJSONObject("extra_content")?.optJSONObject("google")?.str("thought_signature")
                if (!signed.isNullOrBlank()) {
                    if (signed.length > MAX_REASONING_CHARS) tooLarge()
                    if (call.signature != null && call.signature != signed) interrupted()
                    call.signature = signed
                }
                val id = item.str("id")
                if (id.isNotEmpty()) {
                    if (call.id.isNotEmpty() && call.id != id) interrupted()
                    call.id = id
                }
                item.optJSONObject("function")?.let {
                    call.name.append(it.str("name"))
                    call.arguments.append(it.str("arguments"))
                }
            }
        }
        when (choice.str("finish_reason")) {
            "length" -> throw ModelError("回复达到输出上限，请增加最大输出长度或缩短提问")
            "content_filter", "sensitive" -> throw ModelError("服务已拦截此次回复")
            "network_error" -> throw ModelError("服务端连接中断，请稍后重试")
            "model_context_window_exceeded" -> throw ModelError("超出模型上下文窗口，请缩短提问或减少历史轮数")
            "tool_calls" -> { toolFinish = true; complete = true }
            "stop" -> complete = true
            "" -> if (!stream && msg != null) complete = true
            else -> throw ModelError("模型未正常结束回复，请检查接口兼容性")
        }
    }

    override fun result(): ModelStep<List<JSONObject>> {
        if (toolFinish != calls.isNotEmpty()) interrupted()
        if (calls.isEmpty()) return ModelStep(emptyList(), emptyList())
        val functions = calls.values.map { FunctionCall(it.id, it.name.toString(), it.arguments.toString()) }
        val wire = JSONArray(calls.values.map { call ->
            obj("id" to call.id, "type" to "function",
                "function" to obj("name" to call.name.toString(), "arguments" to call.arguments.toString())).apply {
                call.signature?.let { put("extra_content", obj("google" to obj("thought_signature" to it))) }
            }
        })
        val assistant = obj("role" to "assistant",
            "content" to if (text.isEmpty()) JSONObject.NULL else text.toString(), "tool_calls" to wire)
        reasoning?.let { assistant.put("reasoning_content", it.toString()) }
        encrypted?.let { assistant.put("encrypted_content", it) }
        return ModelStep(functions, listOf(assistant))
    }
}

internal class ResponsesDecoder(emit: (String) -> Unit) : Decoder(emit) {
    var replaySummary = false
    // Only copy opaque reasoning for matching item IDs. A provisional call must never be executed.
    private val ciphertextById = mutableMapOf<String, String>()
    private fun rememberReasoning(item: JSONObject) {
        if (item.str("type") != "reasoning") return
        val id = item.str("id")
        val value = item.str("encrypted_content")
        if (value.length > MAX_REASONING_CHARS) tooLarge()
        if (id.isEmpty()) return
        if (value.isNotEmpty()) {
            if (ciphertextById[id]?.let { it != value } == true) interrupted()
            ciphertextById[id] = value
        } else ciphertextById[id]?.let { item.put("encrypted_content", it) }
    }
    private val items = sortedMapOf<Int, JSONObject>()
    private var streamed = false

    override fun accept(data: JSONObject, event: String, stream: Boolean) {
        if (!stream) {
            finish(data)
            return
        }
        when (data.str("type").ifBlank { event }) {
            "response.output_text.delta", "response.refusal.delta" -> {
                val delta = data.str("delta")
                if (delta.isNotEmpty()) { emit(delta); streamed = true }
            }
            "response.output_item.added" -> data.optJSONObject("item")?.let(::rememberReasoning)
            "response.output_item.done" -> {
                val item = data.getJSONObject("item")
                rememberReasoning(item)
                items[data.optInt("output_index", items.size)] = item
            }
            "response.completed" -> finish(data.optJSONObject("response") ?: data)
            "response.incomplete" -> incomplete()
            "response.failed", "response.cancelled" -> interrupted()
        }
    }

    private fun incomplete(): Nothing =
        throw ModelError("服务返回了未完成的回复，请检查输出上限与模型设置")

    private fun finish(response: JSONObject) {
        when (response.str("status")) {
            "completed", "" -> Unit
            "incomplete" -> incomplete()
            else -> interrupted()
        }
        if (!response.isNull("error")) interrupted()
        val finalItems = response.optJSONArray("output")?.objects().orEmpty()
        if (finalItems.isNotEmpty()) {
            items.clear()
            finalItems.forEachIndexed { index, item ->
                rememberReasoning(item)
                items[index] = item
            }
        }
        if (!streamed) {
            val parts = items.values.filter { it.str("type") == "message" }.flatMap {
                it.optJSONArray("content")?.objects().orEmpty()
            }
            val output = parts.joinToString("") {
                when (it.str("type")) {
                    "output_text" -> it.str("text")
                    "refusal" -> it.str("refusal")
                    else -> ""
                }
            }.ifEmpty { response.str("output_text") }
            if (output.isNotEmpty()) emit(output)
        }
        complete = true
    }

    override fun result(): ModelStep<List<JSONObject>> {
        val calls = mutableListOf<FunctionCall>()
        // Only replay native assistant items. Never promote provider-supplied system/user roles.
        val replay = items.values.filter { item ->
            when (item.str("type")) {
                "function_call" -> {
                    if (item.str("status") !in setOf("", "completed")) interrupted()
                    calls.add(FunctionCall(item.str("call_id"), item.str("name"), item.str("arguments")))
                    true
                }
                "reasoning" -> !item.has("role") && (item.str("encrypted_content").isNotBlank() ||
                    (replaySummary && (item.optJSONArray("summary") != null || item.optJSONArray("content") != null)))
                "message" -> item.str("role") == "assistant"
                else -> false
            }
        }
        return ModelStep(calls, replay)
    }
}
