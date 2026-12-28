package com.example.dynamicglass

/**
 * Resolves the selected live-activity page against the latest queue snapshot.
 * A valid key is preserved across priority/order changes; a removed key falls
 * back to the first (highest-priority) remaining activity.
 */
object LiveActivitySelectionPolicy {
    fun resolve(selectedKey: String?, availableKeys: List<String>): String? {
        if (availableKeys.isEmpty()) return null
        return selectedKey?.takeIf(availableKeys::contains) ?: availableKeys.first()
    }
}
