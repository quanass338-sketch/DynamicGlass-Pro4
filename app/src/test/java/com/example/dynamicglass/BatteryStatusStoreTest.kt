package com.example.dynamicglass

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BatteryStatusStoreTest {
    private fun snapshot(
        level: Int = 60,
        charging: Boolean = true,
        plugged: Int = 1,
        temperature: Float? = 30f,
        voltage: Float? = 4.0f,
        power: Float? = 8f,
        remaining: Long? = 600_000L,
        updatedAt: Long = 1_000L,
        status: Int = 2
    ) = BatterySnapshot(level, charging, plugged, temperature, voltage, power, remaining, updatedAt, status)

    @Test fun timestampOnlyChangeDoesNotNotify() {
        assertFalse(hasMeaningfulBatteryChange(snapshot(), snapshot(updatedAt = 2_000L)))
    }

    @Test fun telemetryNoiseBelowThresholdDoesNotNotify() {
        assertFalse(hasMeaningfulBatteryChange(
            snapshot(), snapshot(temperature = 30.2f, voltage = 4.02f, power = 8.2f, remaining = 630_000L)
        ))
    }

    @Test fun visibleBatteryStateChangesNotify() {
        assertTrue(hasMeaningfulBatteryChange(snapshot(), snapshot(level = 59)))
        assertTrue(hasMeaningfulBatteryChange(snapshot(), snapshot(charging = false, plugged = 0, status = 4)))
        assertTrue(hasMeaningfulBatteryChange(snapshot(), snapshot(temperature = 30.5f)))
        assertTrue(hasMeaningfulBatteryChange(snapshot(), snapshot(voltage = 4.06f)))
        assertTrue(hasMeaningfulBatteryChange(snapshot(), snapshot(power = 8.6f)))
        assertTrue(hasMeaningfulBatteryChange(snapshot(), snapshot(remaining = 660_000L)))
    }

    @Test fun batteryStatusTransitionNotifiesEvenWhenChargingFlagIsUnchanged() {
        assertTrue(hasMeaningfulBatteryChange(
            snapshot(status = 2), snapshot(status = 5)
        ))
    }

    @Test fun unavailableTelemetryTransitionIsDetected() {
        assertTrue(hasMeaningfulBatteryChange(snapshot(power = null), snapshot()))
    }
}
