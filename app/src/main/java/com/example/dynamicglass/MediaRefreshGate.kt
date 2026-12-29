package com.example.dynamicglass

/**
 * Ensures only the most recently requested media-session refresh may publish its result.
 *
 * Callers serialize access with NotificationAccessService.lifecycleLock.
 */
internal class MediaRefreshGate {
    private var revision = 0L

    fun beginRefresh(): Long {
        revision++
        return revision
    }

    /** Invalidates every in-flight result when the listener lifecycle ends. */
    fun invalidate() {
        revision++
    }

    fun isCurrent(token: Long): Boolean = token == revision
}
