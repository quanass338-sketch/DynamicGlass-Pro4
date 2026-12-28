package com.example.dynamicglass

/** Prevents a delayed inline-reply dialog from sending to a replaced notification. */
internal object NotificationReplyPolicy {
    fun matchesCurrentNotice(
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
