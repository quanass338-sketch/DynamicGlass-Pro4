package com.example.dynamicglass

/** Keeps reply payloads limited to supported RemoteInput keys and non-empty values. */
internal object NotificationReplyPayloadPolicy {
    fun acceptedValues(
        validResultKeys: Set<String>,
        values: Map<String, CharSequence>
    ): Map<String, CharSequence> = values.filter { (key, value) ->
        key in validResultKeys && value.isNotEmpty()
    }
}
