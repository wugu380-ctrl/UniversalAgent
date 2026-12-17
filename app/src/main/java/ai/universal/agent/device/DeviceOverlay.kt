package ai.universal.agent.device

import android.content.res.Configuration
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.*
import android.view.WindowManager
import android.view.WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
import android.view.WindowManager.LayoutParams.FLAG_SECURE
import android.view.WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY
import android.widget.*
import kotlinx.coroutines.*

/** A non-focusable system accessibility window keeps the selected app as the inspection target. */
internal class DeviceOverlay(
    private val service: DeviceService, val target: LaunchTarget,
    private val recipient: String, private val stop: () -> Unit
) {
    private val wm = requireNotNull(service.getSystemService(WindowManager::class.java))
    private val metrics get() = service.resources.displayMetrics
    private val dark = service.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK ==
        Configuration.UI_MODE_NIGHT_YES
    private val surface = Color.parseColor(if (dark) "#282637" else "#FCFBFF")
    private val ink = Color.parseColor(if (dark) "#F3F0FF" else "#1E1E30")
    private val accent = Color.parseColor("#614CD1")
    private var showing: View? = null
    private var closed = false
    private var pending: CompletableDeferred<Unit>? = null
    private var permittedLocalRead = false

    private fun dp(value: Int) = (value * metrics.density).toInt()
    private fun rounded(color: Int, radius: Int) = GradientDrawable().apply {
        cornerRadius = dp(radius).toFloat()
        setColor(color)
    }

    private fun hide() {
        showing?.let { runCatching { wm.removeViewImmediate(it) } }
        showing = null
    }

    fun close() {
        if (closed) return
        closed = true
        pending?.cancel()
        hide()
        service.release(this)
    }

    fun cancel() {
        if (!closed) {
            close()
            stop()
        }
    }

    private fun display(view: View, panel: Boolean) {
        check(!closed)
        hide()
        val params = WindowManager.LayoutParams(
            if (panel) minOf(dp(432), metrics.widthPixels - dp(24)) else WRAP_CONTENT,
            WRAP_CONTENT, TYPE_ACCESSIBILITY_OVERLAY,
            FLAG_NOT_FOCUSABLE or FLAG_SECURE, PixelFormat.TRANSLUCENT
        ).apply {
            gravity = if (panel) Gravity.CENTER else Gravity.TOP or Gravity.END
            if (!panel) { x = dp(12); y = dp(12) }
            title = "Universal Agent"
        }
        wm.addView(view, params)
        showing = view
    }

    private fun button(label: String, primary: Boolean = false, click: () -> Unit) = Button(service).apply {
        text = label
        isAllCaps = false
        textSize = 15f
        setTextColor(if (primary) Color.WHITE else ink)
        background = rounded(if (primary) accent else surface, 24)
        setPadding(dp(16), 0, dp(16), 0)
        minHeight = dp(48)
        filterTouchesWhenObscured = true
        setOnClickListener { click() }
    }

    fun waiting() {
        display(button("Agent  ·  停止任务", true, ::cancel), false)
    }

    private suspend fun ask(title: String, detail: String, accept: String, page: ScreenSnapshot? = null) {
        currentCoroutineContext().ensureActive()
        if (closed || DeviceService.current !== service) throw CancellationException()
        val response = CompletableDeferred<Unit>()
        pending = response
        val card = LinearLayout(service).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(20), dp(20), dp(14))
            background = rounded(surface, 24)
            elevation = dp(12).toFloat()
        }
        fun label(value: String, size: Float) = TextView(service).apply {
            text = value
            textSize = size
            setTextColor(ink)
            setLineSpacing(dp(3).toFloat(), 1f)
        }
        card.addView(label(title, 19f).apply { setTypeface(null, Typeface.BOLD) })
        val scroll = ScrollView(service)
        val summary = label("应用  ${target.label}  ·  ${target.packageName}\n\n$detail", 15f).apply {
            setPadding(0, dp(12), 0, dp(12))
        }
        scroll.addView(summary)
        val width = minOf(dp(432), metrics.widthPixels - dp(24)) - dp(40)
        summary.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
        val limit = (metrics.heightPixels - dp(220)).coerceIn(dp(72), dp(330))
        card.addView(scroll, MATCH_PARENT, minOf(summary.measuredHeight, limit))
        val actions = LinearLayout(service).apply { gravity = Gravity.END or Gravity.CENTER_VERTICAL }
        actions.addView(button("停止任务", click = ::cancel))
        val readyAt = SystemClock.elapsedRealtime() + 450
        actions.addView(button(accept, true) {
            if (SystemClock.elapsedRealtime() >= readyAt && pending === response) response.complete(Unit)
        })
        card.addView(actions, MATCH_PARENT, WRAP_CONTENT)
        try {
            display(card, true)
            val accepted = withTimeoutOrNull(90_000L) {
                if (page != null) {
                    while (!response.isCompleted) {
                        if (closed || !ScreenReader.sameWindow(service, page)) return@withTimeoutOrNull false
                        delay(180)
                    }
                }
                response.await()
                SystemClock.elapsedRealtime() < readyAt + 90_000L
            }
            if (accepted != true) cancel()
        } catch (_: RuntimeException) {
            cancel()
        } finally {
            pending = null
            hide()
        }
        currentCoroutineContext().ensureActive()
        if (closed || DeviceService.current !== service) throw CancellationException()
        waiting()
    }

    private fun read() = if (closed || DeviceService.current !== service) null
        else ScreenReader.read(service, target.packageName)

    suspend fun review(): ScreenSnapshot? {
        if (!permittedLocalRead) {
            ask("允许在本机读取控件？",
                "仅限本次任务和上方应用。读取可见文字与控件，用于预览和核对动作。每次发给模型前，会请你确认具体内容。不会截图。",
                "本次允许")
            permittedLocalRead = true
            delay(200)
        }
        val page = read() ?: return null
        val preview = page.nodes.joinToString("\n") { node ->
            val actions = node.actions.joinToString("、") { actionLabel(it) }
            "${node.id}  ${node.label}" + if (actions.isBlank()) "" else "  ·  $actions"
        }
        ask("分享这 ${page.nodes.size} 项控件？",
            "发送给  $recipient\n请检查下方文字，可能包含隐私。内容会随本次任务的后续请求发送，模型回复可能引用这些文字。\n\n$preview",
            "仅分享这次", page)
        return page.takeIf { read() == it }
    }

    suspend fun act(page: ScreenSnapshot, node: ScreenNode, action: String, text: String,
                    dispatched: () -> Unit): ActResult {
        if (read() != page) return ActResult.BLOCKED
        val value = if (action == "input") "\n\n输入内容\n$text" else ""
        ask("允许${actionLabel(action)}？", "目标控件  ${node.id}  ·  ${node.label}$value\n\n只执行这一步。若目标或内容有误，请停止任务。", "仅执行一次", page)
        currentCoroutineContext().ensureActive()
        if (closed || !ScreenReader.perform(service, page, node.id, action, text)) return ActResult.BLOCKED
        dispatched()
        delay(450)
        val after = read()
        return if (after != null && after != page) ActResult.CHANGED else ActResult.UNVERIFIED
    }
}
