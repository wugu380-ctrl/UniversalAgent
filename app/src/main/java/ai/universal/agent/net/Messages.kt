package ai.universal.agent.net

import ai.universal.agent.Profile
import ai.universal.agent.Access
import ai.universal.agent.access
import ai.universal.agent.deepSeekEffort
import ai.universal.agent.binaryThinking
import org.json.JSONArray
import org.json.JSONObject

/** Native Claude Messages. URL, version and credentials are applied by Gateway. */
internal object MessagesAdapter : Adapter("messages", "messages") {
    override fun decoder(emit: (String) -> Unit) = MessagesDecoder(emit)

    override fun configure(body: JSONObject, profile: Profile, functions: List<JSONObject>) {
        val system = mutableListOf<String>()
        val chat = JSONArray()
        val all = body.getJSONArray("messages")
        for (i in 0 until all.length()) {
            val turn = all.getJSONObject(i)
            if (turn.str("role") == "system") system.add(turn.getString("content"))
            else chat.put(turn)
        }
        require(!body.has("system")) { "系统消息由应用管理" }
        if (system.isNotEmpty()) body.put("system", system.joinToString("\n\n"))
        body.put("messages", chat)
        if (!body.has("max_tokens")) body.put("max_tokens", profile.maxTokens ?: 4096)
        require((body.opt("max_tokens") as? Number)?.toString()?.toIntOrNull()?.let { it > 0 } == true) {
            "最大输出长度应为正整数"
        }
        val ds = profile.access == Access.DEEPSEEK
        val effort = if (ds) profile.deepSeekEffort else profile.reasoning.trim()
        if ((ds || profile.binaryThinking) && effort.isNotEmpty()) {
            body.put("thinking", obj("type" to if (effort == "none") "disabled" else "enabled"))
        }
        if (effort.isNotEmpty() && !profile.binaryThinking && !(ds && effort == "none")) {
            val config = if (body.has("output_config")) body.getJSONObject("output_config") else JSONObject()
            require(!config.has("effort")) { "请勿重复设置推理强度" }
            body.put("output_config", config.put("effort", effort))
        }
        if (functions.isNotEmpty()) {
            body.put("tools", JSONArray(functions.map {
                obj("name" to it.getString("name"), "description" to it.getString("description"),
                    "input_schema" to it.getJSONObject("parameters"))
            }))
        }
    }

    private fun binary(type: String, data: String): JSONObject {
        val mime = data.removePrefix("data:").substringBefore(';')
        val allowed = if (type == "image") mime in setOf("image/jpeg", "image/png", "image/webp", "image/gif")
            else mime == "application/pdf"
        val encoded = data.substringAfter("data:$mime;base64,", "")
        require(allowed && encoded.isNotBlank()) { "Claude 仅支持 JPEG、PNG、WebP、GIF 图片和 PDF 文档" }
        return obj("type" to type, "source" to obj("type" to "base64", "media_type" to mime, "data" to encoded))
    }

    override fun image(data: String) = binary("image", data)
    override fun pdf(name: String, data: String) = binary("document", data)
    override fun text(value: String) = obj("type" to "text", "text" to value)
    override fun toolAnswer(answer: ToolAnswer) =
        obj("type" to "tool_result", "tool_use_id" to answer.id, "content" to answer.text)

    // Claude expects all parallel results together, immediately after the assistant tool_use turn.
    override fun appendAnswers(inputs: JSONArray, answers: List<ToolAnswer>) {
        inputs.put(obj("role" to "user", "content" to JSONArray(answers.map(::toolAnswer))))
    }
}

/** One decoder per response. Signed thinking blocks never reach the visible stream or chat history. */
internal class MessagesDecoder(emit: (String) -> Unit) : Decoder(emit) {
    var allowUnsignedThinking = false
    private val blocks = mutableListOf<JSONObject>()
    private var started = false
    private var current: JSONObject? = null
    private val buffer = StringBuilder()
    private val signature = StringBuilder()
    private var reason = ""

    private fun invalid(): Nothing = throw ModelError("Claude 回复不完整，未执行本轮工具调用")
    private fun checkAssistant(message: JSONObject) {
        if (message.str("role") != "assistant" || message.str("type") != "message") invalid()
    }

    override fun accept(data: JSONObject, event: String, stream: Boolean) {
        if (!stream) {
            checkAssistant(data)
            val content = data.optJSONArray("content") ?: invalid()
            for (i in 0 until content.length()) {
                val block = content.optJSONObject(i) ?: invalid()
                if (block.str("type") == "text") emit(block.str("text"))
                blocks.add(block)
            }
            reason = data.str("stop_reason")
            complete = true
            return
        }
        when (data.str("type").ifBlank { event }) {
            "message_start" -> {
                if (started) invalid()
                checkAssistant(data.optJSONObject("message") ?: invalid())
                started = true
            }
            "content_block_start" -> {
                if (!started || current != null || reason.isNotBlank() || data.optInt("index", -1) != blocks.size) invalid()
                val block = data.optJSONObject("content_block") ?: invalid()
                current = block
                buffer.clear()
                signature.clear()
                when (block.str("type")) {
                    "text" -> block.str("text").takeIf { it.isNotEmpty() }?.let { buffer.append(it); emit(it) }
                    "thinking" -> {
                        buffer.append(block.str("thinking"))
                        signature.append(block.str("signature"))
                    }
                }
            }
            "content_block_delta" -> {
                val block = current ?: invalid()
                if (data.optInt("index", -1) != blocks.size) invalid()
                val delta = data.optJSONObject("delta") ?: invalid()
                val type = block.str("type")
                when (delta.str("type")) {
                    "text_delta" -> {
                        if (type != "text") invalid()
                        val part = delta.getString("text")
                        buffer.append(part)
                        if (part.isNotEmpty()) emit(part)
                    }
                    "input_json_delta" -> {
                        if (type != "tool_use") invalid()
                        buffer.append(delta.getString("partial_json"))
                    }
                    "thinking_delta" -> {
                        if (type != "thinking") invalid()
                        buffer.append(delta.getString("thinking"))
                    }
                    "signature_delta" -> {
                        if (type != "thinking") invalid()
                        signature.append(delta.getString("signature"))
                    }
                    else -> if (type == "tool_use") invalid()
                }
                if (buffer.length > 512_000 || signature.length > 512_000) invalid()
            }
            "content_block_stop" -> {
                val block = current ?: invalid()
                if (data.optInt("index", -1) != blocks.size) invalid()
                when (block.str("type")) {
                    "text" -> block.put("text", buffer.toString())
                    "thinking" -> {
                        block.put("thinking", buffer.toString())
                        if (signature.isNotEmpty() || block.has("signature")) block.put("signature", signature.toString())
                    }
                    "tool_use" -> if (buffer.isNotEmpty()) {
                        if (block.optJSONObject("input")?.length() != 0) invalid()
                        block.put("input", buffer.toString().decodeObject())
                    }
                }
                blocks.add(block)
                current = null
            }
            "message_delta" -> {
                if (!started || current != null) invalid()
                val next = data.optJSONObject("delta")?.str("stop_reason").orEmpty()
                if (reason.isNotBlank() && next.isNotBlank() && next != reason) invalid()
                if (next.isNotBlank()) reason = next
            }
            "message_stop" -> {
                if (!started || current != null || reason.isBlank()) invalid()
                complete = true
            }
            // Pings and future top-level events need no action. Usage may be on start and delta.
        }
    }

    override fun result(): ModelStep<List<JSONObject>> {
        when (reason) {
            "end_turn", "stop_sequence" -> {
                if (blocks.any { it.str("type") == "tool_use" }) invalid()
                return ModelStep(emptyList(), emptyList())
            }
            "max_tokens" -> throw ModelError("回复达到输出上限，请增加最大输出长度或缩短提问")
            "model_context_window_exceeded" -> throw ModelError("已超出模型上下文，请缩短提问或减少历史轮数")
            "refusal" -> throw ModelError("Claude 拒绝了本次请求")
            "pause_turn" -> throw ModelError("暂不支持继续 Claude 服务端工具任务")
            "tool_use" -> Unit
            else -> invalid()
        }
        val calls = mutableListOf<FunctionCall>()
        for (block in blocks) {
            when (block.str("type")) {
                "text", "redacted_thinking" -> Unit
                "thinking" -> if (!allowUnsignedThinking && block.str("signature").isEmpty()) invalid()
                "tool_use" -> {
                    val input = block.optJSONObject("input") ?: invalid()
                    if (block.optJSONObject("caller")?.str("type") !in listOf(null, "direct")) invalid()
                    calls.add(FunctionCall(block.str("id"), block.str("name"), input.toString()))
                }
                else -> invalid()
            }
        }
        if (calls.isEmpty()) invalid()
        return ModelStep(calls, listOf(obj("role" to "assistant", "content" to JSONArray(blocks))))
    }
}
