package ai.universal.agent.models

import ai.universal.agent.Access
import ai.universal.agent.Profile
import ai.universal.agent.Protocol
import ai.universal.agent.ProviderLogo
import ai.universal.agent.inferenceBase
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
internal fun AccessPicker(back: () -> Unit, select: (Profile) -> Unit) {
    var plan by rememberSaveable { mutableStateOf(true) }
    var searching by rememberSaveable { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    fun exit() { if (searching) { searching = false; query = "" } else back() }
    BackHandler { exit() }
    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.fillMaxWidth()) {
            ModelsHeader("选择接入方式", ::exit)
            IconButton({ if (searching) exit() else searching = true },
                Modifier.align(Alignment.CenterEnd).padding(end = 8.dp)) {
                if (searching) Icon(Icons.Outlined.Close, "关闭搜索")
                else Icon(Icons.Outlined.Search, "搜索服务商")
            }
        }
        Column(Modifier.widthIn(max = 620.dp).fillMaxWidth().padding(horizontal = 18.dp)) {
            if (searching) {
                val field = remember { FocusRequester() }
                OutlinedTextField(query, { query = it.take(80) },
                    Modifier.fillMaxWidth().padding(vertical = 6.dp).focusRequester(field),
                    singleLine = true, placeholder = { Text("搜索全部套餐和按量 API") },
                    leadingIcon = { Icon(Icons.Outlined.Search, null) }, shape = RoundedCornerShape(18.dp))
                LaunchedEffect(field) { field.requestFocus() }
            } else Row(Modifier.fillMaxWidth().padding(vertical = 8.dp)
                .background(colors.surfaceContainer, CircleShape).padding(4.dp)) {
                listOf(true, false).forEach { value ->
                    val active = plan == value
                    Box(Modifier.weight(1f).heightIn(min = 44.dp).clip(CircleShape)
                        .background(if (active) colors.surface else colors.surfaceContainer)
                        .selectable(active, role = Role.Tab) { plan = value },
                        contentAlignment = Alignment.Center) {
                        Text(if (value) "订阅套餐" else "按量 API",
                            color = if (active) colors.primary else colors.onSurfaceVariant,
                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal)
                    }
                }
            }
            val routes = Access.entries.filter { it.listModels && (if (searching) it.matches(query) else it.plan == plan) }
            key(plan, searching, query) {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(bottom = 24.dp, top = 4.dp)) {
                    if (!searching) item {
                        Text(if (plan) "请先核对套餐支持的工具和场景。接入模板不代表官方授权。"
                            else "使用普通 API 密钥，按用量计费。套餐用尽后不会自动切换。",
                            Modifier.padding(horizontal = 5.dp, vertical = 6.dp), color = colors.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall)
                    }
                    if (routes.isEmpty()) item {
                        Text("没有匹配的服务商，可使用自定义兼容接口。", Modifier.padding(12.dp),
                            color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                    }
                    items(routes, key = { it.name }) { route ->
                        Surface(onClick = { select(route.fresh()) }, shape = RoundedCornerShape(20.dp),
                            color = colors.surface) {
                            Row(Modifier.fillMaxWidth().padding(horizontal = 15.dp, vertical = 13.dp),
                                verticalAlignment = Alignment.CenterVertically) {
                                ProviderLogo(route, 36.dp)
                                Column(Modifier.weight(1f).padding(horizontal = 15.dp),
                                    verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Text(if (searching && !route.plan) "${route.entryName} · ${route.product}" else route.entryName, fontWeight = FontWeight.Medium)
                                    val sub = when (route) {
                                        Access.MINIMAX_PLAN -> "个人交互 · 使用订阅 Key"
                                        Access.GLM_PLAN -> "仅限指定工具 · 本应用未列入"
                                        Access.GLM -> "中国大陆 BigModel · 标准密钥"
                                        Access.QWEN_PLAN -> "交互式智能体 · 专属密钥"
                                        Access.BAILIAN -> "北京站 · 百炼通用密钥"
                                        Access.BAILIAN_PLAN -> "北京站 · 个人或团队席位密钥"
                                        Access.BAILIAN_CODING -> "北京站 · 仅限支持的编程工具"
                                        Access.ARK -> "北京站 · 按量 API"
                                        Access.KIMI -> "国内开放平台 · 按量 API"
                                        Access.ARK_AGENT -> "豆包等模型 · 限支持的工具"
                                        Access.ARK_CODING -> "限支持的编程与智能体工具"
                                        Access.KIMI_CODE -> "会员编程权益 · 限个人交互"
                                        Access.MIMO_PLAN -> "仅限编程工具及编程场景"
                                        Access.TENCENT_CODING -> "编程工具专用 · sk-sp-"
                                        Access.TENCENT_PLAN -> "通用 / Hy · sk-tp-"
                                        Access.TENCENT_TEAM -> "广州站 · 轻享仅 auto，专业版按授权"
                                        Access.SPARK_PLAN -> "讯飞星辰 MaaS · 套餐专属密钥"
                                        Access.SPARK_CODING -> "星辰 MaaS · 仅限交互式编码"
                                        Access.BAIDU_PLAN -> "千帆个人版 · 套餐专属密钥"
                                        Access.BAIDU_TEAM -> "千帆企业版 · 成员席位专属密钥"
                                        Access.BAIDU_CODING -> "已停售 · 仅限尚未迁移的旧套餐"
                                        Access.TOKENHUB -> "广州站 · 混元及平台模型"
                                        Access.HUNYUAN -> "原平台已停服"
                                        Access.SPARK -> "星辰 MaaS · 星火系列"
                                        Access.BAIDU -> "文心及平台模型 · 通用密钥"
                                        Access.OPENAI -> "Responses / Chat Completions"
                                        Access.ANTHROPIC -> "原生 Messages API"
                                        Access.GEMINI -> "Google AI Studio · Gemini API"
                                        else -> route.url.removePrefix("https://")
                                    }
                                    Text(sub, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                                }
                                Icon(Icons.Outlined.ChevronRight, null, tint = colors.onSurfaceVariant)
                            }
                        }
                    }
                    item {
                        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp))
                            .clickable { select(Profile()) }.padding(vertical = 17.dp, horizontal = 16.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Outlined.Tune, null, tint = colors.primary, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("自定义兼容接口", color = colors.primary, fontWeight = FontWeight.Medium)
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun RouteInfo(route: Access, protocol: Protocol) {
    val uri = LocalUriHandler.current
    val colors = MaterialTheme.colorScheme
    var unavailable by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ProviderLogo(route, 28.dp)
            Spacer(Modifier.width(10.dp))
            Text(if (route == Access.ARK || route == Access.KIMI) route.entryName else route.title, Modifier.weight(1f), fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
            TextButton({
                unavailable = runCatching { uri.openUri(route.docs) }.isFailure
            }) { Text("官方说明") }
        }
        Text(route.note, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        route.consoleUrl?.let { address ->
            TextButton(onClick = { unavailable = runCatching { uri.openUri(address) }.isFailure }) {
                Text(if (route.plan) "打开套餐控制台" else "获取标准密钥")
                Icon(Icons.AutoMirrored.Outlined.OpenInNew, null, Modifier.padding(start = 5.dp).size(15.dp))
            }
        }
        if (unavailable) Text("没有可用的浏览器", color = colors.error, fontSize = 13.sp)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.Lock, null, tint = colors.primary, modifier = Modifier.size(15.dp))
            Text(route.inferenceBase(protocol), Modifier.padding(start = 6.dp), style = MaterialTheme.typography.bodySmall,
                color = colors.primary)
        }
    }
}
