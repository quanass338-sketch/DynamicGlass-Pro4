package com.example.dynamicglass

/**
 * Keeps the expanded panel, layout hit rectangles and gesture routing aligned
 * with the scheduler's actual primary activity.
 */
object IslandTouchRoutingPolicy {
    fun usesMediaShowcase(primaryActivity: IslandActivityScheduler.Activity): Boolean =
        primaryActivity == IslandActivityScheduler.Activity.PLAYING_MEDIA ||
            primaryActivity == IslandActivityScheduler.Activity.PAUSED_MEDIA

    fun ownsDedicatedLiveActivityPanel(primaryActivity: IslandActivityScheduler.Activity): Boolean =
        primaryActivity == IslandActivityScheduler.Activity.LIVE_ACTIVITY

    /** Media transport and seek targets are exclusive to the media showcase. */
    fun allowsMediaControls(primaryActivity: IslandActivityScheduler.Activity): Boolean =
        usesMediaShowcase(primaryActivity)

    /** OTP copy is valid only while its OTP row is actually rendered. */
    fun showsOtpPanel(timerState: TimerStore.State, otpCode: String?): Boolean =
        timerState == TimerStore.State.IDLE && !otpCode.isNullOrBlank()

    /** The group picker is drawn only in the ordinary notification panel. */
    fun ownsNotificationGroupPicker(primaryActivity: IslandActivityScheduler.Activity): Boolean =
        primaryActivity == IslandActivityScheduler.Activity.NOTIFICATION
}