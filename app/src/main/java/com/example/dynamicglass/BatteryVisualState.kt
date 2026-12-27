package com.example.dynamicglass

import android.os.BatteryManager

/** Discrete battery presentation modes; no polling or platform dependency beyond status constants. */
internal enum class BatteryVisualState {
    PLUGGED_IN,
    CHARGING,
    PROTECTED,
    FULL,
    UNPLUGGED,
    UNKNOWN;

    companion object {
        fun from(snapshot: BatterySnapshot?): BatteryVisualState {
            snapshot ?: return UNKNOWN
            return when {
                snapshot.fullyCharged -> FULL
                snapshot.pluggedIn && snapshot.charging -> CHARGING
                snapshot.pluggedIn && snapshot.status == BatteryManager.BATTERY_STATUS_NOT_CHARGING -> PROTECTED
                snapshot.pluggedIn -> PLUGGED_IN
                else -> UNPLUGGED
            }
        }
    }
}
