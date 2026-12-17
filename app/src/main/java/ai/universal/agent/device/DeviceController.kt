package ai.universal.agent.device

import ai.universal.agent.Profile
import ai.universal.agent.access
import ai.universal.agent.codingOnly
import android.app.Activity
import android.app.Application
import android.os.SystemClock
import androidx.compose.runtime.*
import kotlinx.coroutines.*
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

internal class OpenRequest(val suggested: String, val candidates: List<LaunchTarget>, owner: Job) {
    val choice = CompletableDeferred<LaunchTarget?>(owner)
    private val deadline = SystemClock.elapsedRealtime() + 90_000L
    fun stillValid() = choice.isActive && SystemClock.elapsedRealtime() < deadline
}

/** Main-thread UI bridge. No Activity reference survives an individual button click. */
internal class DeviceController(private val app: Application, private val stop: () -> Unit) {
    private val prefs = app.getSharedPreferences("settings", 0)
    var enabled by mutableStateOf(prefs.getBoolean("deviceTools", false))
        private set
    var request by mutableStateOf<OpenRequest?>(null)
        private set
    private var session: Session? = null
    // Preserve the audit entry if Stop arrives between dispatch and the post-action check.
    var unrecordedDispatch: String? = null
        private set
    fun recorded() { unrecordedDispatch = null }

    fun enable(value: Boolean) {
        enabled = value
        prefs.edit().putBoolean("deviceTools", value).apply()
        if (!value && session != null) {
            stop()
            finish()
        }
    }

    fun begin(profile: Profile): DeviceTurn? {
        if (!enabled || !profile.tools || profile.access?.codingOnly == true) return null
        val recipient = launcherText(profile.model) + "\n" + profile.baseUrl.toHttpUrlOrNull()?.host.orEmpty()
        val port = Session(DeviceService.current, recipient)
        session = port
        return DeviceTurn(port)
    }

    fun finish() {
        request?.choice?.cancel()
        request = null
        session?.close()
        session = null
    }

    fun reject(pending: OpenRequest) {
        if (request === pending) {
            request = null
            pending.choice.cancel()
            stop()
        }
    }

    fun open(pending: OpenRequest, activity: Activity, target: LaunchTarget) {
        if (pending !== request || !enabled) return
        if (!pending.stillValid()) { reject(pending); return }
        request = null
        val allowed = target in pending.candidates && Launcher.open(activity, target)
        if (allowed) unrecordedDispatch = "已请求打开「${target.label}」"
        pending.choice.complete(target.takeIf { allowed })
    }

    private inner class Session(
        private val service: DeviceService?, private val recipient: String
    ) : DevicePort {
        override val screenAvailable get() = service != null && DeviceService.current === service
        private var controls: DeviceOverlay? = null

        fun close() {
            controls?.close()
            controls = null
        }

        override suspend fun chooseAndOpen(suggested: String): LaunchTarget? {
            val options = withContext(Dispatchers.IO) { Launcher.list(app) }
            return withContext(Dispatchers.Main.immediate) {
                if (session !== this@Session || !enabled) throw CancellationException()
                val pending = OpenRequest(suggested, options, currentCoroutineContext().job)
                request = pending
                try {
                    val selected = withTimeoutOrNull(90_000L) { pending.choice.await() }
                    if (selected == null) {
                        if (!pending.choice.isCompleted) throw CancellationException("等待应用选择超时")
                        return@withContext null
                    }
                    if (service != null && screenAvailable && ScreenReader.acceptsPackage(selected.packageName)) {
                        controls = service.startReview(selected, recipient, stop)
                    }
                    selected
                } finally {
                    if (request === pending) request = null
                    pending.choice.cancel()
                }
            }
        }

        override suspend fun review(target: LaunchTarget) = withContext(Dispatchers.Main.immediate) {
            controls?.takeIf { it.target == target && screenAvailable }?.review()
        }

        override suspend fun confirmAndAct(target: LaunchTarget, screen: ScreenSnapshot, node: ScreenNode,
                                           action: String, text: String) = withContext(Dispatchers.Main.immediate) {
            controls?.takeIf { it.target == target && screenAvailable }
                ?.act(screen, node, action, text) {
                    unrecordedDispatch = "已请求${actionLabel(action)} · 结果未核实"
                } ?: ActResult.BLOCKED
        }
    }
}
