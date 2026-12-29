package com.example.dynamicglass

/** Per-notification ordering gate for asynchronous post processing. */
internal class NotificationKeyEventGate {
    internal data class Token(val key: String, val generation: Long)

    private var nextGeneration = 0L
    private val currentByKey = mutableMapOf<String, Long>()

    /** Starts processing the newest observed post/update for one system notification key. */
    fun begin(key: String): Token {
        val token = Token(key, ++nextGeneration)
        currentByKey[key] = token.generation
        return token
    }

    /** Invalidates any post callback still processing for this key. */
    fun invalidate(key: String) {
        currentByKey.remove(key)
    }

    fun isCurrent(token: Token): Boolean =
        currentByKey[token.key] == token.generation

    /** Releases a completed token without affecting a newer callback for the same key. */
    fun finish(token: Token) {
        if (isCurrent(token)) currentByKey.remove(token.key)
    }

    /** Releases all in-flight keys when the notification listener lifecycle ends. */
    fun clear() {
        currentByKey.clear()
    }
}
