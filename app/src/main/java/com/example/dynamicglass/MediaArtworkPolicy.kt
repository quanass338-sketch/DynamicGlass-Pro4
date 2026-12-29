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
