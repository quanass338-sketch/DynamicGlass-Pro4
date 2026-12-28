package com.example.dynamicglass

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveActivityQueuePolicyTest {
    private fun item(pkg: String, category: String, updated: Long = 1L) =
        LiveActivityStore.Snapshot(pkg, category, "text", "$category 标题", "详情", "进行中", updated)

    @Test
    fun retainsLowerPriorityActivitiesInsteadOfDroppingThem() {
        val queue = LiveActivityQueuePolicy()
        queue.upsert(item("music", "音乐"), 20_000L, false, 1L)
        queue.upsert(item("food", "外卖"), 20_000L, false, 2L)
        queue.upsert(item("ride", "打车"), 20_000L, false, 3L)
        queue.upsert(item("maps", "导航"), 20_000L, false, 4L)

        assertEquals(listOf("导航", "打车", "外卖", "音乐"), queue.snapshots(5L).map { it.category })
    }

    @Test
    fun updatesOnlyMatchingPackageAndCategory() {
        val queue = LiveActivityQueuePolicy()
        queue.upsert(item("music-a", "音乐"), 20_000L, false, 1L)
        queue.upsert(item("music-b", "音乐", 2L), 20_000L, false, 2L)
        queue.upsert(item("music-a", "音乐", 3L), 20_000L, false, 3L)

        assertEquals(2, queue.snapshots(4L).size)
        assertEquals(3L, queue.snapshots(4L).first { it.packageName == "music-a" }.updatedAt)
    }

    @Test
    fun terminalActivityIgnoresStaleProgressUntilExpiry() {
        val queue = LiveActivityQueuePolicy()
        queue.upsert(item("food", "外卖"), 3_500L, true, 1L)
        assertFalse(queue.upsert(item("food", "外卖", 2L), 20_002L, false, 2L))
        assertEquals(1, queue.snapshots(3_000L).size)
        assertTrue(queue.snapshots(3_501L).isEmpty())
    }

    @Test
    fun removesOnlyExpiredEntriesAndReportsNextExpiry() {
        val queue = LiveActivityQueuePolicy()
        queue.upsert(item("food", "外卖"), 100L, false, 1L)
        queue.upsert(item("maps", "导航"), 200L, false, 2L)

        assertEquals(100L, queue.nextExpiryAt())
        assertTrue(queue.removeExpired(101L))
        assertEquals(listOf("导航"), queue.snapshots(101L).map { it.category })
        assertEquals(200L, queue.nextExpiryAt())
    }

    @Test
    fun queueIsBoundedAndEvictsLowestPriorityOldestEntry() {
        val queue = LiveActivityQueuePolicy(2)
        queue.upsert(item("music", "音乐", 1L), 20_000L, false, 1L)
        queue.upsert(item("food", "外卖", 2L), 20_000L, false, 2L)
        queue.upsert(item("maps", "导航", 3L), 20_000L, false, 3L)

        assertEquals(listOf("导航", "外卖"), queue.snapshots(4L).map { it.category })
    }

    @Test
    fun packageRemovalAndClearRemoveOnlyCachedEntries() {
        val queue = LiveActivityQueuePolicy()
        queue.upsert(item("music", "音乐"), 20_000L, false, 1L)
        queue.upsert(item("food", "外卖"), 20_000L, false, 2L)
        assertTrue(queue.removePackage("music"))
        assertEquals(listOf("外卖"), queue.snapshots(3L).map { it.category })
        assertTrue(queue.clear())
        assertFalse(queue.clear())
        assertNull(queue.nextExpiryAt())
    }
}
