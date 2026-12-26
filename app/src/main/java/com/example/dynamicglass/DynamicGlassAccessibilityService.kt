package com.example.dynamicglass

import android.accessibilityservice.AccessibilityService
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import java.util.concurrent.CopyOnWriteArrayList

/** User-enabled fallback reader, restricted to the explicit app allowlist. */
class DynamicGlassAccessibilityService : AccessibilityService() {
    override fun onServiceConnected() {
        super.onServiceConnected()
        // Re-publish a still-valid snapshot after Android reconnects the service.
        LiveActivityStore.refresh()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        event ?: return
        val packageName = event.packageName?.toString() ?: return
        if (event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED &&
            event.eventType != AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED &&
            event.eventType != AccessibilityEvent.TYPE_NOTIFICATION_STATE_CHANGED) return
        if (!ActivityAppAllowlist.isAllowed(this, packageName)) {
            if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
                LiveActivityStore.clearIfPackageChanged(packageName)
            }
            return
        }

        val category = ActivityAppAllowlist.apps.firstOrNull { it.packageName == packageName }?.categoryLabel ?: return
        val parts = LinkedHashSet<String>()
        // Do not copy text-change event payloads: they can contain user-entered
        // search queries or form contents. Notification/window labels are enough.
        if (event.eventType != AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED) {
            event.text.forEach { value -> value?.toString()?.trim()?.takeIf { it.isNotEmpty() }?.let(parts::add) }
        }
        if (event.eventType != AccessibilityEvent.TYPE_NOTIFICATION_STATE_CHANGED) {
            rootInActiveWindow?.let { root ->
                try { collectVisibleLabels(root, parts, 0) } finally { root.recycle() }
            }
        }
        val summary = parts.joinToString(" · ").take(320)
        if (summary.isNotBlank()) {
            LiveActivityStore.update(
                packageName,
                category,
                summary,
                isForegroundContext = event.eventType != AccessibilityEvent.TYPE_NOTIFICATION_STATE_CHANGED
            )
        } else LiveActivityStore.clear(packageName)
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

    override fun onInterrupt() { LiveActivityStore.clear() }
}

object LiveActivityStore {
    data class Snapshot(
        val packageName: String,
        val category: String,
        val text: String,
        val updatedAt: Long,
        val isForegroundContext: Boolean = true
    )

    private const val STALE_AFTER_MS = 45_000L
    private val listeners = CopyOnWriteArrayList<() -> Unit>()
    private val expiryHandler = Handler(Looper.getMainLooper())
    private val expiryRunnable = Runnable { snapshot() }
    @Volatile private var current: Snapshot? = null

    fun addListener(listener: () -> Unit) { listeners.addIfAbsent(listener) }
    fun removeListener(listener: () -> Unit) { listeners.remove(listener) }

    /** Revalidate the cached activity and redraw attached island views after reconnect. */
    fun refresh() {
        snapshot()
        notifyListeners()
    }

    fun snapshot(): Snapshot? {
        val value = current ?: return null
        if (System.currentTimeMillis() - value.updatedAt > STALE_AFTER_MS) {
            clear(value.packageName)
            return null
        }
        return value
    }

    fun update(
        packageName: String,
        category: String,
        text: String,
        isForegroundContext: Boolean = true
    ) {
        val normalized = text.trim().take(320)
        if (normalized.isBlank()) {
            clear(packageName)
            return
        }
        val old = current
        val changed = old == null || old.packageName != packageName || old.category != category ||
            old.text != normalized || old.isForegroundContext != isForegroundContext
        current = Snapshot(
            packageName, category, normalized, System.currentTimeMillis(), isForegroundContext
        )
        expiryHandler.removeCallbacks(expiryRunnable)
        expiryHandler.postDelayed(expiryRunnable, STALE_AFTER_MS)
        if (changed) notifyListeners()
    }

    fun clear(packageName: String? = null) {
        val old = current ?: return
        if (packageName != null && old.packageName != packageName) return
        current = null
        expiryHandler.removeCallbacks(expiryRunnable)
        notifyListeners()
    }

    /** Clear an old app's activity when the user switches to another app. */
    fun clearIfPackageChanged(activePackageName: String) {
        val old = current ?: return
        if (old.packageName != activePackageName) clear(old.packageName)
    }

    private fun notifyListeners() {
        listeners.forEach { listener -> runCatching { listener() } }
    }
}
