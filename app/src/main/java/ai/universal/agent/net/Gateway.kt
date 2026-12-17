package ai.universal.agent.net

import ai.universal.agent.Auth
import ai.universal.agent.glmThinkingRequired
import ai.universal.agent.supportsPdfInput
import ai.universal.agent.Access
import ai.universal.agent.access
import ai.universal.agent.inferenceBase
import ai.universal.agent.inferenceAuth
import ai.universal.agent.noCatalogProbe
import ai.universal.agent.validateGlobalModel
import ai.universal.agent.validateProviderOptions
import ai.universal.agent.localTestOnly
import ai.universal.agent.validatePlanKey
import ai.universal.agent.Profile
import ai.universal.agent.Protocol
import ai.universal.agent.ToolSpec
import ai.universal.agent.Turn
import java.io.IOException
import java.io.InterruptedIOException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.ResponseBody
import org.json.JSONException
import org.json.JSONObject
import org.json.JSONTokener

internal class ModelError(message: String) : IOException(message)

/** All parsing, blocking network reads and callbacks run on Dispatchers.IO. */
object Gateway {
    // Never follow a redirect carrying the user's credentials or silently replay a billed POST.
    private val client = OkHttpClient.Builder()
        .followRedirects(false)
        .followSslRedirects(false)
        .retryOnConnectionFailure(false)
        .build()
    private val jsonType = "application/json; charset=utf-8".toMediaType()
    private val reservedHeaders = setOf(
        "host", "content-type", "content-length", "connection", "accept", "accept-encoding",
        "transfer-encoding", "upgrade", "te", "trailer", "proxy-authorization", "expect"
    )
    private val reservedParams = setOf(
        "messages", "input", "model", "stream", "tools", "tool_choice", "functions",
        "function_call", "store", "background", "previous_response_id", "conversation",
        "instructions", "n", "prompt", "web_search_options"
    )

    fun validate(profile: Profile, requireModel: Boolean = true) {
        if (profile.accessId.isNotEmpty()) {
            requireNotNull(profile.access) { "未知接入方案，请重新配置" }.validate(profile)
            profile.validatePlanKey()
        }
        val url = profile.baseUrl.trim()
        val base = url.toHttpUrlOrNull()
        require(base != null && url.startsWith(base.scheme + "://", ignoreCase = true) &&
            base.query == null && base.fragment == null &&
            base.encodedUsername.isEmpty() && base.encodedPassword.isEmpty() &&
            url.substringAfter("://").substringBefore('/').let { it.isNotEmpty() && '@' !in it } &&
            url.none { it.isWhitespace() || it == '\\' }) {
            "请填写完整的 API 地址，不含账号、查询参数或片段"
        }
        require(base.isHttps || base.host in setOf("localhost", "127.0.0.1", "10.0.2.2")) {
            "请使用 HTTPS，只有本机和模拟器宿主地址允许使用 HTTP"
        }
        require(!requireModel || profile.model.isNotBlank()) { "请选择模型" }
        if (profile.auth != Auth.NONE) {
            require(profile.apiKey.isNotBlank() && profile.apiKey.all { it.code in 33..126 }) {
                "请填写有效的 API 密钥，注意去掉空格和换行"
            }
        }
        require(profile.timeout in 5..600) { "请求超时应为 5 至 600 秒" }
        require(profile.contextTurns in 1..100) { "上下文应为 1 至 100 轮" }
        require(profile.maxTokens == null || profile.maxTokens > 0) { "最大输出长度应为正整数" }
        require(profile.temperature == null || profile.temperature in 0.0..2.0) { "温度应在 0 至 2 之间" }

        val headers = profile.headers.parseObject("自定义请求头")
        for (name in headers.keys()) {
            val value = headers.opt(name)
            require(name.matches(Regex("[a-zA-Z0-9!#$%&'*+.^_\u0060|~-]+")) && value is String &&
                value.all { it.code in 32..126 || it == '\t' }) { "请求头应为有效的英文名称和单行 ASCII 字符串值" }
            val key = name.lowercase()
            require(profile.access == null || key !in setOf("user-agent", "api-key", "x-client-name", "x-goog-api-key", "anthropic-version")) {
                "官方模板不允许覆盖身份或密钥请求头"
            }
            require(key !in reservedHeaders) { "请求头包含由客户端管理的字段" }
            require(profile.auth == Auth.NONE || key !in setOf("authorization", "x-api-key")) {
                "若自行填写认证头，请将认证方式设为无"
            }
        }
        val params = profile.params.parseObject("自定义参数")
        if (requireModel) {
            profile.access?.let { route ->
                require(CatalogModel(profile.model.trim(), access = route).chatAllowed) {
                    "此型号属于专用接口，请选择支持文字对话的模型。"
                }
            }
            profile.validateGlobalModel(params)
            profile.validateProviderOptions(params)
        }
        if (profile.protocol == Protocol.MESSAGES) {
            require(profile.temperature == null && listOf("temperature", "top_k", "top_p").none(params::has)) {
                "当前 Messages 版本不支持温度、top_k 或 top_p"
            }
            require(!params.has("system")) { "系统消息由应用管理" }
            require(!params.has("output_config") || params.optJSONObject("output_config") != null) { "output_config 应为 JSON 对象" }
            require(profile.reasoning.isBlank() || params.optJSONObject("output_config")?.has("effort") != true) {
                "请勿重复设置推理强度"
            }
            require(!params.has("reasoning_effort") && !params.has("max_completion_tokens") && !params.has("max_output_tokens")) {
                "Messages 请使用应用提供的推理强度和最大输出长度选项"
            }
        }
        if (profile.access == Access.DEEPSEEK) {
            require(listOf("reasoning", "reasoning_effort", "thinking").none { params.has(it) }) {
                "请使用 DeepSeek 推理强度选项，不要在请求参数中重复设置"
            }
        }
        if (profile.access?.isGlm == true) {
            require(!profile.pdf || profile.supportsPdfInput) { "所选 GLM 型号未启用 PDF 原文输入" }
            require(!profile.glmThinkingRequired || !params.has("thinking")) {
                "此 GLM 型号必须开启思考，请使用推理强度选项并移除自定义 thinking"
            }
            require(!params.has("reasoning_effort") && !params.has("max_completion_tokens") && !params.has("max_output_tokens")) {
                "请在高级设置中配置智谱的推理强度和最大输出长度"
            }
        }
        require(profile.access?.isMiniMax != true || !params.has("reasoning_split")) {
            "MiniMax 模板已自动分离推理字段，请移除自定义 reasoning_split"
        }
        for (name in params.keys()) {
            require(name !in reservedParams) { "自定义参数不能覆盖会话、模型、工具或流式设置" }
            require(profile.maxTokens == null || name !in setOf("max_tokens", "max_completion_tokens", "max_output_tokens")) {
                "请仅在一处设置最大输出长度"
            }
            require((profile.temperature == null || name != "temperature") &&
                (profile.reasoning.isBlank() || name !in setOf("reasoning", "reasoning_effort") ||
                    (profile.protocol == Protocol.RESPONSES && name == "reasoning" &&
                        params.optJSONObject(name)?.has("effort") == false))) {
                "请勿重复设置温度或推理强度"
            }
        }
    }

    suspend fun models(profile: Profile): List<String> = modelCatalog(profile).map { it.id }

    internal suspend fun modelCatalog(profile: Profile): List<CatalogModel> = withContext(Dispatchers.IO) {
        validate(profile, requireModel = false)
        require(profile.access?.listModels != false) { "原混元平台已停服，请改用 TokenHub" }
        require(profile.access?.noCatalogProbe != true) { "请使用本地参考型号或填写控制台的模型 ID" }
        val connection = profile.copy(timeout = minOf(15, profile.timeout))
        readCatalogPages(connection) { query ->
            request(connection, "models", null, query) { it.readObject() }
        }
    }

    internal suspend fun readCatalogPages(
        profile: Profile, fetch: suspend (Map<String, String>) -> JSONObject
    ): List<CatalogModel> {
        val gemini = profile.access == Access.GEMINI
        val messages = profile.protocol == Protocol.MESSAGES && (profile.access == null || profile.access == Access.ANTHROPIC)
        val rows = linkedMapOf<String, CatalogModel>()
        val cursors = mutableSetOf<String>()
        var cursor: String? = null
        do {
            val query = buildMap {
                if (gemini) {
                    put("pageSize", "100")
                    cursor?.let { put("pageToken", it) }
                } else if (messages) {
                    put("limit", "100")
                    cursor?.let { put("after_id", it) }
                }
            }
            val page = fetch(query)
            val models = parseModelCatalog(page, profile.access == Access.DEEPSEEK, profile.apiKey, profile.access)
            models.forEach { rows.putIfAbsent(it.id, it) }
            cursor = when {
                gemini && page.str("nextPageToken").isNotBlank() -> page.str("nextPageToken")
                messages && page.optBoolean("has_more") -> page.str("last_id")
                else -> break
            }
            if (cursor.isBlank() || cursor.length > 2048 || !cursors.add(cursor) || cursors.size >= 20) {
                throw ModelError("模型列表分页异常，未采用不完整的结果")
            }
        } while (true)
        return rows.values.toList()
    }

    internal suspend fun deepSeekWeb(profile: Profile, operation: String, payload: JSONObject): JSONObject =
        withContext(Dispatchers.IO) {
            require(profile.access == Access.DEEPSEEK && profile.tools && profile.web)
            require(operation == "search" || operation == "fetch")
            validate(profile)
            request(profile.copy(stream = false), "v1/tools/$operation", payload) { it.readObject() }
        }

    internal suspend fun deepSeekAvailable(profile: Profile): Boolean = withContext(Dispatchers.IO) {
        require(profile.access == Access.DEEPSEEK)
        validate(profile, requireModel = false)
        request(profile, "user/balance", null) { it.readObject().getBoolean("is_available") }
    }

    suspend fun test(profile: Profile) {
        require(profile.access?.localTestOnly != true) { "该套餐只做本地配置检查，请在许可范围内通过对话验证" }
        val prompt = "Reply only with OK."
        run(
            profile, listOf(Turn("user", prompt)), emptyList(),
            execute = { _, _ -> throw ModelError("连接测试不允许调用工具") }, delta = {}
        )
    }

    suspend fun run(
        profile: Profile,
        turns: List<Turn>,
        tools: List<ToolSpec>,
        execute: suspend (name: String, arguments: String) -> String,
        delta: (String) -> Unit
    ) = runTurn(profile, turns, tools, emptySet(), { false }, execute, delta)

    internal suspend fun runTurn(
        profile: Profile, turns: List<Turn>, tools: List<ToolSpec>,
        exclusive: Set<String>, extended: () -> Boolean,
        execute: suspend (String, String) -> String, delta: (String) -> Unit
    ): String = withContext(Dispatchers.IO) {
        validate(profile)
        require(profile.access != Access.HUNYUAN) { "原混元平台已停服，请迁移至 TokenHub" }
        val adapter = when (profile.protocol) {
            Protocol.CHAT -> ChatAdapter
            Protocol.RESPONSES -> ResponsesAdapter
            Protocol.MESSAGES -> MessagesAdapter
        }
        val available = if (profile.tools) tools else emptyList()
        val payload = adapter.payload(profile, turns, available)
        val runtime = ToolLoop(available.map { it.name }.toSet(), exclusive, extended, execute)
        runtime.run<List<JSONObject>>(delta) { emit, results ->
            if (results != null) adapter.append(payload, results)
            request(profile, adapter.path, payload) { body ->
                adapter.decoderFor(profile, emit).read(body)
            }
        }
    }

    internal fun buildRequest(
        profile: Profile, suffix: String, payload: JSONObject?, query: Map<String,String> = emptyMap()
    ): Request {
        val inference = suffix in setOf("chat/completions", "responses", "messages")
        val base = (if (inference) profile.inferenceBase else profile.baseUrl.trim()).toHttpUrl()
        val auth = if (inference) profile.inferenceAuth else profile.auth
        val nativeGoogleList = profile.access == Access.GEMINI && suffix == "models" && payload == null
        val root = base.encodedPath.trimEnd('/')
            .let { if (nativeGoogleList) it.removeSuffix("/openai") else it }
            .removeSuffix("/chat/completions").removeSuffix("/responses").removeSuffix("/models")
            .let { if (profile.protocol == Protocol.MESSAGES) it.removeSuffix("/messages") else it }
        val headers = profile.headers.parseObject("自定义请求头")
        val endpoint = base.newBuilder().encodedPath("$root/$suffix").apply {
            query.forEach { (key, value) -> addQueryParameter(key, value) }
        }.build()
        return Request.Builder().url(endpoint).apply {
            if ((suffix == "messages" && profile.access !in setOf(Access.SPARK, Access.SPARK_PLAN, Access.SPARK_CODING)) ||
                (suffix == "models" && profile.protocol == Protocol.MESSAGES &&
                    (profile.access == null || profile.access == Access.ANTHROPIC))) {
                header("anthropic-version", if (profile.access == null || profile.access == Access.ANTHROPIC)
                    "2026-10-21" else "2023-06-01")
            }
            if (profile.access != null) header("User-Agent", "UniversalAgent/${ai.universal.agent.BuildConfig.VERSION_NAME} (Android)")
            // Local HTTP/1.0 inference servers may silently close the socket after every
            // response. Don't reuse it or automatically replay a potentially billed POST.
            if (!endpoint.isHttps) header("Connection", "close")
            if (nativeGoogleList) header("x-goog-api-key", profile.apiKey) else when (auth) {
                Auth.BEARER -> header("Authorization", "Bearer ${profile.apiKey}")
                Auth.API_KEY -> header("X-API-Key", profile.apiKey)
                Auth.NONE -> Unit
            }
            for (name in headers.keys()) header(name, headers.getString(name))
            if (payload != null) {
                if (profile.stream) header("Accept", "text/event-stream")
                post(payload.toString().toRequestBody(jsonType))
            }
        }.build()
    }

    private suspend fun <T> request(
        profile: Profile, suffix: String, payload: JSONObject?, query: Map<String,String> = emptyMap(),
        parse: (ResponseBody) -> T
    ): T = coroutineScope {
        val req = buildRequest(profile, suffix, payload, query)
        val seconds = profile.timeout.toLong()
        val call = client.newBuilder()
            .connectTimeout(minOf(30, seconds), TimeUnit.SECONDS)
            .writeTimeout(seconds, TimeUnit.SECONDS)
            .readTimeout(seconds, TimeUnit.SECONDS)
            .callTimeout(seconds, TimeUnit.SECONDS)
            .build().newCall(req)
        // Also interrupt a blocked SSE read, even after the HTTP headers have arrived.
        val watcher = launch(Dispatchers.Unconfined, start = CoroutineStart.UNDISPATCHED) {
            try { awaitCancellation() } finally { call.cancel() }
        }
        try {
            currentCoroutineContext().ensureActive()
            call.execute().use { response ->
                if (suffix == "models" && response.code in setOf(404, 405, 501)) {
                    throw ModelError("HTTP ${response.code} · 此地址未提供模型列表")
                }
                if (!response.isSuccessful) {
                    val body = runCatching { response.peekBody(16_384).string() }.getOrDefault("")
                    throw httpError(response.code, body)
                }
                parse(response.body ?: throw ModelError("服务返回了空响应"))
            }
        } catch (e: Exception) {
            currentCoroutineContext().ensureActive()
            // Provider errors and OkHttp exception text may contain credentials, URLs or document data.
            throw when (e) {
                is CancellationException, is ModelError -> e
                is UnknownHostException -> ModelError("找不到服务地址，请检查域名或网络连接")
                is InterruptedIOException -> ModelError("请求超时，请检查连接或延长超时时间")
                is SSLException -> ModelError("HTTPS 验证失败，请检查服务证书和设备时间")
                is IOException -> ModelError("连接失败或中断，请检查服务地址和网络")
                is JSONException -> ModelError("响应格式有误，请检查所选接口协议")
                else -> ModelError("服务响应无法处理，请检查接口配置")
            }
        } finally {
            watcher.cancel()
        }
    }

    internal fun httpError(code: Int, body: String): ModelError {
        // Never display arbitrary messages, diagnostics or identifiers supplied by a provider.
        val data = runCatching { JSONObject(body) }.getOrNull()
        val error = data?.optJSONObject("error") ?: data
        val category = error?.str("code").orEmpty().ifEmpty { error?.str("type").orEmpty() }.lowercase()
        val hint = when (category) {
            "token_plan_person_api_key_required", "token_plan_person_api_key_not_allowed",
            "token_plan_team_api_key_required", "token_plan_team_api_key_not_allowed" ->
                "密钥与套餐入口不符，请核对个人版、企业版及按量 API"
            "insufficient_quota", "token_quota_exceeded", "quota_exceeded" ->
                "额度不足，请在服务商控制台核对套餐、重置时间及余额"
            "model_not_supported", "model_not_found", "unsupported_model" ->
                "当前入口未提供此模型，请核对模型 ID、地域和套餐档位"
            "context_length_exceeded", "context_window_exceeded" -> "上下文已超限，请减少对话轮数或缩短内容"
            "rate_limit_exceeded", "rate_limit_error" -> "触发请求频率或并发限制，请稍后再试"
            "invalid_api_key", "authentication_error" -> "认证失败，请核对密钥及对应的服务入口"
            else -> null
        } ?: when (code) {
            401, 403 -> "认证失败或模型无权限，请检查密钥与授权"
            402 -> "请检查服务商余额或套餐"
            404, 405 -> "请检查 API 地址、接口协议与模型 ID"
            408, 504 -> "服务响应超时"
            413 -> "请求过大，请减少历史轮次或附件大小"
            429 -> "请求过于频繁或额度不足，请稍后重试"
            400, 415, 422 -> "服务拒绝了请求，请检查模型 ID、附件、工具及高级参数"
            in 300..399 -> "为保护密钥已阻止跳转，请填写最终的 API 地址"
            in 500..599 -> "服务暂时不可用，请稍后重试"
            else -> "请求失败，请检查服务配置"
        }
        return ModelError("HTTP $code · $hint")
    }
}

internal fun String.parseObject(field: String): JSONObject = try {
    if (isBlank()) JSONObject() else decodeObject()
} catch (_: JSONException) {
    throw IllegalArgumentException("$field 应为 JSON 对象")
}

/** Reject trailing payloads. Both Android's and JVM org.json otherwise accept a prefix only. */
internal fun String.decodeObject(): JSONObject {
    val source = JSONTokener(this)
    val parsed = source.nextValue()
    if (parsed !is JSONObject || source.nextClean() != '\u0000') throw JSONException("Expected one object")
    return parsed
}
