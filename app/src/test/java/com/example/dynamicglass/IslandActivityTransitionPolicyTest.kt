package com.example.dynamicglass

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class IslandActivityTransitionPolicyTest {
    private fun identity(
        activity: IslandActivityScheduler.Activity,
        callState: String = "IDLE",
        batteryState: String? = null
    ) = IslandActivityTransitionPolicy.identity(activity, callState, batteryState)

    @Test
    fun sameActivityKeepsIdentityAcrossPayloadRefreshes() {
        assertEquals(
            identity(IslandActivityScheduler.Activity.LIVE_ACTIVITY),
            identity(IslandActivityScheduler.Activity.LIVE_ACTIVITY)
        )
        assertEquals(
            identity(IslandActivityScheduler.Activity.NOTIFICATION),
            identity(IslandActivityScheduler.Activity.NOTIFICATION)
        )
    }

    @Test
    fun changingActivityCreatesANewTransitionIdentity() {
        assertNotEquals(
            identity(IslandActivityScheduler.Activity.NOTIFICATION),
            identity(IslandActivityScheduler.Activity.LIVE_ACTIVITY)
        )
        assertNotEquals(
            identity(IslandActivityScheduler.Activity.PLAYING_MEDIA),
            identity(IslandActivityScheduler.Activity.PAUSED_MEDIA)
        )
    }

    @Test
    fun meaningfulCallAndBatteryStateChangesCreateNewIdentity() {
        assertNotEquals(
            identity(IslandActivityScheduler.Activity.CALL, callState = "RINGING"),
            identity(IslandActivityScheduler.Activity.CALL, callState = "OFFHOOK")
        )
        assertNotEquals(
            identity(IslandActivityScheduler.Activity.BATTERY, batteryState = "CHARGING"),
            identity(IslandActivityScheduler.Activity.BATTERY, batteryState = "PROTECTED")
        )
    }
    @Test
    fun eachBatteryModeGetsItsOwnTransitionIdentity() {
        val modes = listOf("PLUGGED_IN", "CHARGING", "PROTECTED", "FULL", "UNPLUGGED")
        assertEquals(modes.size, modes.map {
            identity(IslandActivityScheduler.Activity.BATTERY, batteryState = it)
        }.toSet().size)
    }

    @Test
    fun expandedEntranceUsesSharedMotionOnlyForActivitiesWithoutDedicatedTransitions() {
        assertEquals(true, IslandActivityTransitionPolicy.usesExpandedContentEntrance(
            IslandActivityScheduler.Activity.TIMER, "IDLE"
        ))
        assertEquals(true, IslandActivityTransitionPolicy.usesExpandedContentEntrance(
            IslandActivityScheduler.Activity.NOTIFICATION, "IDLE"
        ))
        assertEquals(false, IslandActivityTransitionPolicy.usesExpandedContentEntrance(
            IslandActivityScheduler.Activity.LIVE_ACTIVITY, "IDLE"
        ))
        assertEquals(false, IslandActivityTransitionPolicy.usesExpandedContentEntrance(
            IslandActivityScheduler.Activity.OTP, "IDLE"
        ))
        assertEquals(false, IslandActivityTransitionPolicy.usesExpandedContentEntrance(
            IslandActivityScheduler.Activity.PLAYING_MEDIA, "IDLE"
        ))
        assertEquals(false, IslandActivityTransitionPolicy.usesExpandedContentEntrance(
            IslandActivityScheduler.Activity.CALL, "RINGING"
        ))
        assertEquals(true, IslandActivityTransitionPolicy.usesExpandedContentEntrance(
            IslandActivityScheduler.Activity.CALL, "OFFHOOK"
        ))
    }

}
