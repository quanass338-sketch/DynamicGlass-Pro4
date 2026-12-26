package com.example.dynamicglass

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NotificationShadeGestureTest {
    @Test
    fun armsOnlyAtTopEdgeWhenIslandIsAtTop() {
        val gesture = NotificationShadeGesture()
        gesture.begin(bottomPosition = false, x = 100f, y = 12f, topEdgePx = 24f)
        assertTrue(gesture.shouldExpand(100f, 50f, 36f))

        gesture.begin(bottomPosition = false, x = 100f, y = 25f, topEdgePx = 24f)
        assertFalse(gesture.shouldExpand(100f, 70f, 36f))

        gesture.begin(bottomPosition = true, x = 100f, y = 12f, topEdgePx = 24f)
        assertFalse(gesture.shouldExpand(100f, 70f, 36f))
    }

    @Test
    fun requiresDownwardVerticalMovementPastThreshold() {
        val gesture = NotificationShadeGesture()
        gesture.begin(false, 100f, 10f, 24f)
        assertFalse(gesture.shouldExpand(100f, 45f, 36f))
        assertFalse(gesture.shouldExpand(150f, 60f, 36f))
        assertFalse(gesture.shouldExpand(100f, -40f, 36f))
        assertTrue(gesture.shouldExpand(100f, 46f, 36f))
    }

    @Test
    fun recognizedGestureCanExpandOnlyOnce() {
        val gesture = NotificationShadeGesture()
        gesture.begin(false, 20f, 5f, 24f)
        assertTrue(gesture.shouldExpand(20f, 45f, 36f))
        assertFalse(gesture.shouldExpand(20f, 90f, 36f))
    }

    @Test
    fun resetDisarmsPendingGesture() {
        val gesture = NotificationShadeGesture()
        gesture.begin(false, 20f, 5f, 24f)
        gesture.reset()
        assertFalse(gesture.shouldExpand(20f, 60f, 36f))
    }
    @Test
    fun consumesTheRemainderOfARecognizedGestureUntilReset() {
        val gesture = NotificationShadeGesture()
        gesture.begin(false, 20f, 5f, 24f)
        assertFalse(gesture.isConsuming)
        assertTrue(gesture.shouldExpand(20f, 45f, 36f))
        assertTrue(gesture.isConsuming)
        assertFalse(gesture.shouldExpand(20f, 90f, 36f))
        gesture.reset()
        assertFalse(gesture.isConsuming)
    }

}
