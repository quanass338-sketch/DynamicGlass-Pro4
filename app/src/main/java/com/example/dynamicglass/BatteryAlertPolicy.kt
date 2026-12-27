package com.example.dynamicglass

/** Pure transition policy for opt-in battery alerts. */
object BatteryAlertPolicy {
    const val PREFS_NAME = "dynamic_glass_settings"
    const val KEY_LOW_ENABLED = "battery_alert_low_enabled"
    const val KEY_FULL_ENABLED = "battery_alert_full_enabled"
    const val KEY_LOW_THRESHOLD = "battery_alert_low_threshold"
    const val DEFAULT_LOW_THRESHOLD = 20

    enum class Alert { LOW_BATTERY, FULLY_CHARGED }

    fun evaluate(
        previous: BatterySnapshot?,
        next: BatterySnapshot,
        lowEnabled: Boolean,
        fullEnabled: Boolean,
        lowThreshold: Int = DEFAULT_LOW_THRESHOLD
    ): List<Alert> {
        if (previous == null) return emptyList()
        val threshold = lowThreshold.coerceIn(5, 50)
        return buildList {
            val enteredLowState = previous.levelPercent > threshold && next.levelPercent <= threshold
            val unpluggedIntoLowState = previous.pluggedIn && !next.pluggedIn &&
                next.levelPercent <= threshold
            // A protected/paused battery is still physically connected to power.
            if (lowEnabled && !next.pluggedIn && (enteredLowState || unpluggedIntoLowState)) {
                add(Alert.LOW_BATTERY)
            }
            if (fullEnabled && next.fullyCharged && !previous.fullyCharged) {
                add(Alert.FULLY_CHARGED)
            }
        }
    }
}
