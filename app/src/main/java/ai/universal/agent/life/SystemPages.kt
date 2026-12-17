package ai.universal.agent.life

import ai.universal.agent.device.readyForHandoff
import android.app.Activity
import android.app.KeyguardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings

/** Only page IDs cross the model / chat boundary. No custom intents, URIs or extras. */
object SystemPages {
    data class Page(
        val id: String,
        val label: String,
        val action: String,
        internal val requiredFeature: String? = null
    ) {
        // Some Wi-Fi tablets publish settings activities for absent NFC and cellular radios.
        internal fun supportsHardware(hasFeature: (String) -> Boolean): Boolean =
            requiredFeature == null || hasFeature(requiredFeature)
    }

    val pages = pagesFor(Build.VERSION.SDK_INT)

    // The injected SDK version is the device API level in production, and is varied by unit tests.
    @android.annotation.SuppressLint("InlinedApi")
    internal fun pagesFor(sdk: Int): List<Page> = buildList {
        val radio = if (sdk >= Build.VERSION_CODES.TIRAMISU)
            PackageManager.FEATURE_TELEPHONY_RADIO_ACCESS else PackageManager.FEATURE_TELEPHONY
        add(Page("settings", "系统设置", Settings.ACTION_SETTINGS))
        add(Page("wifi", "无线局域网", Settings.ACTION_WIFI_SETTINGS, PackageManager.FEATURE_WIFI))
        add(Page("wifi_ip", "无线网络地址", Settings.ACTION_WIFI_IP_SETTINGS, PackageManager.FEATURE_WIFI))
        add(Page("bluetooth", "蓝牙", Settings.ACTION_BLUETOOTH_SETTINGS, PackageManager.FEATURE_BLUETOOTH))
        add(Page("network", "无线与网络", Settings.ACTION_WIRELESS_SETTINGS))
        add(Page("airplane", "飞行模式", Settings.ACTION_AIRPLANE_MODE_SETTINGS))
        add(Page("mobile", "移动网络", Settings.ACTION_DATA_ROAMING_SETTINGS, radio))
        add(Page("operator", "网络运营商", Settings.ACTION_NETWORK_OPERATOR_SETTINGS, radio))
        if (sdk >= Build.VERSION_CODES.P) {
            add(Page("data_usage", "流量使用情况", Settings.ACTION_DATA_USAGE_SETTINGS))
        }
        add(Page("nfc", "NFC", Settings.ACTION_NFC_SETTINGS, PackageManager.FEATURE_NFC))
        add(Page("vpn", "VPN", Settings.ACTION_VPN_SETTINGS))
        add(Page("display", "显示与亮度", Settings.ACTION_DISPLAY_SETTINGS))
        add(Page("night_display", "夜间护眼", Settings.ACTION_NIGHT_DISPLAY_SETTINGS))
        if (sdk >= Build.VERSION_CODES.S) {
            add(Page("auto_rotate", "自动旋转", Settings.ACTION_AUTO_ROTATE_SETTINGS))
        }
        add(Page("screensaver", "屏幕保护", Settings.ACTION_DREAM_SETTINGS))
        add(Page("captions", "字幕", Settings.ACTION_CAPTIONING_SETTINGS))
        add(Page("sound", "声音与音量", Settings.ACTION_SOUND_SETTINGS))
        add(Page("do_not_disturb", "勿扰模式", Settings.ACTION_ZEN_MODE_PRIORITY_SETTINGS))
        add(Page("battery", "省电模式", Settings.ACTION_BATTERY_SAVER_SETTINGS))
        add(Page("storage", "存储空间", Settings.ACTION_INTERNAL_STORAGE_SETTINGS))
        add(Page("apps", "应用管理", Settings.ACTION_MANAGE_APPLICATIONS_SETTINGS))
        add(Page("default_apps", "默认应用", Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS))
        add(Page("home", "默认桌面", Settings.ACTION_HOME_SETTINGS))
        if (sdk >= Build.VERSION_CODES.TIRAMISU) {
            add(Page("notifications", "应用通知", Settings.ACTION_ALL_APPS_NOTIFICATION_SETTINGS))
        }
        add(Page("sync", "账号同步", Settings.ACTION_SYNC_SETTINGS))
        add(Page("location", "定位服务", Settings.ACTION_LOCATION_SOURCE_SETTINGS))
        add(Page("privacy", "隐私设置", Settings.ACTION_PRIVACY_SETTINGS))
        add(Page("input_method", "输入法", Settings.ACTION_INPUT_METHOD_SETTINGS))
        add(Page("input_language", "输入法语言", Settings.ACTION_INPUT_METHOD_SUBTYPE_SETTINGS))
        add(Page("hardware_keyboard", "实体键盘", Settings.ACTION_HARD_KEYBOARD_SETTINGS))
        add(Page("dictionary", "个人词典", Settings.ACTION_USER_DICTIONARY_SETTINGS))
        add(Page("language", "语言与地区", Settings.ACTION_LOCALE_SETTINGS))
        if (sdk >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            add(Page("regional", "地区偏好", Settings.ACTION_REGIONAL_PREFERENCES_SETTINGS))
        }
        // Public Settings constants added in API 36, newer than this project's compileSdk.
        if (sdk >= 36) {
            add(Page("region", "地区", "android.settings.REGION_SETTINGS"))
            add(Page("first_day", "每周第一天", "android.settings.FIRST_DAY_OF_WEEK_SETTINGS"))
            add(Page("temperature", "温度单位", "android.settings.TEMPERATURE_UNIT_SETTINGS"))
            add(Page("measurements", "计量单位", "android.settings.MEASUREMENT_SYSTEM_SETTINGS"))
        }
        add(Page("date_time", "日期与时间", Settings.ACTION_DATE_SETTINGS))
        add(Page("cast", "无线投屏", Settings.ACTION_CAST_SETTINGS))
        add(Page("print", "打印", Settings.ACTION_PRINT_SETTINGS))
        add(Page("device_info", "关于设备", Settings.ACTION_DEVICE_INFO_SETTINGS))
        add(Page("regulatory", "监管信息", Settings.ACTION_SHOW_REGULATORY_INFO))
    }

    fun find(id: String): Page? = pages.firstOrNull { it.id == id }

    /** Perform discovery off the UI thread. A manufacturer can omit any of these pages. */
    fun available(context: Context): List<Page> = pages.filter { resolve(context, it) != null }

    fun isAvailable(context: Context, id: String): Boolean =
        find(id)?.let { resolve(context, it) } != null

    @Suppress("DEPRECATION")
    private fun resolve(context: Context, page: Page): Intent? = try {
        val intent = Intent(page.action)
        val flags = PackageManager.MATCH_DEFAULT_ONLY or PackageManager.MATCH_SYSTEM_ONLY
        val manager = context.packageManager
        val matches = if (page.supportsHardware(manager::hasSystemFeature)) {
            manager.queryIntentActivities(intent, flags)
        } else emptyList()
        matches.firstNotNullOfOrNull { match ->
            val activity = match.activityInfo ?: return@firstNotNullOfOrNull null
            val app = activity.applicationInfo ?: return@firstNotNullOfOrNull null
            val permission = activity.permission
            if (!activity.exported || !activity.enabled || !app.enabled ||
                app.flags and ApplicationInfo.FLAG_SYSTEM == 0 ||
                app.flags and ApplicationInfo.FLAG_SUSPENDED != 0 ||
                (permission != null && context.checkSelfPermission(permission) != PackageManager.PERMISSION_GRANTED)
            ) return@firstNotNullOfOrNull null
            intent.setComponent(ComponentName(activity.packageName, activity.name))
        }
    } catch (_: RuntimeException) {
        null
    }

    /** Called on a user tap. A successful launch says nothing about changes inside Settings. */
    fun open(context: Context, id: String): Boolean {
        val page = find(id) ?: return false
        return try {
            if (context is Activity && !context.readyForHandoff()) return false
            if (Looper.myLooper() != Looper.getMainLooper() ||
                context.getSystemService(KeyguardManager::class.java)?.isKeyguardLocked != false ||
                context.getSystemService(PowerManager::class.java)?.isInteractive != true
            ) return false
            val intent = resolve(context, page) ?: return false
            if (context !is Activity) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            true
        } catch (_: RuntimeException) {
            false
        }
    }
}
