package com.example.dynamicglass

/** Keeps reply payloads limited to declared RemoteInput keys and meaningful text. */
internal object NotificationReplyPayloadPolicy {
    fun acceptedValues(
        validResultKeys: Set<String>,
        values: Map<String, CharSequence>
    ): Map<String, CharSequence> {
        if (validResultKeys.isEmpty()) return emptyMap()
        return values.mapNotNull { (key, rawValue) ->
            if (key.isBlank() || key !in validResultKeys) return@mapNotNull null
            val value = rawValue.toString().trim()
            if (value.isEmpty()) return@mapNotNull null
            key to value
        }.toMap()
    }
}
