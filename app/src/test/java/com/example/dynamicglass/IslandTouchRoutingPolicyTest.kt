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
    @Test
    fun notificationPreviewTargetsAreBlockedByTimerAndOtpPanels() {
        assertTrue(IslandTouchRoutingPolicy.allowsNotificationPreview(TimerStore.State.IDLE, null))
        assertFalse(IslandTouchRoutingPolicy.allowsNotificationPreview(TimerStore.State.IDLE, "482913"))
        listOf(
            TimerStore.State.RUNNING,
            TimerStore.State.PAUSED,
            TimerStore.State.FINISHED
        ).forEach {
            assertFalse("$it hides notification preview targets",
                IslandTouchRoutingPolicy.allowsNotificationPreview(it, null))
            assertFalse("$it hides notification preview targets even with OTP",
                IslandTouchRoutingPolicy.allowsNotificationPreview(it, "482913"))
        }
    }

    @Test
    fun tappingAlreadySelectedCardOpensDetailsButSelectingAnotherCardDoesNot() {
        assertTrue(IslandTouchRoutingPolicy.shouldOpenSelectedNoticeDetail("notice-1", "notice-1", TimerStore.State.IDLE, null))
        assertFalse(IslandTouchRoutingPolicy.shouldOpenSelectedNoticeDetail("notice-1", "notice-2", TimerStore.State.IDLE, null))
        assertFalse(IslandTouchRoutingPolicy.shouldOpenSelectedNoticeDetail(null, "notice-1", TimerStore.State.IDLE, null))
    }

    @Test
    fun selectedCardCannotOpenDetailsWhenTimerOrOtpOwnsThePanel() {
        assertFalse(IslandTouchRoutingPolicy.shouldOpenSelectedNoticeDetail("notice-1", "notice-1", TimerStore.State.RUNNING, null))
        assertFalse(IslandTouchRoutingPolicy.shouldOpenSelectedNoticeDetail("notice-1", "notice-1", TimerStore.State.PAUSED, null))
        assertFalse(IslandTouchRoutingPolicy.shouldOpenSelectedNoticeDetail("notice-1", "notice-1", TimerStore.State.FINISHED, null))
        assertFalse(IslandTouchRoutingPolicy.shouldOpenSelectedNoticeDetail("notice-1", "notice-1", TimerStore.State.IDLE, "482913"))
    }

    @Test
    fun undoActionAndPageTargetsAreBlockedWhileTimerPanelIsVisible() {
        assertTrue(IslandTouchRoutingPolicy.allowsNoticeActions(TimerStore.State.IDLE))
        listOf(
            TimerStore.State.RUNNING,
            TimerStore.State.PAUSED,
            TimerStore.State.FINISHED
        ).forEach {
            assertFalse("$it hides notice action targets", IslandTouchRoutingPolicy.allowsNoticeActions(it))
        }
    }

    @Test
    fun otpCopyIsUnavailableWhenTimerPanelHidesOtpRow() {
        assertTrue(IslandTouchRoutingPolicy.showsOtpPanel(TimerStore.State.IDLE, "482913"))
        assertFalse(IslandTouchRoutingPolicy.showsOtpPanel(TimerStore.State.RUNNING, "482913"))
        assertFalse(IslandTouchRoutingPolicy.showsOtpPanel(TimerStore.State.PAUSED, "482913"))
        assertFalse(IslandTouchRoutingPolicy.showsOtpPanel(TimerStore.State.FINISHED, "482913"))
        assertFalse(IslandTouchRoutingPolicy.showsOtpPanel(TimerStore.State.IDLE, null))
        assertFalse(IslandTouchRoutingPolicy.showsOtpPanel(TimerStore.State.IDLE, ""))
    }

    @Test
    fun notificationGroupPickerCannotReceiveTouchesUnderOtherPanels() {
        assertTrue(IslandTouchRoutingPolicy.ownsNotificationGroupPicker(IslandActivityScheduler.Activity.NOTIFICATION))
        listOf(
            IslandActivityScheduler.Activity.CALL,
            IslandActivityScheduler.Activity.TIMER,
            IslandActivityScheduler.Activity.PLAYING_MEDIA,
            IslandActivityScheduler.Activity.LIVE_ACTIVITY,
            IslandActivityScheduler.Activity.OTP,
            IslandActivityScheduler.Activity.PAUSED_MEDIA
        ).forEach {
            assertFalse("$it must not own the group picker", IslandTouchRoutingPolicy.ownsNotificationGroupPicker(it))
        }
    }

}