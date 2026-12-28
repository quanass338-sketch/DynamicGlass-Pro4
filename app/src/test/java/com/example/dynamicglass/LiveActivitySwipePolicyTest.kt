package com.example.dynamicglass

import org.junit.Assert.assertEquals
import org.junit.Test

class LiveActivitySwipePolicyTest {
    @Test
    fun leftSwipeMovesToNextActivity() {
        assertEquals(1, LiveActivitySwipePolicy.direction(-72f, 8f))
    }

    @Test
    fun rightSwipeMovesToPreviousActivity() {
        assertEquals(-1, LiveActivitySwipePolicy.direction(72f, -8f))
    }

    @Test
    fun rejectsMovementBelowThreshold() {
        assertEquals(0, LiveActivitySwipePolicy.direction(-47f, 0f))
    }

    @Test
    fun rejectsVerticalGesture() {
        assertEquals(0, LiveActivitySwipePolicy.direction(-80f, 70f))
    }

    @Test
    fun rejectsDiagonalGestureWithoutHorizontalDominance() {
        assertEquals(0, LiveActivitySwipePolicy.direction(60f, 50f))
    }

    @Test
    fun acceptsHorizontalGestureAtExactThresholdAndDominance() {
        assertEquals(1, LiveActivitySwipePolicy.direction(-48f, 0f))
    }
}
