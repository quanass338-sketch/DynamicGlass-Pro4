package com.example.dynamicglass

/** Rejects a reply form when the notification action's input contract has changed. */
internal object NotificationReplyInputPolicy {
    fun matches(capturedResultKeys: Set<String>, currentResultKeys: Set<String>): Boolean =
        capturedResultKeys.isNotEmpty() && capturedResultKeys.all { it.isNotBlank() } &&
            capturedResultKeys == currentResultKeys
}
