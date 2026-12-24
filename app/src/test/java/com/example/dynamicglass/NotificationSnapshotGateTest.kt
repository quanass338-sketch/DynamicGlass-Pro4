package com.example.dynamicglass

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NotificationSnapshotGateTest {

    @Test
    fun snapshotIsAcceptedWhenNoLiveEventArrives() {
        val gate = NotificationSnapshotGate()
        val token = gate.beginSnapshot(lifecycleGeneration = 4L)

        assertTrue(gate.canApply(token, currentLifecycleGeneration = 4L, listenerConnected = true))
    }

    @Test
    fun postedNotificationInvalidatesInFlightSnapshot() {
        val gate = NotificationSnapshotGate()
        val token = gate.beginSnapshot(lifecycleGeneration = 4L)

        gate.onNotificationPosted()

        assertFalse(gate.canApply(token, currentLifecycleGeneration = 4L, listenerConnected = true))
    }

    @Test
    fun removedNotificationInvalidatesInFlightSnapshot() {
        val gate = NotificationSnapshotGate()
        val token = gate.beginSnapshot(lifecycleGeneration = 4L)

        gate.onNotificationRemoved()

        assertFalse(gate.canApply(token, currentLifecycleGeneration = 4L, listenerConnected = true))
    }

    @Test
    fun snapshotFromPreviousListenerLifecycleIsRejected() {
        val gate = NotificationSnapshotGate()
        val token = gate.beginSnapshot(lifecycleGeneration = 4L)

        assertFalse(gate.canApply(token, currentLifecycleGeneration = 5L, listenerConnected = true))
    }

    @Test
    fun snapshotIsRejectedAfterListenerDisconnects() {
        val gate = NotificationSnapshotGate()
        val token = gate.beginSnapshot(lifecycleGeneration = 4L)

        assertFalse(gate.canApply(token, currentLifecycleGeneration = 4L, listenerConnected = false))
    }
}
