package com.example.dynamicglass

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertNotNull
import org.junit.Test

class ActivityEventAdapterTest {
    @Test
    fun windowContentRequiresMatchingRootPackage() {
        val event = ActivityEventAdapter.adapt(
            kind = ActivityEventAdapter.Kind.WINDOW_CONTENT,
            packageName = "com.example.delivery",
            category = "外卖",
            safeText = "配送中",
            eventTimeUptimeMs = 100L,
            receivedAtUptimeMs = 110L,
            receivedAtElapsedMs = 1_000L,
            windowId = 4,
            rootPackageName = "com.other.app"
        )
        assertNull(event)
    }

    @Test
    fun notificationDoesNotCarryForegroundRoot() {
        val event = ActivityEventAdapter.adapt(
            kind = ActivityEventAdapter.Kind.NOTIFICATION,
            packageName = "com.example.delivery",
            category = "外卖",
            safeText = "骑手配送中",
            eventTimeUptimeMs = 100L,
            receivedAtUptimeMs = 110L,
            receivedAtElapsedMs = 1_000L,
            windowId = 4,
            rootPackageName = "com.example.delivery"
        )
        assertNotNull(event)
        assertEquals(ActivityEventType.NOTIFICATION, event?.type)
        assertNull(event?.rootPackageName)
    }

    @Test
    fun windowStateCanUpdateForegroundWithoutActivityText() {
        val event = ActivityEventAdapter.adapt(
            kind = ActivityEventAdapter.Kind.WINDOW_STATE,
            packageName = "com.example.maps",
            category = null,
            safeText = null,
            eventTimeUptimeMs = 100L,
            receivedAtUptimeMs = 110L,
            receivedAtElapsedMs = 1_000L,
            windowId = 4,
            rootPackageName = "com.example.maps"
        )
        assertEquals(ActivityEventType.WINDOW_STATE, event?.type)
        assertNull(event?.text)
    }

    @Test
    fun blankPackageIsRejectedAndTextIsBounded() {
        val missing = ActivityEventAdapter.adapt(
            kind = ActivityEventAdapter.Kind.NOTIFICATION,
            packageName = " ",
            category = "外卖",
            safeText = "内容",
            eventTimeUptimeMs = 100L,
            receivedAtUptimeMs = 110L,
            receivedAtElapsedMs = 1_000L,
            windowId = null,
            rootPackageName = null
        )
        assertNull(missing)

        val event = ActivityEventAdapter.adapt(
            kind = ActivityEventAdapter.Kind.NOTIFICATION,
            packageName = "com.example.delivery",
            category = "外卖",
            safeText = "a".repeat(400),
            eventTimeUptimeMs = 100L,
            receivedAtUptimeMs = 110L,
            receivedAtElapsedMs = 1_000L,
            windowId = null,
            rootPackageName = null
        )
        assertEquals(320, event?.text?.length)
    }
}
