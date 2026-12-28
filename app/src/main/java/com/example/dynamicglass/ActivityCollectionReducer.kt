package com.example.dynamicglass

/**
 * Multi-activity collection reducer.
 *
 * The provider does not expose a dependable order/trip session identifier through
 * the current accessibility contract, so this first collection layer keeps at
 * most one activity per source package. It can retain activities from different
 * providers concurrently without inventing order IDs.
 */
internal data class ActivityCollectionState(
    val activities: Map<String, ActivityState> = emptyMap(),
    val foregroundContext: ForegroundContext? = null,
    val accessibilityConnected: Boolean = false
)

internal object ActivityCollectionReducer {
    fun reduce(
        state: ActivityCollectionState,
        event: ActivityEvent
    ): ActivityCollectionState {
        val packageName = event.packageName?.takeIf(String::isNotBlank)
        when (event.type) {
            ActivityEventType.USER_DISMISS -> {
                val remaining = if (packageName == null) emptyMap()
                    else state.activities - packageName
                return if (remaining == state.activities) state
                else state.copy(activities = remaining)
            }
            ActivityEventType.ALLOWLIST_REVOKED -> {
                if (packageName == null) return state
                val base = ActivityStateReducer.reduce(
                    ActivityReducerState(
                        activity = state.activities[packageName],
                        foregroundContext = state.foregroundContext,
                        accessibilityConnected = state.accessibilityConnected
                    ), event
                )
                return state.copy(
                    activities = if (base.activity == null) state.activities - packageName
                        else state.activities + (packageName to base.activity),
                    foregroundContext = base.foregroundContext,
                    accessibilityConnected = base.accessibilityConnected
                )
            }
            ActivityEventType.WINDOW_STATE,
            ActivityEventType.ACCESSIBILITY_CONNECTED,
            ActivityEventType.ACCESSIBILITY_DISCONNECTED -> {
                val base = ActivityStateReducer.reduce(
                    ActivityReducerState(
                        foregroundContext = state.foregroundContext,
                        accessibilityConnected = state.accessibilityConnected
                    ), event
                )
                return state.copy(
                    foregroundContext = base.foregroundContext,
                    accessibilityConnected = base.accessibilityConnected
                )
            }
            ActivityEventType.WINDOW_CONTENT,
            ActivityEventType.NOTIFICATION,
            ActivityEventType.ACTIVITY_TERMINAL -> {
                if (packageName == null) return state
                val base = ActivityStateReducer.reduce(
                    ActivityReducerState(
                        activity = state.activities[packageName],
                        foregroundContext = state.foregroundContext,
                        accessibilityConnected = state.accessibilityConnected
                    ), event
                )
                val updated = base.activity
                val nextActivities = when {
                    updated == null -> state.activities - packageName
                    else -> state.activities + (packageName to updated)
                }
                return if (nextActivities == state.activities) state
                else state.copy(activities = nextActivities)
            }
        }
    }

    fun pruneExpired(
        state: ActivityCollectionState,
        nowElapsedMs: Long
    ): ActivityCollectionState {
        if (state.activities.isEmpty()) return state
        val retained = state.activities.filterValues { activity ->
            ActivityStateReducer.pruneExpired(
                ActivityReducerState(activity = activity), nowElapsedMs
            ).activity != null
        }
        return if (retained.size == state.activities.size) state
        else state.copy(activities = retained)
    }
}
