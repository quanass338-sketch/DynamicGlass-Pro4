package com.example.dynamicglass

/**
 * Bounded retry schedule for transient accessibility-overlay attach failures.
 * Pure Kotlin so retry exhaustion and reset behavior can be tested without Android.
 */
internal class IslandAttachRetryPolicy(
    private val delaysMs: LongArray = longArrayOf(250L, 700L, 1_600L, 3_200L)
) {
    private var nextIndex = 0

    fun nextDelayMs(): Long? = delaysMs.getOrNull(nextIndex++)?.takeIf { it > 0L }

    fun reset() {
        nextIndex = 0
    }
}
