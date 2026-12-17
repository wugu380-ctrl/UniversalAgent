package ai.universal.agent.models

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import ai.universal.agent.Auth
import ai.universal.agent.ProviderLogo
import ai.universal.agent.glmEfforts
import ai.universal.agent.supportsPdfInput
import ai.universal.agent.Access
import ai.universal.agent.deepSeekEfforts
import ai.universal.agent.effortOptions
import ai.universal.agent.binaryThinking
import ai.universal.agent.omitSampling
import ai.universal.agent.localCatalogFirst
import ai.universal.agent.localTestOnly
import ai.universal.agent.inferenceAuth
import ai.universal.agent.catalogNote
import ai.universal.agent.usageNote
import ai.universal.agent.sharedBillingPath
import ai.universal.agent.requiresClientApproval
import ai.universal.agent.textOnly
import ai.universal.agent.access
import ai.universal.agent.Profile
import ai.universal.agent.Protocol

@Composable
internal fun ModelFields(
    form: ModelForm,
    onEdit: (ModelForm) -> Unit,
    onFetch: () -> Unit,
    manual: Boolean,
    onManual: (Boolean) -> Unit,
    busy: Boolean
) {
    val profile = form.profile
    val route = profile.access
    val deepSeek = route == Access.DEEPSEEK
    fun update(next: Profile) = onEdit(form.withProfile(next))
    // One paste in an empty, fixed-address template. Never transmit each keystroke
    // or send credentials to a custom URL without an explicit action.
    val fetchLatest by rememberUpdatedState(onFetch)
    var pasted by remember { mutableStateOf(false) }
    if (pasted) LaunchedEffect(profile.apiKey) {
        kotlinx.coroutines.delay(550)
        pasted = false
        if (!busy && !manual && profile.model.isEmpty()) fetchLatest()
    }

    Section(if (route == null) "接入服务" else "") {
        if (route != null) RouteInfo(route, profile.protocol)
        val protocols = route?.protocols ?: Protocol.entries
        if (protocols.size > 1) {
            Choice("接口协议", profile.protocol, protocols, { it.title }) {
                update(profile.copy(protocol = it, pdf = profile.pdf && it != Protocol.CHAT))
            }
        }
        if (route != null) {
            val auth = if (profile.inferenceAuth == Auth.API_KEY) "X-API-Key" else "Bearer"
            Hint("推理接口 · $auth · " + when (profile.protocol) {
                Protocol.CHAT -> "/chat/completions"
                Protocol.RESPONSES -> "/responses"
                Protocol.MESSAGES -> "/messages"
            })
            if (route.sharedBillingPath && !(route.isGlm && profile.protocol == Protocol.CHAT))
                Hint("套餐和按量使用相同的请求地址，请在控制台核对密钥及实际账单。")
            if (route.requiresClientApproval) Hint(route.usageNote)
        }
        if (route == null) {
            Field(
                "API 地址（Base URL）", profile.baseUrl, KeyboardType.Uri,
                placeholder = "https://example.com/v1"
            ) { update(profile.copy(baseUrl = it)) }
            Hint("按服务商要求保留版本路径，应用会自动补全接口路径。")
            Choice("认证方式", profile.auth, Auth.entries, {
                when (it) {
                    Auth.BEARER -> "Bearer"
                    Auth.API_KEY -> "X-API-Key"
                    Auth.NONE -> "无 / 自定义"
                }
            }) { update(profile.copy(auth = it)) }
        }
        if (profile.auth != Auth.NONE) {
            val auto = route?.listModels == true && !route.localCatalogFirst && profile.model.isEmpty() && !manual
            Field(route?.keyLabel ?: "API 密钥", profile.apiKey, KeyboardType.Password,
                onDone = if (auto) ({ fetchLatest() }) else null) {
                pasted = auto && profile.apiKey.isEmpty() && it.trim().length >= 16
                update(profile.copy(apiKey = it))
            }
            Hint(when {
                route != null && (route.localCatalogFirst || auto) -> route.catalogNote + "密钥加密保存在本机。"
                else -> "密钥加密保存在本机，仅发给你配置的服务地址。"
            })
        } else {
            Hint("需要自定义认证时，请在高级设置中填写请求头。")
        }
        if (manual) {
            Field("模型 ID", profile.model, KeyboardType.Ascii, placeholder = route?.modelHint,
                action = if (route?.listModels == false) null else { {
                    TextButton(onClick = { onManual(false); fetchLatest() }, enabled = !busy) { Text("从列表选") }
                } }
            ) { update(profile.copy(model = it)) }
        } else {
            Surface(onClick = { pasted = false; fetchLatest() }, enabled = !busy,
                shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier.fillMaxWidth()) {
                Row(Modifier.padding(horizontal = 16.dp, vertical = 15.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    if (route != null && profile.model.isNotBlank()) ProviderLogo(route, 24.dp, profile.model)
                    else Icon(Icons.Outlined.Layers, null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(12.dp))
                    Text(profile.model.ifBlank { "选择模型" }, Modifier.weight(1f),
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Icon(Icons.Outlined.KeyboardArrowDown, "打开模型列表")
                }
            }
            if (route == null || route == Access.ARK) {
                TextButton(onClick = { onManual(true) }, enabled = !busy) {
                    Text(if (route == Access.ARK) "填写推理接入点 ID" else "手动填写模型 ID")
                }
            }
        }
        if (route == null) Field("服务商名称（选填）", profile.provider, placeholder = "默认使用服务地址的主机名") {
            update(profile.copy(provider = it))
        }
        Field("模型显示名（选填）", profile.name, placeholder = "默认使用模型 ID") {
            update(profile.copy(name = it))
        }
    }
    Section("模型能力") {
        Hint(if (route?.localTestOnly == true) "本地检查不验证模型能力，请按官方说明开启。"
            else "请按模型实际支持的功能开启。连接测试仅验证文本回复。")
        Toggle("流式输出", "边生成边显示", profile.stream) { update(profile.copy(stream = it)) }
        if (!profile.textOnly || profile.vision) Toggle("图片理解", if (profile.textOnly) "此模型仅支持文本，请关闭此项"
            else "允许把选中的照片和图片发给模型", profile.vision) {
            update(profile.copy(vision = it))
        }
        if (deepSeek) Hint("图片需使用支持视觉的模型，例如 deepseek-flash。暂不支持直接发送 PDF。")
        if (profile.supportsPdfInput) {
            Toggle("PDF 阅读", "将选中的 PDF 原文件发给模型", profile.pdf) {
                update(profile.copy(pdf = it))
            }
        } else if (route in setOf(Access.QWEN, Access.QWEN_PLAN, Access.BAILIAN, Access.BAILIAN_PLAN) &&
            profile.protocol == Protocol.RESPONSES) {
            Hint("该接口的 PDF 输入需要公网链接。应用不会自动上传本地 PDF，可改用文本或 DOCX。")
        } else if (profile.pdf) {
            Hint("该接口不支持本地 PDF 直传。保存后会关闭旧配置中的 PDF 阅读。")
        }
        Toggle("工具调用", "允许模型查看时间、计算、生成文件和准备操作卡片。打开其他应用前由你确认。", profile.tools) {
            update(profile.copy(tools = it, web = it && profile.web))
        }
        if (deepSeek && profile.tools) {
            Hint("应用不保存历史推理内容。为支持连续工具调用，使用该配置时会关闭思考模式。")
            Toggle("网页搜索和链接阅读", "允许模型向 DeepSeek 发送搜索词或公开网址，每轮最多调用 3 次。独立搜索、抓取和上下文另计费。", profile.web) {
                update(profile.copy(web = it))
            }
        }
    }
    if (deepSeek) DeepSeekServices()
    var advanced by remember { mutableStateOf(false) }
    Surface(shape = RoundedCornerShape(22.dp)) {
        Column(Modifier.fillMaxWidth()) {
            Row(
                Modifier.fillMaxWidth().clickable { advanced = !advanced }.padding(18.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "高级设置",
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Icon(
                    if (advanced) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                    if (advanced) "收起" else "展开"
                )
            }
            if (advanced) {
                Column(
                    Modifier.padding(start = 16.dp, end = 16.dp, bottom = 18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Field("请求超时（秒）", form.timeout, KeyboardType.Number) {
                        onEdit(form.copy(timeout = it))
                    }
                    Field("上下文轮数", form.context, KeyboardType.Number) {
                        onEdit(form.copy(context = it))
                    }
                    Hint("请求超时可设为 5 至 600 秒，上下文可保留 1 至 100 轮。")
                    Field("最大输出 Token 数", form.tokens, KeyboardType.Number, "由服务商决定") {
                        onEdit(form.copy(tokens = it))
                    }
                    if (deepSeek && !profile.tools) {
                        Choice("推理强度", profile.reasoning, deepSeekEfforts.keys.toList(),
                            { deepSeekEfforts[it].orEmpty() }) { update(profile.copy(reasoning = it)) }
                    }
                    if (profile.glmEfforts.isNotEmpty()) {
                        Choice("推理强度", profile.reasoning, profile.glmEfforts.keys.toList(),
                            { profile.glmEfforts[it] ?: "旧档位 · 请重选" }) { update(profile.copy(reasoning = it)) }
                    }
                    if (profile.reasoning.isNotBlank() && ((route?.isGlm == true && profile.glmEfforts.isEmpty()) ||
                            (deepSeek && profile.reasoning !in deepSeekEfforts))) {
                        TextButton(onClick = { update(profile.copy(reasoning = "")) }) {
                            Text("清除不兼容的旧推理档位")
                        }
                    }
                    if (!profile.omitSampling) {
                        Field("温度（Temperature）", form.temperature, KeyboardType.Decimal,
                            if (route?.isGlm == true) "0 至 1，最多两位小数" else "0 至 2") {
                            onEdit(form.copy(temperature = it))
                        }
                    }
                    if (!deepSeek && route?.isGlm != true) {
                        val choices = profile.effortOptions
                        if (choices == null) {
                            Field("推理强度（Reasoning Effort）", profile.reasoning, KeyboardType.Ascii, "如 medium") {
                                update(profile.copy(reasoning = it))
                            }
                        } else Choice(if (profile.binaryThinking) "思考模式" else "推理强度",
                            profile.reasoning, listOf("") + choices, { level ->
                                when (level) {
                                    "" -> "服务商默认"
                                    "none" -> "关闭 · none"
                                    "enabled" -> "开启"
                                    "auto" -> "自动"
                                    else -> level
                                }
                            }) { update(profile.copy(reasoning = it)) }
                    }
                    Hint(when {
                        deepSeek -> "关闭思考后才可调节温度。"
                        profile.protocol == Protocol.MESSAGES -> "Messages 默认最大输出 4096 Token。推理强度依模型而定，留空使用服务端默认值。"
                        profile.omitSampling -> "当前模式使用服务商固定采样设置，应用不发送温度或 top_p。"
                        else -> "最大输出、温度和推理强度留空时不发送对应参数。"
                    })
                    Field("自定义请求头", profile.headers, KeyboardType.Password, "JSON 对象") {
                        update(profile.copy(headers = it))
                    }
                    Field("自定义请求参数", profile.params, KeyboardType.Text, "JSON 对象", multiline = true) {
                        update(profile.copy(params = it))
                    }
                    Hint("请求头和参数分别填写 JSON 对象，例如 {\"top_p\": 0.9} 可用于自定义参数。")
                }
            }
        }
    }
}

@Composable
private fun Section(title: String, content: @Composable ColumnScope.() -> Unit) {
    Surface(shape = RoundedCornerShape(22.dp)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (title.isNotEmpty()) Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            content()
        }
    }
}

@Composable
private fun Hint(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun Field(
    label: String,
    value: String,
    type: KeyboardType = KeyboardType.Text,
    placeholder: String? = null,
    multiline: Boolean = false,
    action: (@Composable () -> Unit)? = null,
    onDone: (() -> Unit)? = null,
    onChange: (String) -> Unit
) {
    val secret = type == KeyboardType.Password
    var revealed by remember { mutableStateOf(false) }
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        placeholder = if (placeholder == null) null else { { Text(placeholder) } },
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        singleLine = !multiline,
        maxLines = if (multiline) 6 else 1,
        keyboardOptions = KeyboardOptions(keyboardType = type, autoCorrectEnabled = false,
            imeAction = if (onDone != null) ImeAction.Done else ImeAction.Default),
        keyboardActions = if (onDone == null) KeyboardActions.Default else KeyboardActions(onDone = { onDone() }),
        visualTransformation = if (secret && !revealed) PasswordVisualTransformation() else VisualTransformation.None,
        trailingIcon = if (secret) {
            {
                IconButton(onClick = { revealed = !revealed }) {
                    Icon(
                        if (revealed) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                        if (revealed) "隐藏内容" else "显示内容",
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        } else action
    )
}

@Composable
private fun <T> Choice(
    label: String,
    value: T,
    options: List<T>,
    name: (T) -> String,
    onChange: (T) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable { expanded = true },
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(label, style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.width(10.dp))
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
                Text(name(value), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            }
            Icon(Icons.Outlined.ExpandMore, "选择$label", tint = MaterialTheme.colorScheme.primary)
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { option ->
                DropdownMenuItem(
                    text = { Text(name(option)) },
                    trailingIcon = if (option == value) { { Icon(Icons.Outlined.Check, "已选中") } } else null,
                    onClick = { expanded = false; onChange(option) }
                )
            }
        }
    }
}

@Composable
private fun Toggle(title: String, subtitle: String, active: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().toggleable(value = active, role = Role.Switch, onValueChange = onChange)
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Hint(subtitle)
        }
        Switch(checked = active, onCheckedChange = null)
    }
}
