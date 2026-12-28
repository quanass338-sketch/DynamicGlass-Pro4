package com.example.dynamicglass

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class IslandTouchRoutingPolicyTest {
    @Test
    fun playingAndPausedMediaOwnDedicatedMediaPanel() {
        assertTrue(IslandTouchRoutingPolicy.usesMediaShowcase(IslandActivityScheduler.Activity.PLAYING_MEDIA))
        assertTrue(IslandTouchRoutingPolicy.usesMediaShowcase(IslandActivityScheduler.Activity.PAUSED_MEDIA))
    }

    @Test
    fun notificationsAndLiveActivitiesDoNotUseMediaShowcase() {
        assertFalse(IslandTouchRoutingPolicy.usesMediaShowcase(IslandActivityScheduler.Activity.LIVE_ACTIVITY))
        assertFalse(IslandTouchRoutingPolicy.usesMediaShowcase(IslandActivityScheduler.Activity.NOTIFICATION))
        assertFalse(IslandTouchRoutingPolicy.usesMediaShowcase(IslandActivityScheduler.Activity.OTP))
    }

    @Test
    fun liveActivityOwnsItsDedicatedPanelOnlyAtLiveActivityPriority() {
        assertTrue(IslandTouchRoutingPolicy.ownsDedicatedLiveActivityPanel(IslandActivityScheduler.Activity.LIVE_ACTIVITY))
        assertFalse(IslandTouchRoutingPolicy.ownsDedicatedLiveActivityPanel(IslandActivityScheduler.Activity.PLAYING_MEDIA))
        assertFalse(IslandTouchRoutingPolicy.ownsDedicatedLiveActivityPanel(IslandActivityScheduler.Activity.NOTIFICATION))
    }
}
