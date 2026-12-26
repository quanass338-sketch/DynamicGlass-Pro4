package com.example.dynamicglass

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaDispatchGateTest {

    @Test
    fun newestIssuedCommandRemainsCurrent() {
        val gate = MediaDispatchGate()

        val token = gate.issue()

        assertTrue(gate.isCurrent(token))
    }

    @Test
    fun newerCommandInvalidatesOlderQueuedCommand() {
        val gate = MediaDispatchGate()
        val older = gate.issue()
        val newer = gate.issue()

        assertFalse(gate.isCurrent(older))
        assertTrue(gate.isCurrent(newer))
    }

    @Test
    fun everyCommandReceivesIncreasingRevision() {
        val gate = MediaDispatchGate()

        val first = gate.issue()
        val second = gate.issue()
        val third = gate.issue()

        assertTrue(first < second)
        assertTrue(second < third)
        assertTrue(gate.isCurrent(third))
    }
}
