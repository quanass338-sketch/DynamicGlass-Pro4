package com.example.dynamicglass

import android.accessibilityservice.AccessibilityService
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import java.util.concurrent.CopyOnWriteArrayList

/** User-enabled fallback reader, restricted to the explicit app allowlist. */
class DynamicGlassAccessibilityService : AccessibilityService() {
    override fun onServiceConnected() {
        super.onServiceConnected()
        LiveActivityStore.dispatch(
            ActivityEventAdapter.lifecycle(
                ActivityEventType.ACCESSIBILITY_CONNECTED,
                SystemClock.uptimeMillis(),
                SystemClock.elapsedRealtime()
            )
        )
        // Re-publish a still-valid snapshot after Android reconnects the service.
        LiveActivityStore.refresh()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        event ?: return
        val packageName = event.packageName?.toString()?.takeIf(String::isNotBlank) ?: return
        val receivedUptime = SystemClock.uptimeMillis()
        val receivedElapsed = SystemClock.elapsedRealtime()

        val kind = when (event.eventType) {
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> ActivityEventAdapter.Kind.WINDOW_STATE
            AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED -> ActivityEventAdapter.Kind.WINDOW_CONTENT
            AccessibilityEvent.TYPE_NOTIFICATION_STATE_CHANGED -> ActivityEventAdapter.Kind.NOTIFICATION
            else -> return
        }

        val allowed = ActivityAppAllowlist.isAllowed(this, packageName)
        val category = if (allowed) {
            ActivityAppAllowlist.apps.firstOrNull { it.packageName == packageName }?.categoryLabel
        } else null

        var rootPackageName: String? = null
        val parts = LinkedHashSet<String>()
        when (kind) {
            ActivityEventAdapter.Kind.WINDOW_STATE -> {
                // Only identify the active root; do not harvest its text on a window switch.
                val root = runCatching { rootInActiveWindow }.getOrNull()
                if (root != null) {
                    try { rootPackageName = root.packageName?.toString() }
                    finally { root.recycle() }
                }
            }
            ActivityEventAdapter.Kind.WINDOW_CONTENT -> {
                val root = runCatching { rootInActiveWindow }.getOrNull()
                if (root != null) {
                    try {
                        rootPackageName = root.packageName?.toString()
                        if (allowed && rootPackageName == packageName) {
                            collectVisibleLabels(root, parts, 0)
                        }
                    } finally { root.recycle() }
                }
            }
            ActivityEventAdapter.Kind.NOTIFICATION -> {
                if (allowed) {
                    event.text.forEach { value ->
                        value?.toString()?.trim()?.takeIf(String::isNotEmpty)?.let(parts::add)
                    }
                }
            }
        }

        // Even non-allowlisted window switches update foreground context, but
        // never contribute text to an activity. Notifications never alter it.
        val safeText = if (allowed && kind != ActivityEventAdapter.Kind.WINDOW_STATE) {
            parts.joinToString(" · ").take(320).takeIf(String::isNotBlank)
        } else null

        val adapted = ActivityEventAdapter.adapt(
            kind = kind,
            packageName = packageName,
            category = category,
            safeText = safeText,
            eventTimeUptimeMs = event.eventTime,
            receivedAtUptimeMs = receivedUptime,
            receivedAtElapsedMs = receivedElapsed,
            windowId = event.windowId,
            rootPackageName = rootPackageName
        ) ?: return

        // An allowlist app's empty/unknown observation is not proof that the
        // order or trip ended; the reducer deliberately ignores empty text.
        if (kind == ActivityEventAdapter.Kind.NOTIFICATION && !allowed) return
        LiveActivityStore.dispatch(adapted)
    }

    private fun collectVisibleLabels(
        node: AccessibilityNodeInfo,
        output: MutableSet<String>,
        depth: Int
    ) {
        if (depth > 8 || output.size >= 24 || node.isPassword || node.isEditable) return
        if (node.className?.toString()?.contains("EditText", ignoreCase = true) == true) return
        node.text?.toString()?.trim()?.takeIf(String::isNotEmpty)?.let(output::add)
        node.contentDescription?.toString()?.trim()?.takeIf(String::isNotEmpty)?.let(output::add)
        for (index in 0 until minOf(node.childCount, 20)) {
            val child = node.getChild(index) ?: continue
            try { collectVisibleLabels(child, output, depth + 1) }
            finally { child.recycle() }
            if (output.size >= 24) break
        }
    }

    override fun onInterrupt() {
        LiveActivityStore.dispatch(
            ActivityEventAdapter.lifecycle(
                ActivityEventType.ACCESSIBILITY_DISCONNECTED,
                SystemClock.uptimeMillis(),
                SystemClock.elapsedRealtime()
            )
        )
    }

    override fun onDestroy() {
        LiveActivityStore.dispatch(
            ActivityEventAdapter.lifecycle(
                ActivityEventType.ACCESSIBILITY_DISCONNECTED,
                SystemClock.uptimeMillis(),
                SystemClock.elapsedRealtime()
            )
        )
        super.onDestroy()
    }
}

/** UI-facing compatibility facade; collection transitions are owned by ActivityCollectionReducer. */
object LiveActivityStore {
    data class Snapshot(
        val packageName: String,
        val category: String,
        val text: String,
        val updatedAt: Long,
        val isForegroundContext: Boolean = true,
        /** Stable provider identity; package-scoped because no reliable session ID is exposed. */
        val activityId: String = packageName,
        val isCompleted: Boolean = false
    )

    private val listeners = CopyOnWriteArrayList<() -> Unit>()
    private val expiryHandler = Handler(Looper.getMainLooper())
    private val expiryRunnable = Runnable { snapshots() }
    private val lock = Any()
    @Volatile private var collectionState = ActivityCollectionState()
    @Volatile private var current: Snapshot? = null
    @Volatile private var currentSnapshots: List<Snapshot> = emptyList()

    fun addListener(listener: () -> Unit) { listeners.addIfAbsent(listener) }
    fun removeListener(listener: () -> Unit) { listeners.remove(listener) }

    internal fun dispatch(event: ActivityEvent) {
        val changed: Boolean
        synchronized(lock) {
            val previous = collectionState
            collectionState = ActivityCollectionReducer.reduce(collectionState, event)
            changed = previous != collectionState
            if (changed) publishSnapshotsLocked()
            scheduleExpiryLocked()
        }
        if (changed) notifyListeners()
    }

    /** Revalidate all cached activities and redraw attached island views after reconnect. */
    fun refresh() {
        snapshots()
        notifyListeners()
    }

    /** All currently retained activities, foreground-context match first. */
    fun snapshots(): List<Snapshot> {
        val changed: Boolean
        val result: List<Snapshot>
        synchronized(lock) {
            val next = ActivityCollectionReducer.pruneExpired(
                collectionState, SystemClock.elapsedRealtime()
            )
            changed = next.activities != collectionState.activities
            if (changed) {
                collectionState = next
                publishSnapshotsLocked()
                scheduleExpiryLocked()
            }
            result = currentSnapshots
        }
        if (changed) notifyListeners()
        return result
    }

    /** Backward-compatible primary activity accessor. */
    fun snapshot(): Snapshot? = snapshots().firstOrNull()

    /** Compatibility entry point for any existing internal caller. */
    fun update(
        packageName: String,
        category: String,
        text: String,
        isForegroundContext: Boolean = true
    ) {
        val nowUptime = SystemClock.uptimeMillis()
        val nowElapsed = SystemClock.elapsedRealtime()
        dispatch(
            ActivityEvent(
                type = ActivityEventType.NOTIFICATION,
                packageName = packageName,
                category = category,
                text = text,
                eventTimeUptimeMs = nowUptime,
                receivedAtUptimeMs = nowUptime,
                receivedAtElapsedMs = nowElapsed
            )
        )
    }

    fun clear(packageName: String? = null) {
        dispatch(
            ActivityEventAdapter.lifecycle(
                ActivityEventType.USER_DISMISS,
                SystemClock.uptimeMillis(),
                SystemClock.elapsedRealtime(),
                packageName
            )
        )
    }

    fun clearIfPackageChanged(activePackageName: String) {
        val old = snapshot() ?: return
        if (old.packageName != activePackageName) {
            val nowUptime = SystemClock.uptimeMillis()
            dispatch(
                ActivityEventAdapter.adapt(
                    kind = ActivityEventAdapter.Kind.WINDOW_STATE,
                    packageName = activePackageName,
                    category = null,
                    safeText = null,
                    eventTimeUptimeMs = nowUptime,
                    receivedAtUptimeMs = nowUptime,
                    receivedAtElapsedMs = SystemClock.elapsedRealtime(),
                    windowId = null,
                    rootPackageName = null
                )!!
            )
        }
    }

    private fun scheduleExpiryLocked() {
        expiryHandler.removeCallbacks(expiryRunnable)
        val now = SystemClock.elapsedRealtime()
        val nextDelay = collectionState.activities.values.minOfOrNull { activity ->
            val lastSeen = when (activity.status) {
                ActivityLifecycleStatus.ACTIVE -> activity.lastSeenElapsedMs
                ActivityLifecycleStatus.COMPLETED -> activity.completedAtElapsedMs
                    ?: activity.lastSeenElapsedMs
            }
            val ttl = when (activity.status) {
                ActivityLifecycleStatus.ACTIVE -> ActivityStateReducer.DEFAULT_ACTIVE_TTL_MS
                ActivityLifecycleStatus.COMPLETED -> ActivityStateReducer.DEFAULT_COMPLETED_RETENTION_MS
            }
            (ttl - (now - lastSeen)).coerceAtLeast(1L)
        } ?: return
        expiryHandler.postDelayed(expiryRunnable, nextDelay)
    }

    private fun publishSnapshotsLocked() {
        val foregroundPackage = collectionState.foregroundContext?.packageName
        val nowWallClock = System.currentTimeMillis()
        val ordered = collectionState.activities.values.sortedWith(
            compareByDescending<ActivityState> { it.packageName == foregroundPackage }
                .thenByDescending { it.status == ActivityLifecycleStatus.ACTIVE }
                .thenByDescending { it.lastSeenElapsedMs }
        )
        currentSnapshots = ordered.map { activity ->
            Snapshot(
                packageName = activity.packageName,
                category = activity.category,
                text = activity.text,
                updatedAt = nowWallClock,
                isForegroundContext = activity.packageName == foregroundPackage,
                activityId = activity.activityId,
                isCompleted = activity.status == ActivityLifecycleStatus.COMPLETED
            )
        }
        current = currentSnapshots.firstOrNull()
    }

    private fun notifyListeners() {
        listeners.forEach { listener -> runCatching { listener() } }
    }
}
