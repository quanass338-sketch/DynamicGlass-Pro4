package com.example.dynamicglass

/**
 * Guards the app-launch fallback when a notification has no usable content intent.
 * Android package visibility and background-activity rules still apply at runtime.
 */
object NotificationLaunchPolicy {
    fun canUseLauncherFallback(targetPackage: String?, ownPackage: String): Boolean =
        !targetPackage.isNullOrBlank() &&
            targetPackage != ownPackage &&
            targetPackage.contains('.')
}
