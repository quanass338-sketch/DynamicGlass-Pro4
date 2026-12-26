package com.example.dynamicglass

/**
 * Resolves competing live activities into one compact-island priority.
 * Expanded layout may still show compatible secondary information.
 */
object IslandActivityScheduler {
    enum class Activity {
        CALL, TIMER, OTP, LIVE_ACTIVITY, PLAYING_MEDIA, NOTIFICATION, PAUSED_MEDIA, BATTERY, IDLE
    }

    fun primaryActivity(): Activity {
        val notice = NotificationStore.getCurrent()
        val hasMediaSession = MediaBridge.hasActiveSession
        return resolvePrimaryActivity(
            hasCall = CallStateStore.state != CallStateStore.State.IDLE,
            hasTimer = TimerStore.state != TimerStore.State.IDLE,
            hasOtp = notice?.otpCode != null,
            hasLiveActivity = LiveActivityStore.snapshot() != null,
            hasPlayingMedia = hasMediaSession && MediaBridge.isPlaying,
            hasNotification = notice != null,
            hasPausedMedia = MediaBridge.hasPausedSession,
            hasBattery = BatteryStatusStore.snapshot() != null
        )
    }

    /** Pure priority resolver, separated so the complete ordering can be unit-tested. */
    internal fun resolvePrimaryActivity(
        hasCall: Boolean,
        hasTimer: Boolean,
        hasOtp: Boolean,
        hasLiveActivity: Boolean,
        hasPlayingMedia: Boolean,
        hasNotification: Boolean,
        hasPausedMedia: Boolean,
        hasBattery: Boolean
    ): Activity = when {
        hasCall -> Activity.CALL
        hasTimer -> Activity.TIMER
        hasOtp -> Activity.OTP
        hasLiveActivity -> Activity.LIVE_ACTIVITY
        hasPlayingMedia -> Activity.PLAYING_MEDIA
        hasNotification -> Activity.NOTIFICATION
        hasPausedMedia -> Activity.PAUSED_MEDIA
        hasBattery -> Activity.BATTERY
        else -> Activity.IDLE
    }

    /** Whether a valid playing or paused session should own the fallback media presentation. */
    internal fun hasMediaPresentation(isPlaying: Boolean, hasPausedMedia: Boolean): Boolean =
        isPlaying || hasPausedMedia

    /** Media gets its dedicated full-width player only when it wins the scheduler. */
    internal fun usesMediaShowcase(activity: Activity): Boolean =
        activity == Activity.PLAYING_MEDIA || activity == Activity.PAUSED_MEDIA

    fun isCallDominant(): Boolean = primaryActivity() == Activity.CALL
}
