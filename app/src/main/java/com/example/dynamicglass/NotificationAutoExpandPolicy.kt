package com.example.dynamicglass

/**
 * Keeps notification auto-expand separate from notification ingestion.
 * Locked/asleep notifications remain queued; only a fresh, selected notification
 * may expand the island while the device is interactive and unlocked.
 */
internal object NotificationAutoExpandPolicy {
    fun shouldAutoExpand(
        enabled: Boolean,
        selectedApp: Boolean,
        isNewNotification: Boolean,
        isKeyguardLocked: Boolean,
        isInteractive: Boolean,
        currentIsPrimaryNotification: Boolean? = null
    ): Boolean =
        enabled &&
            selectedApp &&
            isNewNotification &&
            !isKeyguardLocked &&
            isInteractive &&
            currentIsPrimaryNotification != false
}
