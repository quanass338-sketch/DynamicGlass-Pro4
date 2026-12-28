package com.example.dynamicglass

/**
 * Classifies horizontal live-activity paging gestures independently of View
 * coordinates so thresholds and vertical-gesture rejection stay testable.
 */
object LiveActivitySwipePolicy {
    /** Returns +1 for next, -1 for previous, or 0 when the gesture is not a swipe. */
    fun direction(dx: Float, dy: Float, threshold: Float = 48f, dominance: Float = 1.25f): Int {
        if (kotlin.math.abs(dx) < threshold.coerceAtLeast(0f)) return 0
        if (kotlin.math.abs(dx) <= kotlin.math.abs(dy) * dominance.coerceAtLeast(1f)) return 0
        return if (dx < 0f) 1 else -1
    }
}
