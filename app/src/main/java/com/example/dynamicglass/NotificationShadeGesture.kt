package com.example.dynamicglass

import kotlin.math.abs

/**
 * Recognizes a deliberate downward swipe beginning at the island's top edge.
 * This state machine is kept independent of Android MotionEvent for unit tests.
 */
internal class NotificationShadeGesture {
    private var armed = false
    var isConsuming: Boolean = false
        private set
    private var startX = 0f
    private var startY = 0f

    fun begin(bottomPosition: Boolean, x: Float, y: Float, topEdgePx: Float) {
        startX = x
        startY = y
        armed = !bottomPosition && y <= topEdgePx
        isConsuming = false
    }

    fun shouldExpand(x: Float, y: Float, minimumDragPx: Float): Boolean {
        if (!armed) return false
        val dragY = y - startY
        val dragX = x - startX
        if (dragY >= minimumDragPx && dragY > abs(dragX)) {
            armed = false
            isConsuming = true
            return true
        }
        return false
    }

    fun reset() {
        armed = false
        isConsuming = false
    }
}
