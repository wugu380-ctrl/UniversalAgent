package ai.universal.agent.life

import ai.universal.agent.device.publicActivities
import ai.universal.agent.life.LifeAction.Kind
import android.content.Context
import android.content.Intent
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Expose only operation names and public page IDs. Never send packages, labels or handler counts. */
internal class LifeCapabilities(
    val tools: Set<String> = Kind.entries.mapTo(mutableSetOf()) { it.tool },
    val pages: List<String> = SystemPages.pages.map { it.id }
) {
    fun allows(action: LifeAction): Boolean = if (action.kind == Kind.SETTINGS) action.text in pages
        else action.kind.tool in tools

    companion object {
        suspend fun discover(context: Context): LifeCapabilities = withContext(Dispatchers.IO) {
            val supported = buildSet {
                add(Kind.APP.tool)
                add(Kind.SHARE.tool)
                if (maps(context).isNotEmpty()) add(Kind.MAP.tool)
                for ((task, kind) in listOf(Daily.CALENDAR to Kind.CALENDAR, Daily.ALARM to Kind.ALARM, Daily.TIMER to Kind.TIMER)) {
                    if (DailyRoutes.targets(context, task).isNotEmpty()) add(kind.tool)
                }
            }
            LifeCapabilities(supported, SystemPages.available(context).map { it.id })
        }

        fun maps(context: Context): List<MapTarget> {
            val sample = LifeAction(Kind.MAP, "station")
            return MapTarget.entries.filter { target ->
                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(sample.mapUri(target))).setPackage(target.packageName)
                runCatching { publicActivities(context, intent).isNotEmpty() }.getOrDefault(false)
            }
        }
    }
}
