package com.example.dynamicglass

/**
 * Tracks whether an active-notification snapshot is still safe to apply.
 *
 * Callers must serialize access to this class. NotificationAccessService does so with
 * lifecycleLock, keeping lifecycle state and notification revisions in one critical section.
 */
internal class NotificationSnapshotGate {
    internal data class Token(
        val lifecycleGeneration: Long,
        val notificationRevision: Long
    )

    private var notificationRevision = 0L

    fun onNotificationPosted() {
        notificationRevision++
    }

    fun onNotificationRemoved() {
        notificationRevision++
    }

    fun beginSnapshot(lifecycleGeneration: Long): Token = Token(
        lifecycleGeneration = lifecycleGeneration,
        notificationRevision = notificationRevision
    )

    fun canApply(
        token: Token,
        currentLifecycleGeneration: Long,
        listenerConnected: Boolean
    ): Boolean {
        return listenerConnected &&
            token.lifecycleGeneration == currentLifecycleGeneration &&
            token.notificationRevision == notificationRevision
    }
}
