package ai.universal.agent.models

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

@Composable
internal fun DeepSeekServices() {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    Surface(shape = RoundedCornerShape(22.dp)) {
        Column(Modifier.fillMaxWidth()) {
            Row(
                Modifier.fillMaxWidth().clickable(role = Role.Button) { expanded = !expanded }.padding(18.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("DeepSeek 全家桶", style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold)
                    Text("共用 API 密钥，按用量从账户余额扣费。", style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant)
                }
                Icon(if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                    if (expanded) "收起" else "展开")
            }
            if (expanded) ServiceDetails()
        }
    }
}

@Composable
private fun ServiceDetails() {
    val uri = LocalUriHandler.current
    var unavailable by remember { mutableStateOf(false) }
    fun open(path: String) {
        unavailable = runCatching { uri.openUri("https://api-docs.deepseek.com/zh-cn/$path/") }.isFailure
    }
    val colors = MaterialTheme.colorScheme
    Column(Modifier.padding(start = 18.dp, end = 18.dp, bottom = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("模型列表只反映服务端声明的模型能力。各项工具能否使用，需分别验证。",
            style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        Text("本应用可调用的独立工具", color = colors.primary, style = MaterialTheme.typography.titleSmall)
        ServiceLine("网页搜索与抓取", "启用「工具调用」后打开「网页搜索和链接阅读」。搜索和抓取按成功请求分别计费，结果发给模型后另计 Token。具体单价见官网。")
        ServiceLine("语音识别", "每轮整段录音交给官方 ASR，按时长单独计费。可在设置中切换到本机离线识别。")
        Row(Modifier.fillMaxWidth()) {
            TextButton({ open("guides/build_a_chatbot") }, Modifier.weight(1f)) { Text("官方功能指南") }
            TextButton({ open("quick_start/pricing") }, Modifier.weight(1f)) { Text("最新价格") }
        }
        if (unavailable) Text("没有可用的浏览器", color = colors.error, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun ServiceLine(title: String, detail: String) {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
        Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
