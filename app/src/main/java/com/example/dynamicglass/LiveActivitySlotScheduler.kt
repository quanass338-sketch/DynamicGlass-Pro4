package com.example.dynamicglass

/**
 * Assigns up to two provider activities to independent presentation slots.
 *
 * LiveActivityStore already orders snapshots by foreground match, lifecycle
 * status, and recency. Keep that ordering and never manufacture session IDs.
 * The current accessibility contract permits at most one activity per provider.
 */
internal data class LiveActivitySlots(
    val primary: LiveActivityStore.Snapshot? = null,
    val secondary: LiveActivityStore.Snapshot? = null
)

internal object LiveActivitySlotScheduler {
    const val MAX_VISIBLE_ACTIVITIES = 2

    fun resolve(snapshots: List<LiveActivityStore.Snapshot>): LiveActivitySlots {
        val distinct = snapshots
            .distinctBy { it.activityId }
            .take(MAX_VISIBLE_ACTIVITIES)
        return LiveActivitySlots(
            primary = distinct.getOrNull(0),
            secondary = distinct.getOrNull(1)
        )
    }
}

/** Keeps the expanded island tall enough for a second independent activity row. */
internal object LiveActivitySlotLayoutPolicy {
    const val SECONDARY_ACTIVITY_HEIGHT_DP = 154f

    fun expandedHeightDp(hasSecondaryActivity: Boolean, noticeDetailProgress: Float): Float =
        if (hasSecondaryActivity) SECONDARY_ACTIVITY_HEIGHT_DP
        else 82f + 42f * noticeDetailProgress.coerceIn(0f, 1f)
}


/** Stable per-slot animation keys. Payload/ETA refreshes do not restart transitions. */
internal data class LiveActivitySlotAnimationIdentity(
    val activity: String?,
    val stage: String?
)

internal object LiveActivitySlotTransitionPolicy {
    fun identity(snapshot: LiveActivityStore.Snapshot?): LiveActivitySlotAnimationIdentity {
        if (snapshot == null) return LiveActivitySlotAnimationIdentity(null, null)
        val presentation = LiveActivityFormatter.format(snapshot)
        return LiveActivitySlotAnimationIdentity(
            activity = "${snapshot.activityId}|${snapshot.packageName}|${snapshot.category}",
            stage = presentation?.let { "${snapshot.activityId}|${it.category}|${it.stage}" }
        )
    }

    /** A prior row needs an exit animation only when its slot identity or stage changes. */
    fun shouldAnimateExit(
        previous: LiveActivityStore.Snapshot?,
        next: LiveActivityStore.Snapshot?
    ): Boolean {
        if (previous == null) return false
        val previousIdentity = identity(previous)
        val nextIdentity = identity(next)
        return previousIdentity.activity != nextIdentity.activity ||
            previousIdentity.stage != nextIdentity.stage
    }
}
