package com.example.dynamicglass

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class ActivityStateReducerTest {
    private fun event(
        type: ActivityEventType,
        packageName: String? = "com.example.delivery",
        category: String? = "外卖",
        text: String? = "骑手配送中",
        eventTime: Long = 100L,
        receivedUptime: Long = 110L,
        receivedElapsed: Long = 1_000L,
        rootPackage: String? = packageName,
        windowId: Int? = 7,
        terminal: Boolean = false
    ) = ActivityEvent(
        type = type,
        packageName = packageName,
        category = category,
        text = text,
        eventTimeUptimeMs = eventTime,
        receivedAtUptimeMs = receivedUptime,
        receivedAtElapsedMs = receivedElapsed,
        rootPackageName = rootPackage,
        windowId = windowId,
        terminalSignal = terminal
    )

    private fun activeState(
        packageName: String = "com.example.delivery",
        text: String = "骑手配送中",
        eventTime: Long = 100L,
        receivedUptime: Long = 110L,
        receivedElapsed: Long = 1_000L
    ) = ActivityReducerState(
        activity = ActivityState(
            packageName = packageName,
            category = "外卖",
            text = text,
            status = ActivityLifecycleStatus.ACTIVE,
            lastEventUptimeMs = eventTime,
            lastEventReceivedAtUptimeMs = receivedUptime,
            lastSeenElapsedMs = receivedElapsed
        )
    )

    @Test
    fun windowStateUpdatesForegroundWithoutClearingActivity() {
        val initial = activeState()
        val result = ActivityStateReducer.reduce(
            initial,
            event(ActivityEventType.WINDOW_STATE, packageName = "com.example.maps",
                category = null, text = null, eventTime = 200L, receivedUptime = 210L)
        )

        assertEquals(initial.activity, result.activity)
        assertEquals("com.example.maps", result.foregroundContext?.packageName)
    }

    @Test
    fun matchingRootRaisesForegroundConfidence() {
        val result = ActivityStateReducer.reduce(
            ActivityReducerState(),
            event(ActivityEventType.WINDOW_STATE)
        )
        assertEquals(ForegroundConfidence.HIGH, result.foregroundContext?.confidence)
    }

    @Test
    fun mismatchedRootRejectsWindowState() {
        val initial = ActivityReducerState()
        val result = ActivityStateReducer.reduce(
            initial,
            event(ActivityEventType.WINDOW_STATE, rootPackage = "com.other.app")
        )
        assertSame(initial, result)
    }

    @Test
    fun notificationDoesNotChangeForegroundContext() {
        val foreground = ForegroundContext(
            "com.example.maps", 3, 80L, 90L, ForegroundConfidence.HIGH
        )
        val initial = activeState().copy(foregroundContext = foreground)
        val result = ActivityStateReducer.reduce(
            initial,
            event(ActivityEventType.NOTIFICATION, eventTime = 120L, receivedUptime = 130L,
                text = "订单正在配送")
        )

        assertEquals(foreground, result.foregroundContext)
        assertEquals("订单正在配送", result.activity?.text)
    }

    @Test
    fun windowContentDoesNotChangeForegroundContext() {
        val foreground = ForegroundContext(
            "com.example.maps", 3, 80L, 90L, ForegroundConfidence.HIGH
        )
        val initial = activeState().copy(foregroundContext = foreground)
        val result = ActivityStateReducer.reduce(
            initial,
            event(ActivityEventType.WINDOW_CONTENT, eventTime = 120L, receivedUptime = 130L,
                text = "骑手即将送达")
        )

        assertEquals(foreground, result.foregroundContext)
        assertEquals("骑手即将送达", result.activity?.text)
    }

    @Test
    fun mismatchedOrMissingRootRejectsWindowContent() {
        val initial = activeState()
        val mismatch = ActivityStateReducer.reduce(
            initial,
            event(ActivityEventType.WINDOW_CONTENT, eventTime = 120L,
                receivedUptime = 130L, rootPackage = "com.other.app")
        )
        val missing = ActivityStateReducer.reduce(
            initial,
            event(ActivityEventType.WINDOW_CONTENT, eventTime = 120L,
                receivedUptime = 130L, rootPackage = null)
        )
        assertSame(initial, mismatch)
        assertSame(initial, missing)
    }

    @Test
    fun emptyTextDoesNotClearActivity() {
        val initial = activeState()
        val result = ActivityStateReducer.reduce(
            initial,
            event(ActivityEventType.NOTIFICATION, text = "  ",
                eventTime = 120L, receivedUptime = 130L)
        )
        assertSame(initial, result)
    }

    @Test
    fun olderEventCannotOverwriteNewerActivity() {
        val initial = activeState(text = "最新状态", eventTime = 200L, receivedUptime = 210L)
        val result = ActivityStateReducer.reduce(
            initial,
            event(ActivityEventType.NOTIFICATION, text = "旧状态",
                eventTime = 150L, receivedUptime = 220L)
        )
        assertSame(initial, result)
    }

    @Test
    fun duplicateEventIsIdempotentAndDoesNotExtendTtl() {
        val initial = activeState()
        val result = ActivityStateReducer.reduce(
            initial,
            event(ActivityEventType.NOTIFICATION, eventTime = 100L,
                receivedUptime = 110L, receivedElapsed = 9_000L)
        )
        assertSame(initial, result)
    }

    @Test
    fun explicitTerminalSignalCompletesActivity() {
        val initial = activeState()
        val result = ActivityStateReducer.reduce(
            initial,
            event(ActivityEventType.ACTIVITY_TERMINAL, text = "已送达",
                eventTime = 120L, receivedUptime = 130L, receivedElapsed = 1_500L)
        )
        assertEquals(ActivityLifecycleStatus.COMPLETED, result.activity?.status)
        assertEquals(1_500L, result.activity?.completedAtElapsedMs)
    }

    @Test
    fun terminalSignalCannotBeOverwrittenByOlderContent() {
        val completed = ActivityStateReducer.reduce(
            activeState(),
            event(ActivityEventType.ACTIVITY_TERMINAL, text = "已送达",
                eventTime = 200L, receivedUptime = 210L, receivedElapsed = 1_500L)
        )
        val result = ActivityStateReducer.reduce(
            completed,
            event(ActivityEventType.WINDOW_CONTENT, text = "骑手配送中",
                eventTime = 150L, receivedUptime = 220L, receivedElapsed = 1_600L)
        )
        assertEquals(ActivityLifecycleStatus.COMPLETED, result.activity?.status)
        assertEquals("已送达", result.activity?.text)
    }

    @Test
    fun allowlistRevocationClearsOnlyMatchingPackageData() {
        val initial = activeState().copy(
            foregroundContext = ForegroundContext(
                "com.example.delivery", 7, 100L, 110L, ForegroundConfidence.HIGH
            )
        )
        val result = ActivityStateReducer.reduce(
            initial,
            event(ActivityEventType.ALLOWLIST_REVOKED, text = null)
        )
        assertNull(result.activity)
        assertNull(result.foregroundContext)
    }

    @Test
    fun accessibilityDisconnectPreservesActivityAndReconnectRestoresAvailability() {
        val initial = activeState().copy(accessibilityConnected = true)
        val disconnected = ActivityStateReducer.reduce(
            initial,
            event(ActivityEventType.ACCESSIBILITY_DISCONNECTED,
                packageName = null, category = null, text = null)
        )
        assertFalse(disconnected.accessibilityConnected)
        assertEquals(initial.activity, disconnected.activity)

        val reconnected = ActivityStateReducer.reduce(
            disconnected,
            event(ActivityEventType.ACCESSIBILITY_CONNECTED,
                packageName = null, category = null, text = null)
        )
        assertTrue(reconnected.accessibilityConnected)
        assertEquals(initial.activity, reconnected.activity)
    }

    @Test
    fun activeTtlUsesElapsedRealtimeAndPreservesForegroundContext() {
        val foreground = ForegroundContext(
            "com.example.maps", 3, 80L, 90L, ForegroundConfidence.HIGH
        )
        val initial = activeState().copy(foregroundContext = foreground)
        val beforeExpiry = ActivityStateReducer.pruneExpired(initial, 45_999L)
        val expired = ActivityStateReducer.pruneExpired(initial, 46_000L)

        assertEquals(initial.activity, beforeExpiry.activity)
        assertNull(expired.activity)
        assertEquals(foreground, expired.foregroundContext)
    }

    @Test
    fun completedActivityUsesShortRetentionWindow() {
        val completed = ActivityStateReducer.reduce(
            activeState(),
            event(ActivityEventType.ACTIVITY_TERMINAL, text = "已送达",
                eventTime = 120L, receivedUptime = 130L, receivedElapsed = 1_500L)
        )
        val beforeExpiry = ActivityStateReducer.pruneExpired(completed, 6_499L)
        val expired = ActivityStateReducer.pruneExpired(completed, 6_500L)

        assertEquals(ActivityLifecycleStatus.COMPLETED, beforeExpiry.activity?.status)
        assertNull(expired.activity)
    }

    @Test
    fun invalidOrFutureEventTimestampFallsBackToReceiveUptime() {
        val result = ActivityStateReducer.reduce(
            ActivityReducerState(),
            event(ActivityEventType.NOTIFICATION, eventTime = 0L, receivedUptime = 500L)
        )
        assertEquals(500L, result.activity?.lastEventUptimeMs)
        assertEquals(
            ActivityTimestampQuality.RECEIVE_TIME_FALLBACK,
            result.activity?.timestampQuality
        )
    }

    @Test
    fun newerContentAfterCompletionCanRepresentANewActivityUpdate() {
        val completed = ActivityStateReducer.reduce(
            activeState(),
            event(ActivityEventType.ACTIVITY_TERMINAL, text = "已送达",
                eventTime = 120L, receivedUptime = 130L, receivedElapsed = 1_500L)
        )
        val next = ActivityStateReducer.reduce(
            completed,
            event(ActivityEventType.NOTIFICATION, text = "新订单已接单",
                eventTime = 140L, receivedUptime = 150L, receivedElapsed = 1_700L)
        )
        assertEquals(ActivityLifecycleStatus.ACTIVE, next.activity?.status)
        assertEquals("新订单已接单", next.activity?.text)
        assertNull(next.activity?.completedAtElapsedMs)
    }
    @Test
    fun disconnectPreservesForegroundAndDuplicateDisconnectIsIdempotent() {
        val foreground = ForegroundContext(
            "com.example.maps", 3, 80L, 90L, ForegroundConfidence.HIGH
        )
        val initial = activeState().copy(
            foregroundContext = foreground,
            accessibilityConnected = true
        )
        val disconnected = ActivityStateReducer.reduce(
            initial,
            event(ActivityEventType.ACCESSIBILITY_DISCONNECTED,
                packageName = null, category = null, text = null)
        )
        val duplicate = ActivityStateReducer.reduce(
            disconnected,
            event(ActivityEventType.ACCESSIBILITY_DISCONNECTED,
                packageName = null, category = null, text = null,
                eventTime = 120L, receivedUptime = 130L)
        )
        assertFalse(disconnected.accessibilityConnected)
        assertEquals(initial.activity, disconnected.activity)
        assertEquals(foreground, disconnected.foregroundContext)
        assertEquals(disconnected, duplicate)
    }

    @Test
    fun terminalSignalFromDifferentPackageCannotCompleteCurrentActivity() {
        val initial = activeState()
        val result = ActivityStateReducer.reduce(
            initial,
            event(ActivityEventType.ACTIVITY_TERMINAL,
                packageName = "com.example.maps", category = null, text = "已到达",
                eventTime = 120L, receivedUptime = 130L, terminal = true)
        )
        assertEquals(initial, result)
    }

    @Test
    fun farFutureEventTimestampFallsBackToReceiveUptime() {
        val result = ActivityStateReducer.reduce(
            ActivityReducerState(),
            event(ActivityEventType.NOTIFICATION,
                eventTime = 5_000L, receivedUptime = 500L)
        )
        assertEquals(500L, result.activity?.lastEventUptimeMs)
        assertEquals(
            ActivityTimestampQuality.RECEIVE_TIME_FALLBACK,
            result.activity?.timestampQuality
        )
    }

    @Test
    fun staleForegroundWindowEventCannotReplaceNewerContext() {
        val newer = ForegroundContext(
            "com.example.maps", 9, 300L, 310L, ForegroundConfidence.HIGH
        )
        val initial = ActivityReducerState(foregroundContext = newer)
        val result = ActivityStateReducer.reduce(
            initial,
            event(ActivityEventType.WINDOW_STATE,
                packageName = "com.example.delivery", category = null, text = null,
                eventTime = 200L, receivedUptime = 320L)
        )
        assertSame(initial, result)
    }

}
