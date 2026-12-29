package com.example.dynamicglass

/** Local package filter for notifications shown inside the island. */
internal object NotificationFilterPolicy {
    fun shouldIgnore(
        packageName: String,
        ownPackageName: String,
        hiddenPackages: Set<String>
    ): Boolean {
        val candidate = packageName.trim()
        return candidate.isEmpty() ||
            candidate == ownPackageName ||
            candidate in hiddenPackages
    }
}
