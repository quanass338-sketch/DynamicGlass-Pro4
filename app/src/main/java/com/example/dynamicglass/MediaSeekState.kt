package com.example.dynamicglass

/**
 * Keeps an optimistic seek target visible while MediaSession catches up.
 * This class is platform-independent so its timing rules can be unit tested.
 */
internal class MediaSeekState(
    private val protectionWindowMs: Long = 1_800L
) {
    data class Position(
        val positionMs: Long,
        val updateTimeMs: Long
    )

    private var pendingPositionMs: Long? = null
    private var issuedAtMs: Long = 0L

    fun issue(targetPositionMs: Long, nowMs: Long) {
        pendingPositionMs = targetPositionMs.coerceAtLeast(0L)
        issuedAtMs = nowMs.coerceAtLeast(0L)
    }

    fun resolve(
        incomingPositionMs: Long,
        incomingUpdateTimeMs: Long,
        nowMs: Long,
        isPlaying: Boolean,
        playbackSpeed: Float
    ): Position {
        val target = pendingPositionMs ?: return Position(
            incomingPositionMs.coerceAtLeast(0L),
            incomingUpdateTimeMs.coerceAtLeast(0L)
        )
        val age = nowMs - issuedAtMs
        if (age !in 0L..protectionWindowMs) {
            clear()
            return Position(
                incomingPositionMs.coerceAtLeast(0L),
                incomingUpdateTimeMs.coerceAtLeast(0L)
            )
        }

        val speed = if (playbackSpeed.isFinite() && playbackSpeed > 0f) playbackSpeed else 0f
        val advance = if (isPlaying && speed > 0f) {
            (age.toDouble() * speed.toDouble()).toLong().coerceAtLeast(0L)
        } else 0L
        return Position(safeAdd(target, advance), nowMs.coerceAtLeast(0L))
    }

    fun cancel(
        fallbackPositionMs: Long,
        fallbackUpdateTimeMs: Long
    ): Position {
        clear()
        return Position(
            fallbackPositionMs.coerceAtLeast(0L),
            fallbackUpdateTimeMs.coerceAtLeast(0L)
        )
    }

    fun clear() {
        pendingPositionMs = null
        issuedAtMs = 0L
    }

    fun hasPending(): Boolean = pendingPositionMs != null

    private fun safeAdd(a: Long, b: Long): Long {
        return if (Long.MAX_VALUE - a < b) Long.MAX_VALUE else a + b
    }
}
