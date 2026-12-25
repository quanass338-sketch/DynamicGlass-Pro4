package com.example.dynamicglass

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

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
}

object LiveActivityStore {
    data class Snapshot(val packageName: String, val category: String, val text: String, val updatedAt: Long)
    @Volatile private var current: Snapshot? = null
    fun snapshot(): Snapshot? = current
    fun update(packageName: String, category: String, text: String) {
        current = Snapshot(packageName, category, text, System.currentTimeMillis())
    }
    fun clear() { current = null }
}
