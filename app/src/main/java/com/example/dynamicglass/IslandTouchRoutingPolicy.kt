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

    /** Notification preview targets are hidden by timer and OTP primary panels. */
    fun allowsNotificationPreview(timerState: TimerStore.State, otpCode: String?): Boolean =
        timerState == TimerStore.State.IDLE && otpCode.isNullOrBlank()

    /** A second tap on the already-selected card opens its detail view. */
    fun shouldOpenSelectedNoticeDetail(
        previouslySelectedKey: String?,
        tappedKey: String?,
        timerState: TimerStore.State,
        otpCode: String?
    ): Boolean = !previouslySelectedKey.isNullOrBlank() &&
        previouslySelectedKey == tappedKey && allowsNotificationPreview(timerState, otpCode)

    /** Undo, action, and page controls are not rendered while a timer owns the bottom row. */
    fun allowsNoticeActions(timerState: TimerStore.State): Boolean =
        timerState == TimerStore.State.IDLE

    /** OTP copy is valid only while its OTP row is actually rendered. */
    fun showsOtpPanel(timerState: TimerStore.State, otpCode: String?): Boolean =
        timerState == TimerStore.State.IDLE && !otpCode.isNullOrBlank()

    /** The group picker is drawn only in the ordinary notification panel. */
    fun ownsNotificationGroupPicker(primaryActivity: IslandActivityScheduler.Activity): Boolean =
        primaryActivity == IslandActivityScheduler.Activity.NOTIFICATION
}