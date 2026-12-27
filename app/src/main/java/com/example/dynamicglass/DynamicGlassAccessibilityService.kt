package com.example.dynamicglass

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.graphics.PixelFormat
import android.os.Build
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import java.util.concurrent.CopyOnWriteArraySet

/** User-enabled activity reader and accessibility-overlay host. */
class DynamicGlassAccessibilityService : AccessibilityService() {
    override fun onServiceConnected() {
        super.onServiceConnected()
        AccessibilityIslandWindow.register(this)
        if (IslandService.isRunning) attachIslandWindow()
    }

    private fun attachIslandWindow() {
        try {
            AccessibilityIslandWindow.attach(this)
            IslandService.onAccessibilityWindowAttached(AccessibilityIslandWindow.view)
        } catch (error: Exception) {
            Log.e("DynamicGlass-A11y", "Unable to attach accessibility island window", error)
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        event ?: return
        val packageName = event.packageName?.toString() ?: return

        // A click reported by another app means the user tapped outside the
        // expanded island. Collapse locally without dismissing any notification.
        if (event.eventType == AccessibilityEvent.TYPE_VIEW_CLICKED &&
            packageName != this.packageName) {
            AccessibilityIslandWindow.view?.collapseForOutsideTap()
        }

        if (!ActivityAppAllowlist.isAllowed(this, packageName)) return
        if (event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED &&
            event.eventType != AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED &&
            event.eventType != AccessibilityEvent.TYPE_NOTIFICATION_STATE_CHANGED) return

        val category = ActivityAppAllowlist.apps.firstOrNull { it.packageName == packageName }?.categoryLabel ?: return
        val parts = LinkedHashSet<String>()
        event.text.forEach { value -> value?.toString()?.trim()?.takeIf { it.isNotEmpty() }?.let(parts::add) }
        if (event.eventType != AccessibilityEvent.TYPE_NOTIFICATION_STATE_CHANGED) {
            rootInActiveWindow?.let { root ->
                try { collectVisibleLabels(root, parts, 0) } finally { root.recycle() }
            }
        }
        val summary = parts.joinToString(" · ").take(320)
        if (summary.isNotBlank()) LiveActivityStore.update(packageName, category, summary)
    }

    private fun collectVisibleLabels(node: AccessibilityNodeInfo, output: MutableSet<String>, depth: Int) {
        if (depth > 8 || output.size >= 24 || node.isPassword || node.isEditable) return
        if (node.className?.toString()?.contains("EditText", ignoreCase = true) == true) return
        node.text?.toString()?.trim()?.takeIf { it.isNotEmpty() }?.let(output::add)
        node.contentDescription?.toString()?.trim()?.takeIf { it.isNotEmpty() }?.let(output::add)
        for (index in 0 until minOf(node.childCount, 20)) {
            val child = node.getChild(index) ?: continue
            try { collectVisibleLabels(child, output, depth + 1) } finally { child.recycle() }
            if (output.size >= 24) break
        }
    }

    /** Opens the system notification shade in response to a deliberate top-edge swipe. */
    fun expandNotificationShade(): Boolean = performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS)

    override fun onInterrupt() { LiveActivityStore.clear() }

    override fun onDestroy() {
        AccessibilityIslandWindow.detach()
        IslandService.stopForAccessibilityUnavailable()
        LiveActivityStore.clear()
        super.onDestroy()
    }
}

/**
 * Hosts the island as an accessibility overlay. This window type is granted
 * by the user's enabled AccessibilityService and does not require
 * SYSTEM_ALERT_WINDOW. All window creation happens with the service token.
 */
object AccessibilityIslandWindow {
    @Volatile var view: IslandView? = null
        private set
    private var windowManager: WindowManager? = null
    private var owner: DynamicGlassAccessibilityService? = null
    private var params: WindowManager.LayoutParams? = null

    @Synchronized
    fun register(service: DynamicGlassAccessibilityService) {
        owner = service
        windowManager = service.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    }

    @Synchronized
    fun attach(service: DynamicGlassAccessibilityService) {
        if (view != null && owner === service && view?.isAttachedToWindow == true) return
        detach()
        val wm = service.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val island = IslandView(service)
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED,
            PixelFormat.TRANSLUCENT
        ).apply {
            setTitle("DynamicGlass Pro 5.0 Accessibility Island")
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = (service.getSharedPreferences(GlassTheme.PREFS_NAME, Context.MODE_PRIVATE)
                .getInt("island_offset_y_dp", 0).coerceIn(0, 36) *
                service.resources.displayMetrics.density).toInt()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        wm.addView(island, lp)
        owner = service
        windowManager = wm
        params = lp
        view = island
    }

    @Synchronized
    fun ensureAttached() {
        val service = owner ?: return
        if (view?.isAttachedToWindow != true) {
            // The system may detach accessibility overlays across display sleep.
            // Drop the stale reference and recreate the window with the live service token.
            view = null
            params = null
            attach(service)
        }
    }

    @Synchronized
    fun updatePosition() {
        val service = owner ?: return
        val wm = windowManager ?: return
        val lp = params ?: return
        val island = view ?: return
        lp.gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
        lp.y = (service.getSharedPreferences(GlassTheme.PREFS_NAME, Context.MODE_PRIVATE)
            .getInt("island_offset_y_dp", 0).coerceIn(0, 36) *
            service.resources.displayMetrics.density).toInt()
        runCatching { wm.updateViewLayout(island, lp) }
    }

    /** Forward the top-edge swipe to Android's native notification shade action. */
    fun expandNotificationShade(): Boolean = owner?.expandNotificationShade() ?: false

    @Synchronized
    fun removeWindow() {
        val island = view
        if (island != null) {
            island.pauseAnimation()
            runCatching { windowManager?.removeView(island) }
        }
        view = null
        params = null
    }

    @Synchronized
    fun detach() {
        removeWindow()
        windowManager = null
        owner = null
    }
}

object LiveActivityStore {
    data class Snapshot(val packageName: String, val category: String, val text: String, val headline: String, val detail: String, val status: String, val updatedAt: Long)
    private const val MAX_AGE_MS = 20_000L
    private val mainHandler = Handler(Looper.getMainLooper())
    private val listeners = CopyOnWriteArraySet<() -> Unit>()
    @Volatile private var current: Snapshot? = null
    @Volatile private var terminalExpiresAt: Long? = null
    private const val TERMINAL_HOLD_MS = 3_500L
    private val expiryRunnable = object : Runnable {
        override fun run() {
            val value = current ?: return
            val now = System.currentTimeMillis()
            val expiresAt = terminalExpiresAt ?: (value.updatedAt + MAX_AGE_MS)
            val remaining = expiresAt - now
            if (remaining <= 0L) {
                current = null
                terminalExpiresAt = null
                notifyListeners()
            } else {
                mainHandler.postDelayed(this, remaining + 25L)
            }
        }
    }

    fun snapshot(): Snapshot? {
        val value = current ?: return null
        val expiresAt = terminalExpiresAt ?: (value.updatedAt + MAX_AGE_MS)
        return value.takeIf { System.currentTimeMillis() < expiresAt }
    }

    fun addListener(listener: () -> Unit) { listeners.add(listener) }
    fun removeListener(listener: () -> Unit) { listeners.remove(listener) }

    fun update(packageName: String, category: String, text: String) {
        val normalized = text.trim().take(320)
        if (normalized.isBlank()) return
        if (!LiveActivityParser.isActionable(category, normalized)) return

        val now = System.currentTimeMillis()
        val content = LiveActivityParser.parse(category, normalized)
        val isTerminal = LiveActivityParser.isTerminal(category, normalized)
        var previous = current

        // Discard an expired slot before comparing priorities. Otherwise a stale
        // navigation snapshot could block a new delivery or music activity.
        val previousExpiry = previous?.let {
            terminalExpiresAt ?: (it.updatedAt + MAX_AGE_MS)
        }
        if (previous != null && previousExpiry != null && now >= previousExpiry) {
            current = null
            terminalExpiresAt = null
            mainHandler.removeCallbacks(expiryRunnable)
            previous = null
        }

        // A lower-priority background event must not replace an active journey.
        // Equal-priority events may update the slot; higher-priority events preempt it.
        if (previous != null && previous.packageName != packageName &&
            activityPriority(category) < activityPriority(previous.category)) return

        // Once completion is detected, ignore stale in-progress labels from the
        // same app during the short terminal display window.
        val previousTerminalExpiry = terminalExpiresAt
        if (previous?.packageName == packageName && previousTerminalExpiry != null &&
            now < previousTerminalExpiry && !isTerminal) return

        val sameActivity = previous?.packageName == packageName &&
            previous.category == category && previous.text == normalized
        if (sameActivity && previousTerminalExpiry != null && isTerminal) {
            // Do not let repeated completion events keep a finished activity alive.
            return
        }

        val next = Snapshot(
            packageName, category, normalized,
            content.headline, content.detail, content.status, now
        )
        val samePresentation = previous != null &&
            previous.packageName == next.packageName &&
            previous.category == next.category &&
            previous.headline == next.headline &&
            previous.detail == next.detail &&
            previous.status == next.status

        // Identical progress events act as a local heartbeat: extend the stale
        // timeout without forcing a redraw or restarting the island animation.
        current = next
        terminalExpiresAt = if (isTerminal) now + TERMINAL_HOLD_MS else null
        mainHandler.removeCallbacks(expiryRunnable)
        val expiresAt = terminalExpiresAt ?: (now + MAX_AGE_MS)
        mainHandler.postDelayed(expiryRunnable, (expiresAt - now) + 25L)
        if (!samePresentation) notifyListeners()
    }

    private fun activityPriority(category: String): Int = when {
        category.contains("导航") -> 4
        category.contains("打车") -> 3
        category.contains("外卖") -> 2
        category.contains("音乐") -> 1
        else -> 0
    }

    fun clear() {
        mainHandler.removeCallbacks(expiryRunnable)
        if (current == null) return
        current = null
        terminalExpiresAt = null
        notifyListeners()
    }

    private fun notifyListeners() {
        mainHandler.post { listeners.forEach { listener -> runCatching { listener() } } }
    }
}
