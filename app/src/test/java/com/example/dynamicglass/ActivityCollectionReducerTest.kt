package com.example.dynamicglass

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class ActivityCollectionReducerTest {
    private fun event(
        packageName: String,
        text: String,
        time: Long,
        elapsed: Long = time * 10
    ) = ActivityEvent(
        type = ActivityEventType.NOTIFICATION,
        packageName = packageName,
        category = if (packageName.endsWith("delivery")) "外卖" else "打车",
        text = text,
        eventTimeUptimeMs = time,
        receivedAtUptimeMs = time + 1,
        receivedAtElapsedMs = elapsed
    )

    @Test
    fun differentProvidersCanKeepConcurrentActivities() {
        val first = ActivityCollectionReducer.reduce(
            ActivityCollectionState(), event("com.example.delivery", "骑手配送中", 100)
        )
        val both = ActivityCollectionReducer.reduce(
            first, event("com.example.ride", "司机接驾中", 200)
        )
        assertEquals(setOf("com.example.delivery", "com.example.ride"), both.activities.keys)
        assertEquals("骑手配送中", both.activities["com.example.delivery"]?.text)
        assertEquals("司机接驾中", both.activities["com.example.ride"]?.text)
    }

    @Test
    fun updateFromOneProviderDoesNotOverwriteAnotherProvider() {
        val first = ActivityCollectionReducer.reduce(
            ActivityCollectionState(), event("com.example.delivery", "骑手配送中", 100)
        )
        val second = ActivityCollectionReducer.reduce(
            first, event("com.example.ride", "司机接驾中", 200)
        )
        val updated = ActivityCollectionReducer.reduce(
            second, event("com.example.delivery", "即将送达", 300)
        )
        assertEquals(2, updated.activities.size)
        assertEquals("即将送达", updated.activities["com.example.delivery"]?.text)
        assertEquals("司机接驾中", updated.activities["com.example.ride"]?.text)
    }

    @Test
    fun sameProviderUsesPackageScopedIdentityInsteadOfInventedOrderIds() {
        val first = ActivityCollectionReducer.reduce(
            ActivityCollectionState(), event("com.example.delivery", "订单A配送中", 100)
        )
        val second = ActivityCollectionReducer.reduce(
            first, event("com.example.delivery", "订单B已接单", 200)
        )
        assertEquals(1, second.activities.size)
        assertEquals("订单B已接单", second.activities["com.example.delivery"]?.text)
    }

    @Test
    fun dismissingOneProviderPreservesOtherActivities() {
        val first = ActivityCollectionReducer.reduce(
            ActivityCollectionState(), event("com.example.delivery", "配送中", 100)
        )
        val second = ActivityCollectionReducer.reduce(
            first, event("com.example.ride", "接驾中", 200)
        )
        val dismissed = ActivityCollectionReducer.reduce(
            second,
            ActivityEvent(
                type = ActivityEventType.USER_DISMISS,
                packageName = "com.example.delivery",
                receivedAtUptimeMs = 301,
                receivedAtElapsedMs = 3_000
            )
        )
        assertEquals(setOf("com.example.ride"), dismissed.activities.keys)
    }

    @Test
    fun globalDismissClearsAllActivities() {
        val first = ActivityCollectionReducer.reduce(
            ActivityCollectionState(), event("com.example.delivery", "配送中", 100)
        )
        val second = ActivityCollectionReducer.reduce(
            first, event("com.example.ride", "接驾中", 200)
        )
        val cleared = ActivityCollectionReducer.reduce(
            second,
            ActivityEvent(
                type = ActivityEventType.USER_DISMISS,
                receivedAtUptimeMs = 301,
                receivedAtElapsedMs = 3_000
            )
        )
        assertTrue(cleared.activities.isEmpty())
    }

    @Test
    fun ttlPrunesExpiredActivitiesIndependently() {
        val first = ActivityCollectionReducer.reduce(
            ActivityCollectionState(), event("com.example.delivery", "配送中", 100, 1_000)
        )
        val second = ActivityCollectionReducer.reduce(
            first, event("com.example.ride", "接驾中", 200, 20_000)
        )
        val pruned = ActivityCollectionReducer.pruneExpired(second, 46_000)
        assertNull(pruned.activities["com.example.delivery"])
        assertTrue(pruned.activities.containsKey("com.example.ride"))
    }

    @Test
    fun disconnectPreservesAllActivitiesAndForegroundContext() {
        val first = ActivityCollectionReducer.reduce(
            ActivityCollectionState(), event("com.example.delivery", "配送中", 100)
        )
        val withContext = first.copy(
            foregroundContext = ForegroundContext(
                "com.example.ride", 1, 150, 160, ForegroundConfidence.HIGH
            ),
            accessibilityConnected = true
        )
        val disconnected = ActivityCollectionReducer.reduce(
            withContext,
            ActivityEvent(
                type = ActivityEventType.ACCESSIBILITY_DISCONNECTED,
                receivedAtUptimeMs = 170,
                receivedAtElapsedMs = 1_700
            )
        )
        assertEquals(withContext.activities, disconnected.activities)
        assertEquals(withContext.foregroundContext, disconnected.foregroundContext)
        assertFalse(disconnected.accessibilityConnected)
    }
}
