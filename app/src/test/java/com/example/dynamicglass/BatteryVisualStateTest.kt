package com.example.dynamicglass

import android.os.BatteryManager
import org.junit.Assert.assertEquals
import org.junit.Test

class BatteryVisualStateTest {
    private fun snapshot(plugged: Int, charging: Boolean, status: Int = if (charging) 2 else 3) =
        BatterySnapshot(80, charging, plugged, null, null, null, null, 1L, status)

    @Test fun mapsAllFiveBatteryModes() {
        assertEquals(BatteryVisualState.UNPLUGGED, BatteryVisualState.from(snapshot(0, false)))
        assertEquals(BatteryVisualState.PLUGGED_IN, BatteryVisualState.from(snapshot(1, false, BatteryManager.BATTERY_STATUS_UNKNOWN)))
        assertEquals(BatteryVisualState.CHARGING, BatteryVisualState.from(snapshot(1, true)))
        assertEquals(BatteryVisualState.PROTECTED, BatteryVisualState.from(snapshot(1, false, BatteryManager.BATTERY_STATUS_NOT_CHARGING)))
        assertEquals(BatteryVisualState.FULL, BatteryVisualState.from(snapshot(1, true, BatteryManager.BATTERY_STATUS_FULL)))
        assertEquals(BatteryVisualState.UNKNOWN, BatteryVisualState.from(null))
    }
}
