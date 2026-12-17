package ai.universal.agent.life

import ai.universal.agent.device.AppEntry
import ai.universal.agent.device.launcherText
import ai.universal.agent.device.publicActivities
import ai.universal.agent.device.readyForHandoff
import ai.universal.agent.device.systemApp
import android.app.Activity
import android.app.DownloadManager
import android.app.SearchManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.AlarmClock
import android.provider.CalendarContract
import android.provider.ContactsContract
import android.provider.MediaStore
import java.time.LocalDateTime

/** Built locally from public handlers. Nothing here goes into history or a model prompt. */
internal data class DailyTarget(
    val label: String, val component: ComponentName, val uid: Int, val system: Boolean
) {
    fun matches(entry: AppEntry) = entry.packageName == component.packageName && entry.uid == uid
    override fun toString() = "DailyTarget()"
}

internal object DailyRoutes {
    private fun intent(action: Daily, value: String? = null): Intent = when (action) {
        Daily.ALARM -> Intent(AlarmClock.ACTION_SET_ALARM).apply {
            if (value != null) {
                val time = requireNotNull(ClockInput.alarm(value))
                putExtra(AlarmClock.EXTRA_HOUR, time.hour)
                putExtra(AlarmClock.EXTRA_MINUTES, time.minute)
                putExtra(AlarmClock.EXTRA_SKIP_UI, false)
            }
        }
        Daily.TIMER -> Intent(AlarmClock.ACTION_SET_TIMER).apply {
            if (value != null) {
                putExtra(AlarmClock.EXTRA_LENGTH, requireNotNull(ClockInput.seconds(value)))
                putExtra(AlarmClock.EXTRA_SKIP_UI, false)
            }
        }
        Daily.ALARMS -> Intent(AlarmClock.ACTION_SHOW_ALARMS)
        Daily.TIMERS -> Intent(AlarmClock.ACTION_SHOW_TIMERS)
        Daily.MAP -> Intent(Intent.ACTION_VIEW,
            Uri.parse(LifeAction(LifeAction.Kind.MAP, value ?: "station").mapUri()))
        Daily.CALENDAR -> Intent(Intent.ACTION_INSERT).apply {
            setDataAndType(CalendarContract.Events.CONTENT_URI, "vnd.android.cursor.dir/event")
            if (value != null) putExtra(CalendarContract.Events.TITLE, value)
        }
        Daily.SEARCH -> Intent(Intent.ACTION_WEB_SEARCH).apply {
            if (value != null) putExtra(SearchManager.QUERY, value)
        }
        Daily.WEB -> Intent(Intent.ACTION_VIEW,
            Uri.parse(if (value == null) "https://example.org/" else requireNotNull(Daily.webAddress(value))))
            .addCategory(Intent.CATEGORY_BROWSABLE)
        Daily.PHOTO -> Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)
        Daily.VIDEO -> Intent(MediaStore.INTENT_ACTION_VIDEO_CAMERA)
        Daily.DOWNLOADS -> Intent(DownloadManager.ACTION_VIEW_DOWNLOADS)
        Daily.CALCULATOR -> Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_CALCULATOR)
        Daily.GALLERY -> Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_GALLERY)
        Daily.FILES -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_FILES)
        } else error("File app category requires Android 10")
        Daily.CONTACT -> Intent(Intent.ACTION_INSERT).apply {
            setDataAndType(ContactsContract.Contacts.CONTENT_URI, ContactsContract.Contacts.CONTENT_TYPE)
            if (value != null) putExtra(ContactsContract.Intents.Insert.NAME, value)
        }
        Daily.DIAL -> Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", value ?: "10086", null))
        Daily.SMS -> Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:")).apply {
            if (value != null) putExtra("sms_body", value)
        }
        Daily.EMAIL -> Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:")).apply {
            if (value != null) putExtra(Intent.EXTRA_TEXT, value)
        }
        Daily.WALLPAPER -> Intent(Intent.ACTION_SET_WALLPAPER)
    }

    private fun handlers(context: Context, action: Daily, query: Intent) = when {
        action == Daily.DIAL && !context.packageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY) -> emptyList()
        (action == Daily.PHOTO || action == Daily.VIDEO) &&
            !context.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY) -> emptyList()
        else -> publicActivities(context, query)
    }

    fun targets(context: Context, action: Daily): List<DailyTarget> = try {
        handlers(context, action, intent(action)).map { match ->
            val activity = match.activityInfo
            val app = activity.applicationInfo
            val label = runCatching { launcherText(app.loadLabel(context.packageManager).toString()) }
                .getOrNull().orEmpty().ifBlank { activity.packageName }
            DailyTarget(label, ComponentName(activity.packageName, activity.name), app.uid, app.systemApp)
        }.distinctBy { it.component.packageName }.sortedByDescending { it.system }
    } catch (_: RuntimeException) {
        emptyList()
    }

    fun available(context: Context) = Daily.entries.associateWith { targets(context, it) }.filterValues { it.isNotEmpty() }

    fun open(activity: Activity, request: DailyRequest, target: DailyTarget): Boolean {
        if (!activity.readyForHandoff() || request.error(LocalDateTime.now()) != null) return false
        return try {
            val intent = intent(request.action, request.value).setPackage(target.component.packageName)
            val matches = handlers(activity, request.action, intent)
            if (matches.none { match ->
                val info = match.activityInfo
                info.applicationInfo.uid == target.uid && info.applicationInfo.systemApp == target.system &&
                    info.packageName == target.component.packageName && info.name == target.component.className
            }) return false
            activity.startActivity(intent.setComponent(target.component))
            true
        } catch (_: RuntimeException) {
            false
        }
    }
}
