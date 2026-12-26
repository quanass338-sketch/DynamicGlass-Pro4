package com.example.dynamicglass

import org.junit.Assert.assertEquals
import org.junit.Test

class BatteryAlertPolicyTest {
    private fun snapshot(level: Int, charging: Boolean) = BatterySnapshot(
        levelPercent = level, charging = charging, plugged = if (charging) 1 else 0,
        temperatureC = null, voltageV = null, powerW = null,
        chargeTimeRemainingMs = null, updatedAtMs = 1L
    )

    @Test fun lowAlertFiresOnlyWhenCrossingThresholdWhileDischarging() {
        assertEquals(
            listOf(BatteryAlertPolicy.Alert.LOW_BATTERY),
            BatteryAlertPolicy.evaluate(snapshot(21, false), snapshot(20, false), true, false)
        )
        assertEquals(
            emptyList<BatteryAlertPolicy.Alert>(),
            BatteryAlertPolicy.evaluate(snapshot(20, false), snapshot(19, false), true, false)
        )
    }

    @Test fun lowAlertCanFireWhenUnpluggedBelowThreshold() {
        assertEquals(
            listOf(BatteryAlertPolicy.Alert.LOW_BATTERY),
            BatteryAlertPolicy.evaluate(snapshot(15, true), snapshot(15, false), true, false)
        )
    }

    @Test fun fullAlertRequiresEnabledChargingTransitionToFull() {
        assertEquals(
            listOf(BatteryAlertPolicy.Alert.FULLY_CHARGED),
            BatteryAlertPolicy.evaluate(snapshot(99, true), snapshot(100, true), false, true)
        )
        assertEquals(
            emptyList<BatteryAlertPolicy.Alert>(),
            BatteryAlertPolicy.evaluate(snapshot(100, true), snapshot(100, true), false, true)
        )
    }

    @Test fun alertsAreOptInAndInitialSnapshotDoesNotAlert() {
        assertEquals(emptyList<BatteryAlertPolicy.Alert>(),
            BatteryAlertPolicy.evaluate(null, snapshot(10, false), true, true))
        assertEquals(emptyList<BatteryAlertPolicy.Alert>(),
            BatteryAlertPolicy.evaluate(snapshot(30, false), snapshot(10, false), false, false))
    }

    @Test fun thresholdIsClampedToSafeRange() {
        assertEquals(
            listOf(BatteryAlertPolicy.Alert.LOW_BATTERY),
            BatteryAlertPolicy.evaluate(snapshot(6, false), snapshot(5, false), true, false, 1)
        )
    }
}
