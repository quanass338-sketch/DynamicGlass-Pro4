package com.example.dynamicglass

/** Stable identity for entrance animations; payload text is deliberately excluded. */
internal object IslandActivityTransitionPolicy {
    fun usesExpandedContentEntrance(
        activity: IslandActivityScheduler.Activity,
        callState: String
    ): Boolean = when (activity) {
        IslandActivityScheduler.Activity.OTP,
        IslandActivityScheduler.Activity.LIVE_ACTIVITY,
        IslandActivityScheduler.Activity.PLAYING_MEDIA,
        IslandActivityScheduler.Activity.PAUSED_MEDIA -> false
        IslandActivityScheduler.Activity.CALL -> callState != "RINGING"
        else -> true
    }

    fun identity(
        activity: IslandActivityScheduler.Activity,
        callState: String,
        batteryState: String? = null
    ): String = when (activity) {
        IslandActivityScheduler.Activity.CALL -> "CALL:$callState"
        IslandActivityScheduler.Activity.OTP -> "OTP"
        IslandActivityScheduler.Activity.BATTERY -> "BATTERY:${batteryState ?: "UNKNOWN"}"
        IslandActivityScheduler.Activity.NOTIFICATION -> "NOTICE"
        IslandActivityScheduler.Activity.PLAYING_MEDIA -> "PLAYING_MEDIA"
        IslandActivityScheduler.Activity.PAUSED_MEDIA -> "PAUSED_MEDIA"
        IslandActivityScheduler.Activity.LIVE_ACTIVITY -> "LIVE_ACTIVITY"
        IslandActivityScheduler.Activity.TIMER -> "TIMER"
        IslandActivityScheduler.Activity.IDLE -> "IDLE"
    }
}
