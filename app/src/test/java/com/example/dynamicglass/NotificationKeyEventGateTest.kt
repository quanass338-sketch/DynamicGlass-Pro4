package com.example.dynamicglass

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NotificationKeyEventGateTest {
    @Test
    fun newestUpdateSupersedesOlderInFlightUpdate() {
        val gate = NotificationKeyEventGate()
        val older = gate.begin("notice-key")
        val newer = gate.begin("notice-key")

        assertFalse(gate.isCurrent(older))
        assertTrue(gate.isCurrent(newer))
    }

    @Test
    fun removalInvalidatesInFlightPost() {
        val gate = NotificationKeyEventGate()
        val pending = gate.begin("notice-key")

        gate.invalidate("notice-key")

        assertFalse(gate.isCurrent(pending))
    }

    @Test
    fun differentNotificationKeysDoNotInvalidateEachOther() {
        val gate = NotificationKeyEventGate()
        val first = gate.begin("first")
        val second = gate.begin("second")

        assertTrue(gate.isCurrent(first))
        assertTrue(gate.isCurrent(second))
    }

    @Test
    fun finishingOlderTokenCannotClearNewerToken() {
        val gate = NotificationKeyEventGate()
        val older = gate.begin("notice-key")
        val newer = gate.begin("notice-key")

        gate.finish(older)

        assertTrue(gate.isCurrent(newer))
    }

    @Test
    fun finishedTokenIsNoLongerCurrent() {
        val gate = NotificationKeyEventGate()
        val token = gate.begin("notice-key")

        gate.finish(token)

        assertFalse(gate.isCurrent(token))
    }
}
