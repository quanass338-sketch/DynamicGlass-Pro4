package com.example.dynamicglass

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class IslandAttachRetryPolicyTest {
    @Test
    fun returnsConfiguredDelaysInOrderThenStops() {
        val policy = IslandAttachRetryPolicy(longArrayOf(100L, 250L, 500L))

        assertEquals(100L, policy.nextDelayMs())
        assertEquals(250L, policy.nextDelayMs())
        assertEquals(500L, policy.nextDelayMs())
        assertNull(policy.nextDelayMs())
        assertNull(policy.nextDelayMs())
    }

    @Test
    fun resetStartsRetryScheduleAgain() {
        val policy = IslandAttachRetryPolicy(longArrayOf(300L, 900L))

        assertEquals(300L, policy.nextDelayMs())
        assertEquals(900L, policy.nextDelayMs())
        assertNull(policy.nextDelayMs())

        policy.reset()

        assertEquals(300L, policy.nextDelayMs())
    }

    @Test
    fun nonPositiveDelayIsNotScheduled() {
        val policy = IslandAttachRetryPolicy(longArrayOf(0L, -10L, 400L))

        assertNull(policy.nextDelayMs())
        assertNull(policy.nextDelayMs())
        assertEquals(400L, policy.nextDelayMs())
    }

    @Test
    fun emptyScheduleIsImmediatelyExhausted() {
        assertNull(IslandAttachRetryPolicy(longArrayOf()).nextDelayMs())
    }
}
