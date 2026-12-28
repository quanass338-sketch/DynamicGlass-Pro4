package com.example.dynamicglass

/**
 * Deterministic reducer for observed Live Activity and foreground-context events.
 *
 * This class deliberately has no Android dependencies. The Android service is
 * responsible for allowlist checks, collecting safe text, and supplying both clocks.
 */
internal object ActivityStateReducer {
    const val DEFAULT_ACTIVE_TTL_MS = 45_000L
    const val DEFAULT_COMPLETED_RETENTION_MS = 5_000L
    private const val MAX_FUTURE_EVENT_SKEW_MS = 1_000L

    fun reduce(
        state: ActivityReducerState,
        event: ActivityEvent
    ): ActivityReducerState {
        when (event.type) {
            ActivityEventType.ACCESSIBILITY_CONNECTED ->
                return state.copy(accessibilityConnected = true)

            ActivityEventType.ACCESSIBILITY_DISCONNECTED ->
                return state.copy(accessibilityConnected = false)

            ActivityEventType.ALLOWLIST_REVOKED -> {
                val revokedPackage = event.packageName?.takeIf(String::isNotBlank)
                    ?: return state
                return state.copy(
                    activity = state.activity?.takeUnless { it.packageName == revokedPackage },
                    foregroundContext = state.foregroundContext
                        ?.takeUnless { it.packageName == revokedPackage }
                )
            }

            ActivityEventType.USER_DISMISS -> {
                val targetPackage = event.packageName?.takeIf(String::isNotBlank)
                return state.copy(
                    activity = if (targetPackage == null ||
                        state.activity?.packageName == targetPackage
                    ) null else state.activity
                )
            }

            ActivityEventType.WINDOW_STATE -> return reduceWindowState(state, event)
            ActivityEventType.WINDOW_CONTENT,
            ActivityEventType.NOTIFICATION,
            ActivityEventType.ACTIVITY_TERMINAL -> return reduceActivity(state, event)
        }
    }

    private fun reduceWindowState(
        state: ActivityReducerState,
        event: ActivityEvent
    ): ActivityReducerState {
        val packageName = event.packageName?.takeIf(String::isNotBlank) ?: return state
        if (event.rootPackageName != null && event.rootPackageName != packageName) return state

        val eventTime = normalizedEventTime(event)
        val old = state.foregroundContext
        if (old != null && isOlder(
                eventTime,
                event.receivedAtUptimeMs,
                old.observedAtUptimeMs,
                old.receivedAtUptimeMs
            )
        ) return state

        val confidence = if (event.rootPackageName == packageName) {
            ForegroundConfidence.HIGH
        } else {
            ForegroundConfidence.MEDIUM
        }
        val next = ForegroundContext(
            packageName = packageName,
            windowId = event.windowId,
            observedAtUptimeMs = eventTime,
            receivedAtUptimeMs = event.receivedAtUptimeMs,
            confidence = confidence
        )
        return if (next == old) state else state.copy(foregroundContext = next)
    }

    private fun reduceActivity(
        state: ActivityReducerState,
        event: ActivityEvent
    ): ActivityReducerState {
        val packageName = event.packageName?.takeIf(String::isNotBlank) ?: return state

        // Window text is trusted only when the active root belongs to the event package.
        if (event.type == ActivityEventType.WINDOW_CONTENT &&
            event.rootPackageName != packageName
        ) return state
        if (event.rootPackageName != null && event.rootPackageName != packageName) return state

        val eventTime = normalizedEventTime(event)
        val old = state.activity
        if (old != null && isOlder(
                eventTime,
                event.receivedAtUptimeMs,
                old.lastEventUptimeMs,
                old.lastEventReceivedAtUptimeMs
            )
        ) return state

        val terminal = event.type == ActivityEventType.ACTIVITY_TERMINAL || event.terminalSignal
        if (terminal) {
            if (old == null || old.packageName != packageName) return state
            val completed = old.copy(
                text = event.text?.trim()?.takeIf(String::isNotEmpty) ?: old.text,
                status = ActivityLifecycleStatus.COMPLETED,
                lastEventUptimeMs = eventTime,
                lastEventReceivedAtUptimeMs = event.receivedAtUptimeMs,
                lastSeenElapsedMs = event.receivedAtElapsedMs,
                completedAtElapsedMs = event.receivedAtElapsedMs,
                timestampQuality = timestampQuality(event)
            )
            return if (completed == old) state else state.copy(activity = completed)
        }

        // Empty/unknown observations are not evidence that an order or trip ended.
        val text = event.text?.trim()?.take(320)?.takeIf(String::isNotEmpty) ?: return state
        val category = event.category?.trim()?.takeIf(String::isNotEmpty)
            ?: old?.takeIf { it.packageName == packageName }?.category
            ?: return state

        // A repeated source event must not refresh the activity TTL merely because
        // the adapter observed the duplicate later on the elapsed-realtime clock.
        if (old != null &&
            old.packageName == packageName &&
            old.category == category &&
            old.text == text &&
            old.status == ActivityLifecycleStatus.ACTIVE &&
            old.lastEventUptimeMs == eventTime
        ) return state

        val next = ActivityState(
            packageName = packageName,
            category = category,
            text = text,
            status = ActivityLifecycleStatus.ACTIVE,
            lastEventUptimeMs = eventTime,
            lastEventReceivedAtUptimeMs = event.receivedAtUptimeMs,
            lastSeenElapsedMs = event.receivedAtElapsedMs,
            completedAtElapsedMs = null,
            timestampQuality = timestampQuality(event)
        )
        // Exact duplicate delivery is idempotent; do not extend its TTL repeatedly.
        if (old == next) return state
        return state.copy(activity = next)
    }

    /**
     * Remove stale activity data using elapsedRealtime, which includes deep sleep.
     * Foreground context is intentionally retained; it has its own event ordering.
     */
    fun pruneExpired(
        state: ActivityReducerState,
        nowElapsedMs: Long,
        activeTtlMs: Long = DEFAULT_ACTIVE_TTL_MS,
        completedRetentionMs: Long = DEFAULT_COMPLETED_RETENTION_MS
    ): ActivityReducerState {
        val activity = state.activity ?: return state
        val age = nowElapsedMs - when (activity.status) {
            ActivityLifecycleStatus.ACTIVE -> activity.lastSeenElapsedMs
            ActivityLifecycleStatus.COMPLETED -> activity.completedAtElapsedMs
                ?: activity.lastSeenElapsedMs
        }
        if (age < 0L) return state
        val ttl = when (activity.status) {
            ActivityLifecycleStatus.ACTIVE -> activeTtlMs
            ActivityLifecycleStatus.COMPLETED -> completedRetentionMs
        }
        return if (age >= ttl) state.copy(activity = null) else state
    }

    private fun normalizedEventTime(event: ActivityEvent): Long {
        val eventTime = event.eventTimeUptimeMs
        val receivedAt = event.receivedAtUptimeMs
        return if (eventTime <= 0L || receivedAt < 0L ||
            (eventTime > receivedAt && eventTime - receivedAt > MAX_FUTURE_EVENT_SKEW_MS)
        ) receivedAt else eventTime
    }

    private fun timestampQuality(event: ActivityEvent): ActivityTimestampQuality {
        val eventTime = event.eventTimeUptimeMs
        val receivedAt = event.receivedAtUptimeMs
        return if (eventTime <= 0L || receivedAt < 0L ||
            (eventTime > receivedAt && eventTime - receivedAt > MAX_FUTURE_EVENT_SKEW_MS)
        ) ActivityTimestampQuality.RECEIVE_TIME_FALLBACK
        else ActivityTimestampQuality.EVENT_TIME
    }

    private fun isOlder(
        eventTime: Long,
        receivedAt: Long,
        previousEventTime: Long,
        previousReceivedAt: Long
    ): Boolean = eventTime < previousEventTime ||
        (eventTime == previousEventTime && receivedAt < previousReceivedAt)
}
