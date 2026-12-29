package com.example.dynamicglass

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NotificationWorkerMetricsTest {

    @Test
    fun recordsQueueWaitAndExecutionDurationsSeparately() {
        val metrics = NotificationWorkerMetrics()

        metrics.record(
            type = NotificationWorkerTaskType.NOTIFICATION_POSTED,
            enqueuedAtNanos = 1_000_000L,
            startedAtNanos = 4_000_000L,
            finishedAtNanos = 10_000_000L,
            nowElapsedMs = 100L
        )
        metrics.record(
            type = NotificationWorkerTaskType.NOTIFICATION_POSTED,
            enqueuedAtNanos = 20_000_000L,
            startedAtNanos = 22_000_000L,
            finishedAtNanos = 27_000_000L,
            nowElapsedMs = 110L
        )

        assertNull(metrics.snapshotIfWindowElapsed(nowElapsedMs = 29_999L, intervalMs = 30_000L))
        val snapshot = metrics.snapshotIfWindowElapsed(nowElapsedMs = 30_100L, intervalMs = 30_000L)
        val posted = snapshot?.single()

        assertEquals(NotificationWorkerTaskType.NOTIFICATION_POSTED, posted?.type)
        assertEquals(2L, posted?.count)
        assertEquals(5L, posted?.averageQueueWaitMs)
        assertEquals(6L, posted?.maxQueueWaitMs)
        assertEquals(5L, posted?.averageExecutionMs)
        assertEquals(6L, posted?.maxExecutionMs)
    }

    @Test
    fun keepsTaskCategoriesIndependent() {
        val metrics = NotificationWorkerMetrics()
        metrics.record(NotificationWorkerTaskType.NOTIFICATION_REMOVED, 0L, 2_000_000L, 4_000_000L, 10L)
        metrics.record(NotificationWorkerTaskType.MEDIA_REFRESH, 0L, 5_000_000L, 9_000_000L, 11L)

        val snapshot = metrics.snapshotIfWindowElapsed(nowElapsedMs = 30_010L, intervalMs = 30_000L)

        assertEquals(2, snapshot?.size)
        assertTrue(snapshot.orEmpty().any { it.type == NotificationWorkerTaskType.NOTIFICATION_REMOVED })
        assertTrue(snapshot.orEmpty().any { it.type == NotificationWorkerTaskType.MEDIA_REFRESH })
    }

    @Test
    fun snapshotResetsThePreviousWindow() {
        val metrics = NotificationWorkerMetrics()
        metrics.record(NotificationWorkerTaskType.ACTIVE_SNAPSHOT, 0L, 1_000_000L, 2_000_000L, 5L)

        val first = metrics.snapshotIfWindowElapsed(nowElapsedMs = 30_005L, intervalMs = 30_000L)
        val second = metrics.snapshotIfWindowElapsed(nowElapsedMs = 60_005L, intervalMs = 30_000L)

        assertEquals(1L, first?.single()?.count)
        assertTrue(second.isNullOrEmpty())
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsNonPositiveWindowDuration() {
        NotificationWorkerMetrics().snapshotIfWindowElapsed(nowElapsedMs = 1L, intervalMs = 0L)
    }
}
