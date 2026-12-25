package com.example.dynamicglass

/**
 * Resolves competing live activities into one compact-island priority.
 * Expanded layout may still show compatible secondary information.
 */
object IslandActivityScheduler {
    enum class Activity {
        CALL, TIMER, PLAYING_MEDIA, LIVE_ACTIVITY, OTP, NOTIFICATION, PAUSED_MEDIA, BATTERY, IDLE
    }

    fun primaryActivity(): Activity {
        if (CallStateStore.state != CallStateStore.State.IDLE) return Activity.CALL
        if (TimerStore.state != TimerStore.State.IDLE) return Activity.TIMER
        if (MediaBridge.hasActiveSession && MediaBridge.isPlaying) return Activity.PLAYING_MEDIA
        if (LiveActivityStore.snapshot() != null) return Activity.LIVE_ACTIVITY
        val notice = NotificationStore.getCurrent()
        if (notice?.otpCode != null) return Activity.OTP
        if (notice != null) return Activity.NOTIFICATION
        if (MediaBridge.hasActiveSession) return Activity.PAUSED_MEDIA
        if (BatteryStatusStore.snapshot() != null) return Activity.BATTERY
        return Activity.IDLE
    }

    fun isCallDominant(): Boolean = primaryActivity() == Activity.CALL
}
