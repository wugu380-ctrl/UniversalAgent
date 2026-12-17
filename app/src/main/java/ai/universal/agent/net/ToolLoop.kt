package ai.universal.agent.net

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import org.json.JSONException

internal data class FunctionCall(val id: String, val name: String, val arguments: String)
internal data class ModelStep<T>(val calls: List<FunctionCall>, val replay: T)
internal data class ToolAnswer(val id: String, val text: String)
internal data class FollowUp<T>(val replay: T, val answers: List<ToolAnswer>)

/**
 * Provider-agnostic loop. Replay is opaque state owned by the adapter. Only an allowed tool
 * from a fully received model turn can reach the executor. No automatic retry of side effects.
 */
internal class ToolLoop(
    private val allowed: Set<String>,
    private val exclusive: Set<String> = emptySet(),
    private val extended: () -> Boolean = { false },
    private val execute: suspend (String, String) -> String
) {
    suspend fun <T> run(
        delta: (String) -> Unit,
        complete: suspend ((String) -> Unit, FollowUp<T>?) -> ModelStep<T>
    ): String {
        val text = StringBuilder()
        var followUp: FollowUp<T>? = null
        var invocations = 0
        val seen = mutableSetOf<String>()
        for (round in 0..10) {
            val context = currentCoroutineContext()
            context.ensureActive()
            var wroteText = false
            val step = complete({ piece ->
                context.ensureActive()
                if (piece.isNotEmpty()) {
                    val chunk = if (!wroteText && text.isNotEmpty()) "\n\n$piece" else piece
                    if (text.length + chunk.length > 512_000) throw ModelError("回复过长，已停止接收")
                    text.append(chunk)
                    delta(chunk)
                    wroteText = true
                }
            }, followUp)
            if (step.calls.isEmpty()) {
                if (!wroteText || text.isBlank()) throw ModelError("未收到文字回复，请检查模型与接口协议")
                return text.toString()
            }
            invocations += step.calls.size
            val longer = extended()
            if (round >= (if (longer) 10 else 4) || invocations > (if (longer) 14 else 8))
                throw ModelError("已达到本轮工具调用上限，请检查任务进度")
            if (step.calls.size > 1 && step.calls.any { it.name in exclusive })
                throw ModelError("设备操作必须逐步确认，本批工具均未执行")
            // Validate the entire batch before executing its first call.
            for (call in step.calls) {
                if (call.name !in allowed) throw ModelError("模型请求了未启用的工具，已停止执行")
                if (call.id.isBlank() || !seen.add(call.id)) throw ModelError("工具调用标识缺失或重复，已停止执行")
                if (call.arguments.length > 512_000) throw ModelError("工具参数过长，已停止执行")
                try {
                    call.arguments.decodeObject()
                } catch (_: JSONException) {
                    throw ModelError("工具参数格式不完整，未执行本轮操作")
                }
            }
            val answers = step.calls.map { call ->
                currentCoroutineContext().ensureActive()
                val result = execute(call.name, call.arguments)
                if (result.length > 512_000) throw ModelError("工具返回内容过长，未发送至模型")
                ToolAnswer(call.id, result)
            }
            followUp = FollowUp(step.replay, answers)
        }
        throw ModelError("工具执行轮次已达上限")
    }
}
