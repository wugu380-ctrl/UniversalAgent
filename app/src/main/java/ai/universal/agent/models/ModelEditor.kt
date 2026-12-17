package ai.universal.agent.models

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.dp
import ai.universal.agent.Auth
import ai.universal.agent.supportsPdfInput
import ai.universal.agent.previewGlmCatalog
import ai.universal.agent.sameAccount
import ai.universal.agent.referenceModels
import ai.universal.agent.access
import ai.universal.agent.Access
import ai.universal.agent.omitSampling
import ai.universal.agent.catalogProtocol
import ai.universal.agent.localCatalogFirst
import ai.universal.agent.localTestOnly
import ai.universal.agent.noCatalogProbe
import ai.universal.agent.Profile
import ai.universal.agent.Protocol
import ai.universal.agent.net.Gateway
import ai.universal.agent.net.chatProfiles
import ai.universal.agent.net.CatalogModel
import ai.universal.agent.net.ModelError
import kotlinx.coroutines.CancellationException
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** Preserve partially entered numbers until the whole form is submitted. */
internal data class ModelForm(
    val profile: Profile,
    val timeout: String = profile.timeout.toString(),
    val context: String = profile.contextTurns.toString(),
    val tokens: String = profile.maxTokens?.toString().orEmpty(),
    val temperature: String = profile.temperature?.toString().orEmpty()
) {
    fun withProfile(next: Profile, fromList: Boolean = false): ModelForm {
        if (profile.model == next.model && profile.protocol == next.protocol) return copy(profile = next)
        val changed = profile.model != next.model
        val reset = if (fromList) next else next.copy(maxTokens = null, temperature = null,
            vision = !changed && next.vision, params = "", reasoning = "", pdf = false,
            tools = !changed && next.tools, web = !changed && next.web)
        val name = if (changed && profile.name == profile.model) "" else next.name
        return copy(profile = reset.copy(name = name), tokens = "", temperature = "")
    }

    fun validated(requireModel: Boolean): Profile = profile.run {
        val form = this@ModelForm
        copy(
            provider = provider.trim().ifBlank { baseUrl.trim().toHttpUrlOrNull()?.host.orEmpty() },
            name = name.trim(),
            baseUrl = baseUrl.trim().trimEnd('/'),
            apiKey = if (auth == Auth.NONE) "" else apiKey.trim(),
            model = model.trim(),
            headers = headers.trim(),
            params = params.trim(),
            timeout = requireNotNull(form.timeout.trim().toIntOrNull()) { "请填写请求超时秒数" },
            contextTurns = requireNotNull(form.context.trim().toIntOrNull()) { "请填写要保留的上下文轮数" },
            maxTokens = form.tokens.trim().takeIf { it.isNotEmpty() }?.let {
                requireNotNull(it.toIntOrNull()) { "最大输出长度应为正整数" }
            },
            temperature = form.temperature.trim().takeIf {
                it.isNotEmpty() && !omitSampling
            }?.let {
                requireNotNull(it.replace(',', '.').toDoubleOrNull()) { "温度应为 0 至 2 之间的数字" }
            },
            reasoning = reasoning.trim(),
            pdf = pdf && supportsPdfInput
        ).also { Gateway.validate(it, requireModel) }
    }
}

private enum class Action { LIST, TEST, SAVE }

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

@Composable
internal fun ModelEditor(
    initial: Profile,
    profiles: List<Profile>,
    title: String,
    onClose: () -> Unit,
    onSave: (Profile) -> Unit,
    onImport: ((List<Profile>) -> Unit)? = null
) {
    // Never put API keys or custom headers in saved state, screenshots or Recents previews.
    val window = LocalContext.current.findActivity()?.window
    DisposableEffect(window) {
        val secure = WindowManager.LayoutParams.FLAG_SECURE
        val changed = window != null && (window.attributes.flags and secure) == 0
        if (changed) window?.addFlags(secure)
        onDispose { if (changed) window?.clearFlags(secure) }
    }
    val focus = LocalFocusManager.current
    val original = remember(initial) { ModelForm(initial) }
    var form by remember(original) { mutableStateOf(original) }
    var confirmExit by remember { mutableStateOf(false) }
    var approvedUrl by remember { mutableStateOf(initial.baseUrl.trimEnd('/')) }

    // Any edit invalidates the connection result and cancels the previous request.
    var warning by remember(form) { mutableStateOf<Action?>(null) }
    var working by remember(form) { mutableStateOf<Action?>(null) }
    var error by remember(form) { mutableStateOf<String?>(null) }
    var tested by remember(form) { mutableStateOf(false) }
    val p = form.profile
    val route = p.access
    val localCheck = route?.localTestOnly == true
    val previewOnly = route?.listModels == true && p.apiKey.isBlank()
    // Official templates list against the same catalog for every inference protocol.
    // Keep endpoint restrictions even when selecting a model changes the protocol.
    val account = remember(p.baseUrl, p.auth, p.apiKey, p.headers, p.accessId, p.catalogProtocol) { Any() }
    var catalog by remember(account) { mutableStateOf<List<CatalogModel>?>(null) }
    var listError by remember(account) { mutableStateOf<String?>(null) }
    var showCatalog by remember(account) { mutableStateOf(false) }
    var manual by remember { mutableStateOf(route?.listModels == false) }
    var available by remember(account) { mutableStateOf<Boolean?>(null) }
    val selected = catalog?.find { it.id == p.model.trim() }
    val added = remember(account, profiles) {
        profiles.filter { it.sameAccount(p) }.map { it.model }.toSet()
    }

    fun exit() {
        if (form == original) onClose() else confirmExit = true
    }
    BackHandler { exit() }

    fun submit(action: Action) {
        focus.clearFocus()
        error = null
        tested = false
        val profile = try {
            form.validated(requireModel = action != Action.LIST).also {
                if (action != Action.LIST) selected?.validateChoice(it)
            }
        } catch (e: IllegalArgumentException) {
            error = e.message ?: "请检查模型配置"
            return
        }
        val reuse = (initial.apiKey.isNotBlank() && initial.apiKey == profile.apiKey) ||
            (initial.headers.isNotBlank() && initial.headers == profile.headers) ||
            (initial.params.isNotBlank() && initial.params == profile.params)
        if (reuse && approvedUrl != profile.baseUrl) {
            warning = action
        } else if (action == Action.SAVE) {
            onSave(profile)
        } else if (action == Action.TEST && localCheck) {
            tested = true
        } else {
            if (action == Action.LIST) {
                showCatalog = true
                available = null
                catalog = null
                listError = null
            }
            working = action
        }
    }

    fun openCatalog() {
        if (working != null) return
        if (catalog == null && !previewOnly && !p.previewGlmCatalog && route?.localCatalogFirst != true) {
            submit(Action.LIST)
            return
        }
        focus.clearFocus()
        if (catalog == null) catalog = route?.referenceModels()
        showCatalog = true
    }

    // The + next to an existing profile is an explicit request to list that account.
    LaunchedEffect(initial.id) {
        if (initial.model.isEmpty() && (initial.apiKey.isNotEmpty() || initial.auth == Auth.NONE) &&
            profiles.any { it.sameAccount(initial) } && route?.listModels != false) openCatalog()
    }

    working?.let { action ->
        LaunchedEffect(form, action) {
            try {
                val profile = form.validated(action == Action.TEST)
                if (action == Action.LIST) {
                    val models = Gateway.modelCatalog(profile)
                    if (models.isEmpty()) throw ModelError("服务返回了空列表")
                    catalog = models
                } else {
                    Gateway.test(profile)
                    tested = true
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val message = (e as? ModelError)?.message ?: "请求失败，请检查地址、认证方式和网络连接"
                if (action == Action.LIST) {
                    listError = message
                    catalog = route?.referenceModels().orEmpty()
                } else error = message
            }
            working = null
        }
    }

    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        ModelsHeader(title, ::exit)
        Column(
            modifier = Modifier.weight(1f).widthIn(max = 640.dp).fillMaxWidth()
                .verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            ModelFields(
                form = form,
                onEdit = { form = it },
                // A local function reference compares equal across recompositions even
                // after a key / URL change. Bind this callback to the current form.
                onFetch = { openCatalog() },
                manual = manual,
                onManual = { manual = it },
                busy = working != null
            )
            if (selected != null) {
                Text((if (selected.documented) "参考候选，权限未验证 · " else "在线列表 · ") + selected.summary, style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
        Column(
            Modifier.widthIn(max = 640.dp).fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = error ?: when {
                    working == Action.LIST -> "正在获取模型列表…"
                    working == Action.TEST -> "正在等待模型回复…"
                    tested && localCheck -> "本地配置检查通过。未联网，未验证密钥、权限或额度。"
                    localCheck -> "仅在本机检查格式和参数，不发送测试请求。"
                    tested -> "已收到文本回复，具体扣费请在服务商后台核对。"
                    form.profile.access?.plan == true -> "测试会向所选服务发送一次请求，可能消耗套餐或积分。"
                    else -> "测试会发送一条简短请求，可能产生费用。"
                },
                style = MaterialTheme.typography.bodySmall,
                color = when {
                    error != null -> MaterialTheme.colorScheme.error
                    tested -> MaterialTheme.colorScheme.primary
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                }
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(
                    onClick = { if (working != null) working = null else submit(Action.TEST) },
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                ) {
                    if (working != null) {
                        CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(8.dp))
                        Text("取消")
                    } else Text(if (localCheck) "检查配置" else "测试连接")
                }
                Button(
                    onClick = { submit(Action.SAVE) },
                    enabled = working == null,
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                ) { Text("保存并使用") }
            }
        }
    }

    if (confirmExit) {
        AlertDialog(
            onDismissRequest = { confirmExit = false },
            title = { Text("放弃本次修改？") },
            text = { Text("未保存的内容会丢失。") },
            confirmButton = { TextButton(onClick = onClose) { Text("放弃修改", color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton(onClick = { confirmExit = false }) { Text("继续编辑") } }
        )
    }
    warning?.let { action ->
        val target = form.profile.baseUrl.trim().trimEnd('/')
        AlertDialog(
            onDismissRequest = { warning = null },
            title = { Text("继续使用原有认证信息？") },
            text = { Text("API 地址已更改。继续后，原有的密钥或自定义配置将用于以下地址。请确认你信任它。\n\n$target") },
            confirmButton = {
                TextButton(onClick = {
                    approvedUrl = target
                    warning = null
                    submit(action)
                }) { Text("信任并继续") }
            },
            dismissButton = { TextButton(onClick = { warning = null }) { Text("取消") } }
        )
    }
    if (showCatalog) {
        val rows = catalog
        // Balance is optional. Do not make a slow balance request block selection.
        if (route == Access.DEEPSEEK && rows != null && listError == null) {
            LaunchedEffect(account, rows) {
                available = try {
                    Gateway.deepSeekAvailable(form.validated(false).copy(timeout = minOf(8, p.timeout)))
                } catch (e: CancellationException) { throw e }
                catch (_: Exception) { null }
            }
        }
        fun dismiss() {
            showCatalog = false
            if (working == Action.LIST) working = null
        }
        CatalogPicker(route, rows, added, listError, available,
            onDismiss = ::dismiss,
            onRefresh = if (previewOnly || route?.noCatalogProbe == true) null else {{ submit(Action.LIST) }},
            onManual = { dismiss(); manual = true },
            onImport = if (onImport == null || previewOnly) null else {{ choices ->
                try {
                    onImport(choices.chatProfiles(form.validated(false)))
                } catch (e: IllegalArgumentException) {
                    dismiss()
                    error = e.message ?: "请检查模型配置"
                }
            }},
            onChoose = { row ->
                dismiss()
                manual = false
                form = form.withProfile(row.select(p), fromList = true)
            })
    }
}
