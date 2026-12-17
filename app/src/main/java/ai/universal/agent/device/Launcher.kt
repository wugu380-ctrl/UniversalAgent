package ai.universal.agent.device

import android.app.Activity
import android.app.KeyguardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.os.Looper
import android.os.PowerManager
import android.os.Process
import android.os.UserHandle
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import java.text.Collator
import java.text.Normalizer
import java.util.Locale

data class LaunchTarget(
    val label: String,
    val packageName: String,
    val className: String = "",
    val uid: Int = -1,
    val system: Boolean = false
)

internal val ApplicationInfo.systemApp: Boolean
    get() = flags and (ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0

/** Apply the same caller, profile and component checks to discovery and revalidation. */
@Suppress("DEPRECATION")
internal fun publicActivities(
    context: Context, query: Intent, flags: Int = PackageManager.MATCH_DEFAULT_ONLY
): List<ResolveInfo> = context.packageManager.queryIntentActivities(query, flags).filter { match ->
    val activity = match.activityInfo ?: return@filter false
    val app = activity.applicationInfo ?: return@filter false
    val permission = activity.permission
    activity.exported && activity.enabled && app.enabled &&
        app.flags and ApplicationInfo.FLAG_SUSPENDED == 0 &&
        !activity.name.isNullOrBlank() && !activity.packageName.isNullOrBlank() &&
        app.packageName == activity.packageName && activity.packageName != context.packageName &&
        (query.`package` == null || activity.packageName == query.`package`) &&
        app.uid >= 0 && UserHandle.getUserHandleForUid(app.uid) == Process.myUserHandle() &&
        (permission == null || context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED)
}

// Compose dialogs can take window focus while the host activity remains resumed.
internal fun Activity.readyForHandoff(): Boolean =
    Looper.myLooper() == Looper.getMainLooper() && !isFinishing && !isDestroyed &&
        window.decorView.isShown &&
        (this !is LifecycleOwner || lifecycle.currentState == Lifecycle.State.RESUMED) &&
        getSystemService(KeyguardManager::class.java)?.isKeyguardLocked == false &&
        getSystemService(PowerManager::class.java)?.isInteractive == true

object Launcher {
    private fun launcherIntent() = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)

    fun list(context: Context, onePerPackage: Boolean = false): List<LaunchTarget> {
        val collator = Collator.getInstance(Locale.CHINA)
        val targets = targets(context, null)
        // A shortcut such as a scanner may sort before the main app. Keep Android's preferred
        // launcher order when choosing one icon for a package, then sort the displayed rows.
        val distinct = if (onePerPackage) targets.distinctBy { it.packageName }
            else targets.distinctBy { it.packageName to it.label }
        return distinct
            .sortedWith(compareBy<LaunchTarget, String>(collator) { it.label }.thenBy { it.packageName })
    }

    private fun targets(context: Context, onlyPackage: String?): List<LaunchTarget> {
        val pm = context.packageManager
        val query = launcherIntent().setPackage(onlyPackage)
        // MAIN/LAUNCHER entries do not need CATEGORY_DEFAULT.
        return publicActivities(context, query, flags = 0).mapNotNull { match ->
            val activity = match.activityInfo ?: return@mapNotNull null
            val app = activity.applicationInfo ?: return@mapNotNull null
            val label = runCatching { launcherText(match.loadLabel(pm).toString()) }
                .getOrNull().orEmpty().ifBlank { activity.packageName }
            LaunchTarget(label, activity.packageName, activity.name, app.uid, app.systemApp)
        }
    }

    /** True only means Android accepted the request. Never retry or substitute a different target. */
    fun open(activity: Activity, target: LaunchTarget): Boolean {
        if (target.packageName.isBlank() || target.className.isBlank() || target.uid < 0) return false
        return try {
            if (!activity.readyForHandoff()) return false
            // Explicit intents bypass ordinary filter resolution. Re-query by package first.
            if (target !in targets(activity, target.packageName)) return false
            activity.startActivity(launcherIntent()
                .setComponent(ComponentName(target.packageName, target.className))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            true
        } catch (_: RuntimeException) {
            false
        }
    }
}

// App labels and model suggestions can contain control characters or bidi overrides.
internal fun launcherText(text: String): String = text.take(128)
    .replace(Regex("[\\p{Cc}\\p{Cf}\\p{Zl}\\p{Zp}]"), " ").trim()

private fun searchKey(value: String) = Normalizer.normalize(value, Normalizer.Form.NFKC)
    .lowercase(Locale.ROOT).filter(Char::isLetterOrDigit)

private val launcherAliases = listOf(
    setOf("计算器", "calculator", "calc"), setOf("时钟", "闹钟", "clock", "deskclock"),
    setOf("日历", "calendar"), setOf("相机", "camera"), setOf("设置", "settings"),
    setOf("相册", "图库", "gallery", "photos"), setOf("文件", "文件管理", "文件管理器", "files", "filemanager"),
    setOf("浏览器", "browser"), setOf("地图", "maps"), setOf("便签", "笔记", "notes"),
    setOf("微信", "wechat", "weixin"), setOf("支付宝", "alipay"), setOf("哔哩哔哩", "bilibili", "b站"),
    setOf("企业微信", "wecom"), setOf("钉钉", "dingtalk"), setOf("飞书", "feishu"),
    setOf("小红书", "小红薯", "rednote", "xiaohongshu", "xhs"), setOf("抖音", "douyin"),
    setOf("高德地图", "高德", "amap"), setOf("百度地图", "baidumaps", "baidumap"),
    setOf("铁路12306", "12306"), setOf("美团", "meituan"), setOf("饿了么", "eleme"),
    setOf("淘宝", "taobao"), setOf("京东", "jd"), setOf("拼多多", "pdd"),
    setOf("wps", "wpsoffice"), setOf("录音", "录音机", "recorder"),
    setOf("天气", "weather"), setOf("联系人", "通讯录", "contacts"),
    setOf("邮件", "邮箱", "email"), setOf("短信", "messages", "messaging")
)

/** Ranking affects only the local picker. No exact match or alias confers permission to open. */
internal fun launcherMatches(candidates: List<LaunchTarget>, query: String): List<LaunchTarget> {
    val raw = query.trim()
    if (raw.isEmpty()) return candidates
    val key = searchKey(raw)
    if (key.isEmpty()) return emptyList()
    val aliases = launcherAliases.firstOrNull { key in it }.orEmpty()
    return candidates.mapNotNull { target ->
        val label = searchKey(target.label)
        val rank = when {
            target.packageName.equals(raw, ignoreCase = true) -> 0
            label == key -> 1
            label in aliases -> 2
            label.startsWith(key) -> 3
            key in label -> 4
            aliases.any { label.endsWith(it) } -> 5
            target.packageName.contains(raw, ignoreCase = true) -> 6
            else -> return@mapNotNull null
        }
        rank to target
    }.sortedBy { it.first }.map { it.second }
}
