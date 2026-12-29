package com.example.dynamicglass

/**
 * Normalizes Android channel importance (0..5) and legacy notification priority
 * (-2..2) onto one comparable rank so mixed notification sources sort consistently.
 */
internal object NotificationPriorityPolicy {
    fun fromChannelImportance(channelImportance: Int?, legacyPriority: Int): Int {
        if (channelImportance != null && channelImportance in 0..5) {
            return channelImportance
        }
        return fromLegacyPriority(legacyPriority)
    }

    fun fromLegacyPriority(priority: Int): Int = when (priority) {
        -2 -> 1 // PRIORITY_MIN
        -1 -> 2 // PRIORITY_LOW
        0 -> 3  // PRIORITY_DEFAULT
        1 -> 4  // PRIORITY_HIGH
        2 -> 5  // PRIORITY_MAX
        else -> 3
    }
}
