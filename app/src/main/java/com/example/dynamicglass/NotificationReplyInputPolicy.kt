package com.example.dynamicglass

/** Rejects a reply form when the notification action's input contract has changed. */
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
        if (!hasUniqueNonBlankKeys(captured) || !hasUniqueNonBlankKeys(current)) return false
        return captured.associateBy { it.resultKey } == current.associateBy { it.resultKey }
    }

    private fun hasUniqueNonBlankKeys(inputs: List<NotificationReplyInputDescriptor>): Boolean {
        if (inputs.isEmpty() || inputs.any { it.resultKey.isBlank() }) return false
        return inputs.map { it.resultKey }.toSet().size == inputs.size
    }
}
