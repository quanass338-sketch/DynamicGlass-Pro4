package com.example.dynamicglass

import java.util.concurrent.atomic.AtomicLong

/**
 * Orders commands that are posted to the main thread from different callers.
 * Only the newest queued command is allowed to mutate the media bridge.
 */
internal class MediaDispatchGate {
    private val revision = AtomicLong(0L)

    fun issue(): Long = revision.incrementAndGet()

    fun isCurrent(token: Long): Boolean = token == revision.get()
}
