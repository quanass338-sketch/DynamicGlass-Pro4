package com.example.dynamicglass

/**
 * Limits intermediate MediaSession seek requests while allowing the final
 * ACTION_UP seek to bypass this throttle.
 */
internal class MediaSeekThrottle(
    private val intervalMs: Long = 120L
) {
    private var lastDispatchAtMs: Long? = null

    fun shouldDispatch(nowMs: Long): Boolean {
        val previous = lastDispatchAtMs
        if (previous != null && (nowMs < previous || nowMs - previous < intervalMs)) {
            return false
        }
        lastDispatchAtMs = nowMs
        return true
    }

    fun reset() {
        lastDispatchAtMs = null
    }
}
