package com.example.dynamicglass

/** Selects the first readable local artwork candidate without network access. */
object MediaArtworkPolicy {
    fun <T : Any> firstAvailable(vararg readers: () -> T?): T? {
        for (read in readers) {
            val candidate = try { read() } catch (_: Exception) { null }
            if (candidate != null) return candidate
        }
        return null
    }
}

/** Prevents frames from cancelled artwork crossfades from mutating the new transition. */
object MediaArtworkTransitionPolicy {
    fun shouldApplyFrame(isCurrentAnimator: Boolean): Boolean = isCurrentAnimator
}
