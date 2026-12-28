package com.example.dynamicglass

/**
 * Platform-independent event contract for the Live Activity state pipeline.
 *
 * Accessibility event timestamps use the uptime clock. receivedAtElapsedMs uses
 * elapsedRealtime and is reserved for expiry/lifecycle calculations.
 */
internal enum class ActivityEventType {
    WINDOW_STATE,
    WINDOW_CONTENT,
    NOTIFICATION,
    ACTIVITY_TERMINAL,
    ACCESSIBILITY_CONNECTED,
    ACCESSIBILITY_DISCONNECTED,
    ALLOWLIST_REVOKED,
    USER_DISMISS
}

internal enum class ActivityTimestampQuality {
    EVENT_TIME,
    RECEIVE_TIME_FALLBACK
}

internal enum class ForegroundConfidence {
    MEDIUM,
    HIGH
}

internal enum class ActivityLifecycleStatus {
    ACTIVE,
    COMPLETED
}

internal data class ActivityEvent(
    val type: ActivityEventType,
    val packageName: String? = null,
    val category: String? = null,
    val text: String? = null,
    /** AccessibilityEvent.eventTime; uptimeMillis time base. */
    val eventTimeUptimeMs: Long = 0L,
    /** Captured by the adapter with SystemClock.uptimeMillis(). */
    val receivedAtUptimeMs: Long,
    /** Captured by the adapter with SystemClock.elapsedRealtime(). */
    val receivedAtElapsedMs: Long,
    val windowId: Int? = null,
    val rootPackageName: String? = null,
    /** Set only when a trusted parser/source explicitly identifies completion. */
    val terminalSignal: Boolean = false
)

internal data class ForegroundContext(
    val packageName: String,
    val windowId: Int?,
    val observedAtUptimeMs: Long,
    val receivedAtUptimeMs: Long,
    val confidence: ForegroundConfidence
)

internal data class ActivityState(
    val packageName: String,
    val category: String,
    val text: String,
    val status: ActivityLifecycleStatus,
    val lastEventUptimeMs: Long,
    val lastEventReceivedAtUptimeMs: Long,
    val lastSeenElapsedMs: Long,
    val completedAtElapsedMs: Long? = null,
    val timestampQuality: ActivityTimestampQuality = ActivityTimestampQuality.EVENT_TIME,
    /** Stable package-scoped key; a provider session/order ID is not assumed. */
    val activityId: String = packageName
)

/** Reducer output. Activity lifecycle and foreground-app context are independent. */
internal data class ActivityReducerState(
    val activity: ActivityState? = null,
    val foregroundContext: ForegroundContext? = null,
    val accessibilityConnected: Boolean = false
)
