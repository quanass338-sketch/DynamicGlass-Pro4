package com.example.dynamicglass

/**
 * Live-activity-specific transitions are allowed only while that panel owns
 * the primary island surface. Hidden queues are synchronized without animation.
 */
object LiveActivityPanelTransitionPolicy {
    fun shouldAnimate(primaryActivity: IslandActivityScheduler.Activity): Boolean =
        primaryActivity == IslandActivityScheduler.Activity.LIVE_ACTIVITY
}
