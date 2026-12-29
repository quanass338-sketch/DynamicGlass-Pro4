package com.example.dynamicglass

/**
 * Allows a genuinely higher-priority notification to surface in the combined
 * queue without overriding an explicit per-app filter.
 */
internal object NotificationPreemptionPolicy {
    fun shouldPreempt(
        selectedPriority: Int?,
        highestPriority: Int?,
        isGroupFiltered: Boolean
    ): Boolean = !isGroupFiltered &&
        selectedPriority != null &&
        highestPriority != null &&
        highestPriority > selectedPriority
}
