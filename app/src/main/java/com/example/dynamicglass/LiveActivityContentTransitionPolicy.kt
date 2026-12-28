package com.example.dynamicglass

/**
 * Decides whether a selected live activity has a visible content change worth
 * animating. Identity changes are handled by the page-selection transition.
 */
object LiveActivityContentTransitionPolicy {
    fun shouldAnimate(
        previous: LiveActivityStore.Snapshot?,
        current: LiveActivityStore.Snapshot
    ): Boolean {
        if (previous == null) return false
        if (previous.packageName != current.packageName || previous.category != current.category) return false
        return previous.headline != current.headline ||
            previous.detail != current.detail ||
            previous.status != current.status
    }
}
