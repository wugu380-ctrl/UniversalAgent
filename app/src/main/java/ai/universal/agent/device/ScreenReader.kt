package ai.universal.agent.device

import android.accessibilityservice.AccessibilityService
import android.app.KeyguardManager
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.os.SystemClock
import android.text.InputType
import android.view.accessibility.AccessibilityNodeInfo as Node

/** On-demand inspection only. The caller owns app selection, review, and one-shot approval. */
object ScreenReader {
    private val forbidden = setOf(
        "android", "ai.universal.agent", "com.android.systemui", "com.android.settings",
        "com.android.packageinstaller", "com.google.android.packageinstaller", "com.miui.packageinstaller",
        "com.android.permissioncontroller", "com.google.android.permissioncontroller",
        "com.miui.securitycenter", "com.miui.securitycore", "com.android.keychain",
        "com.android.phone", "com.android.incallui", "com.google.android.gms",
        "com.android.vending", "com.eg.android.AlipayGphone",
        "rikka.sui", "com.noshufou.android.su"
    )
    private val restrictedPackage = Regex(
        """(?i)bank|wallet|password|authenticator|keyguard|permissioncontroller|packageinstaller|""" +
            """(?:^|\.)(?:settings|systemui|pay|securitycenter|bitwarden|keepass|""" +
            """magisk|kernelsu|ksunext|sukisu|apatch|shizuku|superuser|supersu|kingroot|kinguser)(?:\.|$)"""
    )

    fun acceptsPackage(packageName: String) = packageName.isNotBlank() &&
        packageName !in forbidden && !restrictedPackage.containsMatchIn(packageName)

    fun acceptsInput(text: String) = ScreenPolicy.acceptsInput(text)

    /** While a preview is displayed, check window identity only. No traversal or text reads. */
    internal fun sameWindow(service: AccessibilityService, page: ScreenSnapshot): Boolean {
        if (!service.unlocked()) return false
        return try {
            if (Build.VERSION.SDK_INT >= 33) service.clearCache()
            val root = service.rootInActiveWindow ?: return false
            try {
                root.windowId == page.windowId && root.packageName?.toString() == page.packageName
            } finally {
                @Suppress("DEPRECATION")
                if (Build.VERSION.SDK_INT < 33) root.recycle()
            }
        } catch (_: RuntimeException) { false }
    }

    fun read(service: AccessibilityService, packageName: String): ScreenSnapshot? =
        scan(service, packageName) { snapshot, _, _ -> snapshot }

    /** True means the target accepted an action. The next observation must verify its effect. */
    fun perform(
        service: AccessibilityService, snapshot: ScreenSnapshot, nodeId: Int, action: String, text: String
    ): Boolean = scan(service, snapshot.packageName) { fresh, rows, live ->
        val target = fresh.target(snapshot, nodeId, action, text) ?: return@scan false
        val node = live.getValue(target.path)
        // Refresh the exact node once more just before dispatch, especially for editable fields.
        if (!node.refresh() || node.packageName?.toString() != snapshot.packageName ||
            node.windowId != snapshot.windowId || !node.isVisibleToUser ||
            node.observation(target.path) != rows.single { it.path == target.path } ||
            !service.unlocked()) return@scan false
        when (action) {
            "click" -> node.performAction(Node.ACTION_CLICK)
            "scroll_forward" -> node.performAction(Node.ACTION_SCROLL_FORWARD)
            "scroll_backward" -> node.performAction(Node.ACTION_SCROLL_BACKWARD)
            "input" -> node.performAction(Node.ACTION_SET_TEXT, Bundle().apply {
                putCharSequence(Node.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
            })
            else -> false
        }
    } ?: false

    private fun AccessibilityService.unlocked(): Boolean {
        val lock = getSystemService(KeyguardManager::class.java) ?: return false
        return !lock.isKeyguardLocked && !lock.isDeviceLocked &&
            getSystemService(PowerManager::class.java)?.isInteractive == true
    }

    private fun <T> scan(
        service: AccessibilityService, pkg: String,
        use: (ScreenSnapshot, List<Observation>, Map<List<Int>, Node>) -> T
    ): T? {
        val live = mutableMapOf<List<Int>, Node>()
        var active: Node? = null
        try {
            if (!acceptsPackage(pkg) || pkg == service.packageName || !service.unlocked()) return null
            val deadline = SystemClock.uptimeMillis() + 1500L
            if (Build.VERSION.SDK_INT >= 33) service.clearCache()
            val root = service.rootInActiveWindow ?: return null
            val rows = mutableListOf<Observation>()
            fun visit(node: Node, path: List<Int>) {
                live[path] = node
                check(live.size <= ScreenPolicy.MAX_VISITS && path.size <= 32 &&
                    SystemClock.uptimeMillis() < deadline)
                if (Build.VERSION.SDK_INT < 33) check(node.refresh())
                check(node.packageName?.toString() == pkg && node.windowId == root.windowId)
                if (node.isVisibleToUser) rows.add(node.observation(path))
                for (i in 0 until node.childCount) {
                    visit(checkNotNull(node.getChild(i)), path + i)
                }
            }
            visit(root, emptyList())
            val snapshot = ScreenPolicy.snapshot(pkg, root.windowId, rows) ?: return null
            active = service.rootInActiveWindow ?: return null
            if (active != root || active.packageName?.toString() != pkg ||
                !service.unlocked() || SystemClock.uptimeMillis() >= deadline) return null
            return use(snapshot, rows, live)
        } catch (_: RuntimeException) {
            // Missing views, an incomplete scan or a disconnected service invalidate this request.
            return null
        } finally {
            @Suppress("DEPRECATION")
            if (Build.VERSION.SDK_INT < 33) {
                active?.recycle()
                live.values.forEach { it.recycle() }
            }
        }
    }

    private fun Node.observation(path: List<Int>): Observation {
        check(!isPassword && !passwordType(inputType))
        if (Build.VERSION.SDK_INT >= 34) check(!isAccessibilityDataSensitive)
        val rect = Rect().also(::getBoundsInScreen)
        val ids = actionList.map { it.id }
        val editor = isEditable || Node.ACTION_SET_TEXT in ids || className?.endsWith("EditText") == true
        val supported = buildList {
            if (isEnabled && !rect.isEmpty) {
                if (isClickable && !editor && !isCheckable && Node.ACTION_CLICK in ids) add("click")
                if (isEditable && Node.ACTION_SET_TEXT in ids &&
                    (inputType == InputType.TYPE_NULL || (inputType and InputType.TYPE_MASK_CLASS) == InputType.TYPE_CLASS_TEXT)
                ) add("input")
                if (isScrollable && Node.ACTION_SCROLL_FORWARD in ids) add("scroll_forward")
                if (isScrollable && Node.ACTION_SCROLL_BACKWARD in ids) add("scroll_backward")
            }
        }
        val metadata = buildList {
            viewIdResourceName?.substringAfterLast('/')?.let { add(it) }
            if (Build.VERSION.SDK_INT >= 30) stateDescription?.let { add(it.toString()) }
            actionList.mapNotNullTo(this) { it.label?.toString() }
        }
        val identity = listOf(hashCode(), className, rect, inputType, isEnabled, isSelected,
            isFocused, isChecked, isCheckable, childCount, ids,
            if (Build.VERSION.SDK_INT >= 33) uniqueId else null).toString()
        return Observation(path, identity, text?.toString().orEmpty(), contentDescription?.toString().orEmpty(),
            hintText?.toString().orEmpty(), metadata.joinToString(" "), editor, isShowingHintText, supported)
    }

    internal fun passwordType(type: Int): Boolean {
        val variation = type and InputType.TYPE_MASK_VARIATION
        return when (type and InputType.TYPE_MASK_CLASS) {
            InputType.TYPE_CLASS_TEXT -> variation == InputType.TYPE_TEXT_VARIATION_PASSWORD ||
                variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD ||
                variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD
            InputType.TYPE_CLASS_NUMBER -> variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD
            else -> false
        }
    }
}
