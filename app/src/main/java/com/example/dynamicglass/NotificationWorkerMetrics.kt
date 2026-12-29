package com.example.dynamicglass

import java.util.EnumMap

internal enum class NotificationWorkerTaskType(val label: String) {
    NOTIFICATION_POSTED("posted"),
    NOTIFICATION_REMOVED("removed"),
    ACTIVE_SNAPSHOT("snapshot"),
    MEDIA_REFRESH("media")
}

internal data class NotificationWorkerTaskStats(
    val type: NotificationWorkerTaskType,
    val count: Long,
    val totalQueueWaitMs: Long,
    val maxQueueWaitMs: Long,
    val totalExecutionMs: Long,
    val maxExecutionMs: Long
) {
    val averageQueueWaitMs: Long
        get() = if (count == 0L) 0L else totalQueueWaitMs / count

    val averageExecutionMs: Long
        get() = if (count == 0L) 0L else totalExecutionMs / count
}

/**
 * Small, in-memory timing aggregates for the single notification worker.
 * No notification content or application identifiers are retained.
 */
internal class NotificationWorkerMetrics {
    private data class MutableStats(
        var count: Long = 0L,
        var totalQueueWaitMs: Long = 0L,
        var maxQueueWaitMs: Long = 0L,
        var totalExecutionMs: Long = 0L,
        var maxExecutionMs: Long = 0L
    )

    private val stats = EnumMap<NotificationWorkerTaskType, MutableStats>(
        NotificationWorkerTaskType::class.java
    )
    private var windowStartedAtMs: Long? = null

    @Synchronized
    fun record(
        type: NotificationWorkerTaskType,
        enqueuedAtNanos: Long,
        startedAtNanos: Long,
        finishedAtNanos: Long,
        nowElapsedMs: Long
    ) {
        val queueWaitMs = ((startedAtNanos - enqueuedAtNanos).coerceAtLeast(0L)) / NANOS_PER_MILLI
        val executionMs = ((finishedAtNanos - startedAtNanos).coerceAtLeast(0L)) / NANOS_PER_MILLI
        val aggregate = stats.getOrPut(type) { MutableStats() }
        aggregate.count++
        aggregate.totalQueueWaitMs += queueWaitMs
        aggregate.maxQueueWaitMs = maxOf(aggregate.maxQueueWaitMs, queueWaitMs)
        aggregate.totalExecutionMs += executionMs
        aggregate.maxExecutionMs = maxOf(aggregate.maxExecutionMs, executionMs)
        if (windowStartedAtMs == null) windowStartedAtMs = nowElapsedMs
    }

    /** Returns and resets the current window only after its minimum duration. */
    @Synchronized
    fun snapshotIfWindowElapsed(
        nowElapsedMs: Long,
        intervalMs: Long
    ): List<NotificationWorkerTaskStats>? {
        require(intervalMs > 0L) { "intervalMs must be positive" }
        val startedAt = windowStartedAtMs ?: return null
        if (nowElapsedMs - startedAt < intervalMs) return null

        val snapshot = stats.map { (type, aggregate) ->
            NotificationWorkerTaskStats(
                type = type,
                count = aggregate.count,
                totalQueueWaitMs = aggregate.totalQueueWaitMs,
                maxQueueWaitMs = aggregate.maxQueueWaitMs,
                totalExecutionMs = aggregate.totalExecutionMs,
                maxExecutionMs = aggregate.maxExecutionMs
            )
        }
        stats.clear()
        windowStartedAtMs = nowElapsedMs
        return snapshot
    }

    private companion object {
        const val NANOS_PER_MILLI = 1_000_000L
    }
}
