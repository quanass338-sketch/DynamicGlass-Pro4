package com.example.dynamicglass

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveActivityPanelTransitionPolicyTest {
    @Test
    fun animatesWhenLiveActivityOwnsPrimaryPanel() {
        assertTrue(
            LiveActivityPanelTransitionPolicy.shouldAnimate(
                IslandActivityScheduler.Activity.LIVE_ACTIVITY
            )
        )
    }

    @Test
    fun doesNotAnimateBehindPlayingMedia() {
        assertFalse(
            LiveActivityPanelTransitionPolicy.shouldAnimate(
                IslandActivityScheduler.Activity.PLAYING_MEDIA
            )
        )
    }

    @Test
    fun doesNotAnimateBehindNotifications() {
        assertFalse(
            LiveActivityPanelTransitionPolicy.shouldAnimate(
                IslandActivityScheduler.Activity.NOTIFICATION
            )
        )
    }

    @Test
    fun doesNotAnimateBehindCallOrTimer() {
        assertFalse(
            LiveActivityPanelTransitionPolicy.shouldAnimate(
                IslandActivityScheduler.Activity.CALL
            )
        )
        assertFalse(
            LiveActivityPanelTransitionPolicy.shouldAnimate(
                IslandActivityScheduler.Activity.TIMER
            )
        )
    }

    @Test
    fun doesNotAnimateWhenIslandIsIdleOrShowingBattery() {
        assertFalse(
            LiveActivityPanelTransitionPolicy.shouldAnimate(
                IslandActivityScheduler.Activity.IDLE
            )
        )
        assertFalse(
            LiveActivityPanelTransitionPolicy.shouldAnimate(
                IslandActivityScheduler.Activity.BATTERY
            )
        )
    }
}
