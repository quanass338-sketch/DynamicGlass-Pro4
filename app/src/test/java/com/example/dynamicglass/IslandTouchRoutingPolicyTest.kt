package com.example.dynamicglass

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class IslandTouchRoutingPolicyTest {
    @Test
    fun playingAndPausedMediaOwnDedicatedMediaPanelAndControls() {
        assertTrue(IslandTouchRoutingPolicy.usesMediaShowcase(IslandActivityScheduler.Activity.PLAYING_MEDIA))
        assertTrue(IslandTouchRoutingPolicy.usesMediaShowcase(IslandActivityScheduler.Activity.PAUSED_MEDIA))
        assertTrue(IslandTouchRoutingPolicy.allowsMediaControls(IslandActivityScheduler.Activity.PLAYING_MEDIA))
        assertTrue(IslandTouchRoutingPolicy.allowsMediaControls(IslandActivityScheduler.Activity.PAUSED_MEDIA))
    }

    @Test
    fun secondaryMediaControlsCannotStealOtherPrimaryPanels() {
        val nonMediaActivities = listOf(
            IslandActivityScheduler.Activity.CALL,
            IslandActivityScheduler.Activity.TIMER,
            IslandActivityScheduler.Activity.LIVE_ACTIVITY,
            IslandActivityScheduler.Activity.OTP,
            IslandActivityScheduler.Activity.NOTIFICATION,
            IslandActivityScheduler.Activity.BATTERY,
            IslandActivityScheduler.Activity.IDLE
        )
        nonMediaActivities.forEach {
            assertFalse("$it must not expose media controls", IslandTouchRoutingPolicy.allowsMediaControls(it))
            assertFalse("$it must not render the media showcase", IslandTouchRoutingPolicy.usesMediaShowcase(it))
        }
    }

    @Test
    fun liveActivityOwnsItsDedicatedPanelOnlyAtLiveActivityPriority() {
        assertTrue(IslandTouchRoutingPolicy.ownsDedicatedLiveActivityPanel(IslandActivityScheduler.Activity.LIVE_ACTIVITY))
        assertFalse(IslandTouchRoutingPolicy.ownsDedicatedLiveActivityPanel(IslandActivityScheduler.Activity.PLAYING_MEDIA))
        assertFalse(IslandTouchRoutingPolicy.ownsDedicatedLiveActivityPanel(IslandActivityScheduler.Activity.NOTIFICATION))
    }
}