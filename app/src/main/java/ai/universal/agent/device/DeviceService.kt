package ai.universal.agent.device

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.view.accessibility.AccessibilityEvent
import androidx.compose.runtime.*

/** No event text or screenshots are collected. All reads originate in the active, user-selected task. */
class DeviceService : AccessibilityService() {
    companion object {
        internal var current by mutableStateOf<DeviceService?>(null)
            private set
    }
    private var active: DeviceOverlay? = null

    override fun onServiceConnected() {
        super.onServiceConnected()
        current = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit

    internal fun startReview(target: LaunchTarget, recipient: String, stop: () -> Unit): DeviceOverlay? {
        if (current !== this || active != null) return null
        val overlay = DeviceOverlay(this, target, recipient, stop)
        active = overlay
        return try {
            serviceInfo = serviceInfo.apply { packageNames = arrayOf(target.packageName) }
            overlay.waiting()
            overlay
        } catch (_: RuntimeException) {
            overlay.close()
            null
        }
    }

    internal fun release(overlay: DeviceOverlay) {
        if (active !== overlay) return
        active = null
        runCatching { serviceInfo = serviceInfo.apply { packageNames = arrayOf(packageName) } }
    }

    override fun onInterrupt() { active?.cancel() }
    internal fun revoke() {
        disconnect()
        disableSelf()
    }
    private fun disconnect() {
        if (current === this) current = null
        active?.cancel()
    }

    override fun onUnbind(intent: Intent?): Boolean {
        disconnect()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        disconnect()
        super.onDestroy()
    }
}
