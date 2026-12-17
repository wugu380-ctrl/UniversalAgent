package ai.universal.agent.device

import ai.universal.agent.Profile
import android.content.Intent
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Devices
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import ai.universal.agent.access
import ai.universal.agent.codingOnly

@Composable
internal fun DeviceSettings(controller: DeviceController, model: Profile?, busy: Boolean, models: () -> Unit) {
    val context = LocalContext.current
    var expanded by remember { mutableStateOf(false) }
    val service = DeviceService.current
    val enabled = controller.enabled
    val tools = model?.tools == true
    val status = when {
        !enabled -> "已关闭"
        model?.access?.codingOnly == true -> "编程专用套餐不提供通用设备操作"
        !tools -> "当前模型未开启工具调用"
        service == null -> "可打开应用 · 无障碍服务未连接"
        else -> "可打开应用、读取控件和执行操作"
    }
    Surface(onClick = { expanded = true }, shape = RoundedCornerShape(20.dp)) {
        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.Devices, null, Modifier.size(22.dp))
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text("设备操作")
                Text(status, style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(Icons.Outlined.ChevronRight, null)
        }
    }
    if (expanded) AlertDialog(onDismissRequest = { expanded = false },
        title = { Text("设备操作") }, text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("允许模型请求操作", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    Switch(enabled, controller::enable, enabled = enabled || !busy)
                }
                Text("适用于开启工具调用的模型。由你选择并确认要打开的应用，每条消息只允许一个。关闭开关会停止当前设备任务。")
                if (!tools) {
                    Text("请在「模型与 API」中编辑模型，打开「模型能力」下的「工具调用」。")
                    TextButton({ expanded = false; models() }, enabled = !busy) { Text("管理模型与 API") }
                }
                HorizontalDivider()
                Text("读取与操作控件", style = MaterialTheme.typography.titleMedium)
                Text("可选。需在系统无障碍设置中启用「Universal Agent · 设备操作」。服务有读取窗口和操作控件的权限。")
                Text("仅在你同意后读取所选应用的可见控件。分享文字前可预览，点击、填写空白输入框和滚动均需逐次确认。请勿在含隐私、账号或付款信息的页面使用。")
                if (service != null) {
                    OutlinedButton({ service.revoke() }) { Text("关闭无障碍服务") }
                } else {
                    OutlinedButton({
                        runCatching { context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
                            .onFailure { Toast.makeText(context, "请在系统设置中搜索「无障碍」", Toast.LENGTH_LONG).show() }
                    }, enabled = enabled && !busy) { Text("前往无障碍设置") }
                }
                Text("试试发消息「打开时钟，看看有哪些标签」。部分应用或页面不提供可用控件。", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }, confirmButton = { TextButton({ expanded = false }) { Text("完成") } })
}
