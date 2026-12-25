package com.example.dynamicglass

import android.accessibilityservice.AccessibilityService
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import java.util.concurrent.CopyOnWriteArraySet

/** User-enabled fallback reader, restricted to the explicit app allowlist. */
class DynamicGlassAccessibilityService : AccessibilityService() {
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        event ?: return
        val packageName = event.packageName?.toString() ?: return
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

    override fun onInterrupt() { LiveActivityStore.clear() }

    override fun onDestroy() {
        LiveActivityStore.clear()
        super.onDestroy()
    }
}

object LiveActivityStore {
    data class Snapshot(val packageName: String, val category: String, val text: String, val headline: String, val detail: String, val status: String, val updatedAt: Long)
    private const val MAX_AGE_MS = 20_000L
    private val mainHandler = Handler(Looper.getMainLooper())
    private val listeners = CopyOnWriteArraySet<() -> Unit>()
    @Volatile private var current: Snapshot? = null
    private val expiryRunnable = object : Runnable {
        override fun run() {
            val value = current ?: return
            val remaining = MAX_AGE_MS - (System.currentTimeMillis() - value.updatedAt)
            if (remaining <= 0L) {
                current = null
                notifyListeners()
            } else {
                mainHandler.postDelayed(this, remaining + 25L)
            }
        }
    }

    fun snapshot(): Snapshot? {
        val value = current ?: return null
        return value.takeIf { System.currentTimeMillis() - it.updatedAt <= MAX_AGE_MS }
    }

    fun addListener(listener: () -> Unit) { listeners.add(listener) }
    fun removeListener(listener: () -> Unit) { listeners.remove(listener) }

    fun update(packageName: String, category: String, text: String) {
        val normalized = text.trim().take(320)
        if (normalized.isBlank()) return
        val content = LiveActivityParser.parse(category, normalized)
        val previous = current
        if (previous?.packageName == packageName && previous.text == normalized &&
            System.currentTimeMillis() - previous.updatedAt < 1_000L) return
        current = Snapshot(packageName, category, normalized, content.headline, content.detail, content.status, System.currentTimeMillis())
        mainHandler.removeCallbacks(expiryRunnable)
        mainHandler.postDelayed(expiryRunnable, MAX_AGE_MS + 25L)
        notifyListeners()
    }

    fun clear() {
        mainHandler.removeCallbacks(expiryRunnable)
        if (current == null) return
        current = null
        notifyListeners()
    }

    private fun notifyListeners() {
        mainHandler.post { listeners.forEach { listener -> runCatching { listener() } } }
    }
}
