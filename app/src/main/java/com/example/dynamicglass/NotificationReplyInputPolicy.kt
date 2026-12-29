package com.example.dynamicglass

/** Snapshot of the user-visible and sendable parts of a notification reply input. */
internal data class NotificationReplyInputDescriptor(
    val resultKey: String,
    val allowFreeFormInput: Boolean,
    val choices: List<String>,
    val label: String?,
    val editChoicesBeforeSending: Int,
    val allowedDataTypes: Set<String>
)

/** Rejects a reply form when the notification action's input contract has changed. */
internal object NotificationReplyInputPolicy {
    fun matches(
        captured: List<NotificationReplyInputDescriptor>,
        current: List<NotificationReplyInputDescriptor>
    ): Boolean {
        if (captured.isEmpty() || captured.any { it.resultKey.isBlank() }) return false
        val capturedByKey = captured.distinctBy { it.resultKey }.associateBy { it.resultKey }
        val currentByKey = current.distinctBy { it.resultKey }.associateBy { it.resultKey }
        return capturedByKey == currentByKey && capturedByKey.size == captured.size
    }
}
