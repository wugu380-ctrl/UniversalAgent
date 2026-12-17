package ai.universal.agent

import java.util.UUID

enum class Protocol { CHAT, RESPONSES, MESSAGES }
enum class Auth { BEARER, API_KEY, NONE }

data class Profile(
    val id: String = UUID.randomUUID().toString(),
    val provider: String = "",
    val name: String = "",
    val baseUrl: String = "",
    val apiKey: String = "",
    val model: String = "",
    val protocol: Protocol = Protocol.CHAT,
    val auth: Auth = Auth.BEARER,
    val headers: String = "",
    val params: String = "",
    val timeout: Int = 90,
    val maxTokens: Int? = null,
    val temperature: Double? = null,
    val reasoning: String = "",
    val stream: Boolean = true,
    val vision: Boolean = false,
    val pdf: Boolean = false,
    val tools: Boolean = false,
    val contextTurns: Int = 12,
    val accessId: String = "",
    val web: Boolean = false,
) {
    val label: String get() = when {
        name.isNotBlank() && name != model -> name
        access != null -> modelTitle(model)
        else -> model
    }
    override fun toString() = "Profile(id=$id)"
}

data class Attachment(val id: String, val name: String, val mime: String, val size: Long)
data class InputFile(val name: String, val mime: String, val text: String? = null, val dataUrl: String? = null)
data class Turn(val role: String, val text: String, val files: List<InputFile> = emptyList())
data class ToolSpec(val name: String, val description: String, val schema: String)
