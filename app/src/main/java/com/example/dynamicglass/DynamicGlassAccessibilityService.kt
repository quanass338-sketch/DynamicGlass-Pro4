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
    private val attachHandler = Handler(Looper.getMainLooper())
    private val attachRetryPolicy = IslandAttachRetryPolicy()
    private val attachRetryRunnable = Runnable {
        if (IslandService.isRunning) attachIslandWindow()
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        AccessibilityIslandWindow.register(this)
        if (IslandService.isRunning) attachIslandWindow()
    }

    private fun attachIslandWindow() {
        try {
            AccessibilityIslandWindow.attach(this)
            attachHandler.removeCallbacks(attachRetryRunnable)
            attachRetryPolicy.reset()
            IslandService.onAccessibilityWindowAttached(AccessibilityIslandWindow.view)
        } catch (error: Exception) {
            Log.e("DynamicGlass-A11y", "Unable to attach accessibility island window", error)
            scheduleAttachRetry()
        }
    }

    /**
     * WindowManager can temporarily reject an accessibility overlay while the
     * service token/display is settling. Retry a few times with bounded backoff;
     * later screen lifecycle events remain the fallback after this short window.
     */
    private fun scheduleAttachRetry() {
        if (!IslandService.isRunning) return
        val delay = attachRetryPolicy.nextDelayMs() ?: return
        attachHandler.removeCallbacks(attachRetryRunnable)
        attachHandler.postDelayed(attachRetryRunnable, delay)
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

        val prefs = getSharedPreferences(GlassTheme.PREFS_NAME, MODE_PRIVATE)
        val readerEnabled = prefs.getBoolean(ActivityReaderPrivacyPolicy.PREF_ENABLED, true)
        val appAllowed = ActivityAppAllowlist.isAllowed(this, packageName)
        if (!ActivityReaderPrivacyPolicy.shouldRead(readerEnabled, appAllowed)) {
            if (!appAllowed) LiveActivityStore.clearForPackage(packageName)
            return
        }
        // Never consume AccessibilityEvent.text: some apps expose typed secrets
        // there even when the source node is an editable/password field.
        if (event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED &&
            event.eventType != AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED) return

        val category = ActivityAppAllowlist.apps.firstOrNull { it.packageName == packageName }?.categoryLabel ?: return
        val parts = LinkedHashSet<String>()
        rootInActiveWindow?.let { root ->
            try {
                if (root.packageName?.toString() == packageName) {
                    collectVisibleLabels(root, parts, 0)
                }
            } finally {
                root.recycle()
            }
        }
        val summary = parts.joinToString(" · ").take(320)
        if (summary.isNotBlank()) LiveActivityStore.update(packageName, category, summary)
    }

    private fun collectVisibleLabels(node: AccessibilityNodeInfo, output: MutableSet<String>, depth: Int) {
        if (depth > 8 || output.size >= 24 || node.isPassword || node.isEditable) return
        if (node.className?.toString()?.contains("EditText", ignoreCase = true) == true) return
        node.text?.toString()?.trim()?.takeIf(ActivityReaderPrivacyPolicy::isSafeLabel)?.let(output::add)
        node.contentDescription?.toString()?.trim()
            ?.takeIf(ActivityReaderPrivacyPolicy::isSafeLabel)?.let(output::add)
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
        attachHandler.removeCallbacks(attachRetryRunnable)
        attachRetryPolicy.reset()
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
/**
 * Compatibility facade for the dedicated accessibility-window controller.
 * Keeping this entry point avoids changing notification, service and UI callers.
 */
object AccessibilityIslandWindow {
    private val controller = IslandWindowController()

    val view: IslandView?
        get() = controller.view

    fun register(service: DynamicGlassAccessibilityService) = controller.register(service)
    fun attach(service: DynamicGlassAccessibilityService) = controller.attach(service)
    fun ensureAttached() = controller.ensureAttached()
    fun updatePosition() = controller.updatePosition()
    fun expandNotificationShade(): Boolean = controller.expandNotificationShade()
    fun removeWindow() = controller.removeWindow()
    fun detach() = controller.detach()
}

object LiveActivityStore {
    data class Snapshot(val packageName: String, val category: String, val text: String, val headline: String, val detail: String, val status: String, val updatedAt: Long)
    private const val MAX_AGE_MS = 20_000L
    private const val TERMINAL_HOLD_MS = 3_500L
    private const val MAX_ACTIVE_ACTIVITIES = 8
    private val mainHandler = Handler(Looper.getMainLooper())
    private val listeners = CopyOnWriteArraySet<() -> Unit>()
    private val queue = LiveActivityQueuePolicy(MAX_ACTIVE_ACTIVITIES)

    private val expiryRunnable = object : Runnable {
        override fun run() {
            val removed = queue.removeExpired(System.currentTimeMillis())
            if (removed) notifyListeners()
            scheduleNextExpiry()
        }
    }

    /** Highest-priority live activity, retained for existing UI callers. */
    fun snapshot(): Snapshot? = queue.snapshots(System.currentTimeMillis()).firstOrNull()

    /** All active activities, ordered by priority then most recent update. */
    fun snapshots(): List<Snapshot> = queue.snapshots(System.currentTimeMillis())

    fun addListener(listener: () -> Unit) { listeners.add(listener) }
    fun removeListener(listener: () -> Unit) { listeners.remove(listener) }

    fun update(packageName: String, category: String, text: String) {
        val normalized = text.trim().take(320)
        if (normalized.isBlank() || !LiveActivityParser.isActionable(category, normalized)) return

        val now = System.currentTimeMillis()
        val content = LiveActivityParser.parse(category, normalized)
        val terminal = LiveActivityParser.isTerminal(category, normalized)
        val before = queue.snapshots(now)
        val previous = before.firstOrNull { it.packageName == packageName && it.category == category }
        val samePresentation = previous != null &&
            previous.headline == content.headline &&
            previous.detail == content.detail &&
            previous.status == content.status

        val next = Snapshot(
            packageName, category, normalized,
            content.headline, content.detail, content.status, now
        )
        val expiresAt = now + if (terminal) TERMINAL_HOLD_MS else MAX_AGE_MS
        val accepted = queue.upsert(next, expiresAt, terminal, now)
        if (!accepted) return
        scheduleNextExpiry()

        val after = queue.snapshots(now)
        if (!samePresentation || before.map { it.packageName to it.category } !=
            after.map { it.packageName to it.category }) notifyListeners()
    }

    fun clearForPackage(packageName: String) {
        if (queue.removePackage(packageName)) {
            scheduleNextExpiry()
            notifyListeners()
        }
    }

    fun clear() {
        mainHandler.removeCallbacks(expiryRunnable)
        if (queue.clear()) notifyListeners()
    }

    private fun scheduleNextExpiry() {
        mainHandler.removeCallbacks(expiryRunnable)
        val next = queue.nextExpiryAt() ?: return
        mainHandler.postDelayed(expiryRunnable, (next - System.currentTimeMillis()).coerceAtLeast(25L))
    }

    private fun notifyListeners() {
        mainHandler.post { listeners.forEach { listener -> runCatching { listener() } } }
    }
}
