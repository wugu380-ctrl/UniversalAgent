package ai.universal.agent.runtime

import ai.universal.agent.*
import ai.universal.agent.data.*
import ai.universal.agent.device.DeviceTurn
import ai.universal.agent.life.LifeAction
import ai.universal.agent.life.LifeTools
import ai.universal.agent.life.LifeCapabilities
import ai.universal.agent.net.Gateway
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import java.math.BigDecimal
import java.math.MathContext
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

data class ToolResult(val description: String, val value: String, val artifact: Attachment? = null,
                      val action: LifeAction? = null)
class LocalTools(private val write: (String, String) -> Attachment) {
    private class Tool(val spec: ToolSpec, val run: (JSONObject) -> ToolResult)
    private val registry = listOf(
        Tool(ToolSpec("local_time", "Get the device's current time and UTC offset.",
            """{"type":"object","properties":{},"additionalProperties":false}""")) {
            ToolResult("读取本地时间", ZonedDateTime.now().format(DateTimeFormatter.ISO_OFFSET_DATE_TIME))
        },
        Tool(ToolSpec("calculate", "Calculate one decimal operation. Use decimal strings, no exponents.",
            """{"type":"object","properties":{"left":{"type":"string"},"right":{"type":"string"},"op":{"type":"string","enum":["+","-","*","/"]}},"required":["left","op","right"],"additionalProperties":false}""")) {
            val a = decimal(it.getString("left"))
            val b = decimal(it.getString("right"))
            val result = when (it.getString("op")) {
                "+" -> a + b
                "-" -> a - b
                "*" -> a * b
                "/" -> a.divide(b, MathContext.DECIMAL128)
                else -> error("不支持的运算")
            }.stripTrailingZeros().toPlainString()
            ToolResult("计算结果  $result", result)
        },
        Tool(ToolSpec("write_document",
            "Create a new local UTF-8 .md, .csv, or .txt file ONLY if the user asks for a deliverable. Use a filename without paths. The app adds a file card; do not invent URLs.",
            """{"type":"object","properties":{"filename":{"type":"string"},"content":{"type":"string","maxLength":64000}},"required":["filename","content"],"additionalProperties":false}""")) {
            val file = write(it.getString("filename"), it.getString("content"))
            ToolResult("生成 ${file.name}", "Created ${file.name} (${file.size} bytes)", file)
        }
    ).associateBy { it.spec.name }
    val specs get() = registry.values.map { it.spec }
    fun execute(name: String, args: String): ToolResult {
        val tool = requireNotNull(registry[name])
        return tool.run(JSONObject(args))
    }

    private fun decimal(value: String): BigDecimal {
        require(value.matches(Regex("""[+-]?\d{1,64}(\.\d{1,32})?""")))
        return BigDecimal(value)
    }
}

/** Only complete pairs enter the next request. Prior binary payloads are never silently re-uploaded. */
fun contextTurns(history: List<Entry>, count: Int): List<Turn> {
    val result = arrayListOf<Turn>()
    var remaining = 160_000
    for (pair in history.chunked(2).asReversed()) {
        if (pair.size != 2 || pair.last().phase != Phase.DONE) continue
        if (result.size >= count * 2) break
        val turns = pair.map {
            val note = if (it.sharedText.isNotBlank()) "\n[此前的分享材料未随本轮发送]"
                else if (it.files.isEmpty()) "" else "\n[此前的文件内容未随本轮发送]"
            Turn(it.role, it.text + note)
        }
        remaining -= turns.sumOf { it.text.length }
        if (remaining < 0) break
        result.addAll(0, turns)
    }
    return result
}

class Agent internal constructor(
    private val tools: LocalTools,
    private val discover: suspend () -> LifeCapabilities = { LifeCapabilities() },
    private val input: (Attachment) -> InputFile
) {
    internal suspend fun answer(
        profile: Profile, history: List<Entry>, prompt: Entry,
        personalContext: String = "", device: DeviceTurn? = null,
        publish: suspend (ToolResult) -> Unit, delta: (String) -> Unit
    ): String = withTimeout(600_000L) {
        val materials = prompt.files.map(input) + listOfNotNull(prompt.sharedText.takeIf { it.isNotBlank() }?.let {
            InputFile("外部分享.txt", "text/plain", text = it)
        })
        val justMaterial = materials.isNotEmpty() && prompt.text.isBlank()
        val request = if (justMaterial) "概括这份资料。如果只能看到链接，请说明还需要正文，不要推测网页内容。"
            else prompt.text
        val turns = contextTurns(history, profile.contextTurns) +
            Turn("user", personalContext + request, materials)
        val web = DeepSeekWeb.forTurn(profile, prompt.text)
        val controls = device?.specs.orEmpty()
        val capabilities = if (!justMaterial && profile.tools && profile.access?.codingOnly != true) discover() else null
        val life = capabilities?.let(LifeTools::available).orEmpty()
        val prepared = mutableSetOf<LifeAction>()
        val exclusive = controls.map { it.name }.toSet()
        val available = if (justMaterial) emptyList() else tools.specs + web?.specs.orEmpty() + life + controls
        Gateway.runTurn(profile, turns, available,
            exclusive, { device?.hasOpenedApp == true }, execute = { name, args ->
            val result = try {
                if (device != null && name in exclusive) device.execute(name, JSONObject(args))
                else if (life.any { it.name == name }) {
                    val action = LifeTools.prepare(name, JSONObject(args))
                    require(capabilities?.allows(action) == true)
                    if (prepared.add(action)) {
                        ToolResult("已准备 · " + action.label,
                            "Prepared a local preview only. No app has opened, nothing was shared or saved in another app. Ask the user to review and tap the card.", action = action)
                    } else ToolResult("已有相同卡片", "Identical preview already prepared. No external action taken.")
                }
                else if (web != null && web.specs.any { it.name == name }) {
                    if (device?.hasOpenedApp == true) ToolResult("已阻止设备任务联网检索",
                        "Web tools are disabled after opening an app. Do not send screen contents to external tools.")
                    else web.execute(name, JSONObject(args))
                }
                else tools.execute(name, args)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                ToolResult("工具未完成 · $name", "Tool failed. Check input format or storage. No valid result. Correct the arguments before retrying.")
            }
            publish(result)
            JSONObject().put("result", result.value).toString()
        }, delta = delta)
    }
}
