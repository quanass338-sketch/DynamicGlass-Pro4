package com.example.dynamicglass

/** Detects attachment-only inputs that the text-only reply composer cannot submit. */
internal object NotificationReplyCapabilityPolicy {
    fun hasUnsupportedDataOnlyInput(
        inputs: List<NotificationReplyInputDescriptor>
    ): Boolean = inputs.any { input ->
        input.resultKey.isNotBlank() &&
            input.allowedDataTypes.isNotEmpty() &&
            !input.allowFreeFormInput &&
            input.choices.isEmpty()
    }
}
