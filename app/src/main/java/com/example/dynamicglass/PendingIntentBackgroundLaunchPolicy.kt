package com.example.dynamicglass

/** Selects the sender-side background activity launch opt-in supported by an OS release. */
internal object PendingIntentBackgroundLaunchPolicy {
    enum class SenderMode {
        LEGACY,
        ALLOWED,
        ALLOW_IF_VISIBLE
    }

    fun modeForSdk(sdkInt: Int): SenderMode = when {
        sdkInt >= 36 -> SenderMode.ALLOW_IF_VISIBLE
        sdkInt >= 34 -> SenderMode.ALLOWED
        else -> SenderMode.LEGACY
    }
}
