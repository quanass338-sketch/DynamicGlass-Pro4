package com.example.dynamicglass.activity

/**
 * Pure, offline parser for one allowlisted Live Activity provider.
 * Implementations must not access Android services, network APIs, or app state.
 */
interface LiveActivityAdapter {
    val categoryLabel: String
    fun supports(packageName: String): Boolean
    fun resolveStage(normalizedText: String): String?

    fun hasAny(text: String, vararg tokens: String): Boolean =
        tokens.any { text.contains(it.lowercase()) }
}
