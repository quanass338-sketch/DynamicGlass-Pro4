package com.example.dynamicglass

import org.junit.Assert.assertEquals
import org.junit.Test

class BatteryAlertPolicyTest {
    private fun snapshot(level: Int, charging: Boolean, status: Int = if (charging) 2 else 3) = BatterySnapshot(
        levelPercent = level, charging = charging, plugged = if (charging || status == 4) 1 else 0,
        temperatureC = null, voltageV = null, powerW = null,
        chargeTimeRemainingMs = null, updatedAtMs = 1L, status = status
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

    @Test fun protectedChargingDoesNotTriggerLowBatteryAlert() {
        assertEquals(
            emptyList<BatteryAlertPolicy.Alert>(),
            BatteryAlertPolicy.evaluate(snapshot(21, false, 4), snapshot(20, false, 4), true, false)
        )
    }

    @Test fun fullAlertRequiresEnabledChargingTransitionToFull() {
        assertEquals(
            listOf(BatteryAlertPolicy.Alert.FULLY_CHARGED),
            BatteryAlertPolicy.evaluate(snapshot(99, true), snapshot(100, true, 5), false, true)
        )
        assertEquals(
            emptyList<BatteryAlertPolicy.Alert>(),
            BatteryAlertPolicy.evaluate(snapshot(100, true, 5), snapshot(100, true, 5), false, true)
        )
    }

    @Test fun alertsAreOptInAndInitialSnapshotDoesNotAlert() {
        assertEquals(emptyList<BatteryAlertPolicy.Alert>(),
            BatteryAlertPolicy.evaluate(null, snapshot(10, false), true, true))
        assertEquals(emptyList<BatteryAlertPolicy.Alert>(),
            BatteryAlertPolicy.evaluate(snapshot(30, false), snapshot(10, false), false, false))
    }

    @Test fun protectedChargingDoesNotCountAsFullyCharged() {
        val protectedState = snapshot(80, false, 4)
        assertEquals(false, protectedState.fullyCharged)
        assertEquals(true, protectedState.pluggedIn)
        assertEquals("充电保护 / 已暂停 · 80%", protectedState.detailLabel())
        assertEquals(
            emptyList<BatteryAlertPolicy.Alert>(),
            BatteryAlertPolicy.evaluate(snapshot(79, false, 4), protectedState, false, true)
        )
    }

    @Test fun thresholdIsClampedToSafeRange() {
        assertEquals(
            listOf(BatteryAlertPolicy.Alert.LOW_BATTERY),
            BatteryAlertPolicy.evaluate(snapshot(6, false), snapshot(5, false), true, false, 1)
        )
    }
}
