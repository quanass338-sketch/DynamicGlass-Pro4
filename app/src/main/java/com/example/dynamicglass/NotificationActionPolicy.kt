package com.example.dynamicglass

/** Rejects notification action taps when the card changes between touch-down and touch-up. */
internal object NotificationActionPolicy {
    fun matchesPressedAction(
        capturedKey: String,
        capturedTimestamp: Long,
        capturedActionIndex: Int,
        currentKey: String?,
        currentTimestamp: Long?,
        currentActionCount: Int
    ): Boolean =
        capturedKey.isNotBlank() &&
            capturedKey == currentKey &&
            capturedTimestamp == currentTimestamp &&
            capturedActionIndex >= 0 &&
            capturedActionIndex < currentActionCount
}
