package com.example.dynamicglass

import org.junit.Assert.assertEquals
import org.junit.Test

class IslandActivitySchedulerTest {
    private fun resolve(
        call: Boolean = false, timer: Boolean = false, otp: Boolean = false,
        live: Boolean = false, playing: Boolean = false, notification: Boolean = false,
        paused: Boolean = false, battery: Boolean = false
    ) = IslandActivityScheduler.resolvePrimaryActivity(
        hasCall = call, hasTimer = timer, hasOtp = otp, hasLiveActivity = live,
        hasPlayingMedia = playing, hasNotification = notification,
        hasPausedMedia = paused, hasBattery = battery
    )

    @Test
    fun resolvesEachActivityAndIdleState() {
        assertEquals(IslandActivityScheduler.Activity.CALL, resolve(call = true))
        assertEquals(IslandActivityScheduler.Activity.TIMER, resolve(timer = true))
        assertEquals(IslandActivityScheduler.Activity.OTP, resolve(otp = true))
        assertEquals(IslandActivityScheduler.Activity.LIVE_ACTIVITY, resolve(live = true))
        assertEquals(IslandActivityScheduler.Activity.PLAYING_MEDIA, resolve(playing = true))
        assertEquals(IslandActivityScheduler.Activity.NOTIFICATION, resolve(notification = true))
        assertEquals(IslandActivityScheduler.Activity.PAUSED_MEDIA, resolve(paused = true))
        assertEquals(IslandActivityScheduler.Activity.BATTERY, resolve(battery = true))
        assertEquals(IslandActivityScheduler.Activity.IDLE, resolve())
    }

    @Test
    fun callAndTimerTakePriority() {
        assertEquals(IslandActivityScheduler.Activity.CALL,
            resolve(call = true, timer = true, otp = true, live = true, playing = true))
        assertEquals(IslandActivityScheduler.Activity.TIMER,
            resolve(timer = true, otp = true, live = true, playing = true, notification = true))
    }

    @Test
    fun otpAndLiveActivityTakePriorityOverMediaAndNotices() {
        assertEquals(IslandActivityScheduler.Activity.OTP,
            resolve(otp = true, live = true, playing = true, notification = true))
        assertEquals(IslandActivityScheduler.Activity.LIVE_ACTIVITY,
            resolve(live = true, playing = true, notification = true))
    }

    @Test
    fun mediaShowcaseOnlyAppearsWhenMediaWinsPriority() {
        assertEquals(true, IslandActivityScheduler.usesMediaShowcase(IslandActivityScheduler.Activity.PLAYING_MEDIA))
        assertEquals(true, IslandActivityScheduler.usesMediaShowcase(IslandActivityScheduler.Activity.PAUSED_MEDIA))
        assertEquals(false, IslandActivityScheduler.usesMediaShowcase(IslandActivityScheduler.Activity.LIVE_ACTIVITY))
        assertEquals(false, IslandActivityScheduler.usesMediaShowcase(IslandActivityScheduler.Activity.NOTIFICATION))
        assertEquals(false, IslandActivityScheduler.usesMediaShowcase(IslandActivityScheduler.Activity.TIMER))
        assertEquals(false, IslandActivityScheduler.usesMediaShowcase(IslandActivityScheduler.Activity.OTP))
        assertEquals(false, IslandActivityScheduler.usesMediaShowcase(IslandActivityScheduler.Activity.CALL))
    }

    @Test
    fun endedCallReleasesPriorityToUnderlyingLiveActivityOrMedia() {
        // CallStateStore's ENDED marker expires to IDLE; the next scheduler pass
        // must reveal the still-active activity instead of leaving a call shell.
        assertEquals(IslandActivityScheduler.Activity.LIVE_ACTIVITY,
            resolve(live = true, playing = true, notification = true))
        assertEquals(IslandActivityScheduler.Activity.PLAYING_MEDIA,
            resolve(playing = true, notification = true))
    }

    @Test
    fun stoppedMediaDoesNotClaimPausedMediaPriority() {
        // MediaBridge reports hasPausedSession=false for STOPPED/NONE sessions.
        assertEquals(IslandActivityScheduler.Activity.BATTERY,
            resolve(battery = true, paused = false))
        assertEquals(IslandActivityScheduler.Activity.IDLE,
            resolve(paused = false))
    }

    @Test
    fun finishedTimerReleasesPrimaryIslandPriority() {
        assertEquals(true, IslandActivityScheduler.isTimerPriorityActive(isRunning = true, isPaused = false))
        assertEquals(true, IslandActivityScheduler.isTimerPriorityActive(isRunning = false, isPaused = true))
        assertEquals(false, IslandActivityScheduler.isTimerPriorityActive(isRunning = false, isPaused = false))
        // Once FINISHED, the scheduler can reveal an underlying activity.
        assertEquals(IslandActivityScheduler.Activity.LIVE_ACTIVITY,
            resolve(timer = false, live = true, notification = true))
    }

    @Test
    fun fallbackMediaPresentationIgnoresStoppedSessions() {
        assertEquals(true, IslandActivityScheduler.hasMediaPresentation(isPlaying = true, hasPausedMedia = false))
        assertEquals(true, IslandActivityScheduler.hasMediaPresentation(isPlaying = false, hasPausedMedia = true))
        assertEquals(false, IslandActivityScheduler.hasMediaPresentation(isPlaying = false, hasPausedMedia = false))
    }

    @Test
    fun playingMediaWinsOverNoticeAndPausedMedia() {
        assertEquals(IslandActivityScheduler.Activity.PLAYING_MEDIA,
            resolve(playing = true, notification = true, paused = true, battery = true))
        assertEquals(IslandActivityScheduler.Activity.NOTIFICATION,
            resolve(notification = true, paused = true, battery = true))
    }
}
