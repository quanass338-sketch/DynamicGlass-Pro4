package com.example.dynamicglass

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaSeekThrottleTest {

    @Test
    fun firstIntermediateSeekIsAllowedImmediately() {
        val throttle = MediaSeekThrottle()

        assertTrue(throttle.shouldDispatch(1_000L))
    }

    @Test
    fun requestsInsideIntervalAreThrottled() {
        val throttle = MediaSeekThrottle()

        assertTrue(throttle.shouldDispatch(1_000L))
        assertFalse(throttle.shouldDispatch(1_119L))
        assertFalse(throttle.shouldDispatch(1_050L))
    }

    @Test
    fun requestAtExactIntervalBoundaryIsAllowed() {
        val throttle = MediaSeekThrottle()

        assertTrue(throttle.shouldDispatch(1_000L))
        assertTrue(throttle.shouldDispatch(1_120L))
    }

    @Test
    fun intervalIsMeasuredFromLastDispatchedRequest() {
        val throttle = MediaSeekThrottle()

        assertTrue(throttle.shouldDispatch(1_000L))
        assertTrue(throttle.shouldDispatch(1_120L))
        assertFalse(throttle.shouldDispatch(1_239L))
        assertTrue(throttle.shouldDispatch(1_240L))
    }

    @Test
    fun resetAllowsNextRequestImmediately() {
        val throttle = MediaSeekThrottle()

        assertTrue(throttle.shouldDispatch(1_000L))
        assertFalse(throttle.shouldDispatch(1_050L))
        throttle.reset()
        assertTrue(throttle.shouldDispatch(1_051L))
    }

    @Test
    fun clockMovingBackwardsDoesNotDispatch() {
        val throttle = MediaSeekThrottle()

        assertTrue(throttle.shouldDispatch(1_000L))
        assertFalse(throttle.shouldDispatch(999L))
    }
}
