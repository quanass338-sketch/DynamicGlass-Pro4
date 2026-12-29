package com.example.dynamicglass

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaRefreshGateTest {

    @Test
    fun latestRefreshIsCurrent() {
        val gate = MediaRefreshGate()

        val token = gate.beginRefresh()

        assertTrue(gate.isCurrent(token))
    }

    @Test
    fun newerRefreshInvalidatesEarlierResult() {
        val gate = MediaRefreshGate()
        val earlier = gate.beginRefresh()
        val later = gate.beginRefresh()

        assertFalse(gate.isCurrent(earlier))
        assertTrue(gate.isCurrent(later))
    }

    @Test
    fun eachRefreshReceivesANewRevision() {
        val gate = MediaRefreshGate()

        val first = gate.beginRefresh()
        val second = gate.beginRefresh()
        val third = gate.beginRefresh()

        assertTrue(first < second)
        assertTrue(second < third)
        assertTrue(gate.isCurrent(third))
    }

    @Test
    fun invalidationRejectsAnInFlightResult() {
        val gate = MediaRefreshGate()
        val inFlight = gate.beginRefresh()

        gate.invalidate()

        assertFalse(gate.isCurrent(inFlight))
    }

    @Test
    fun refreshAfterInvalidationCanPublish() {
        val gate = MediaRefreshGate()
        val beforeDisconnect = gate.beginRefresh()

        gate.invalidate()
        val afterReconnect = gate.beginRefresh()

        assertFalse(gate.isCurrent(beforeDisconnect))
        assertTrue(gate.isCurrent(afterReconnect))
    }
}
