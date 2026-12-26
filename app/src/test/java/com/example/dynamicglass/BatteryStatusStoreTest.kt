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
        updatedAt: Long = 1_000L
    ) = BatterySnapshot(level, charging, plugged, temperature, voltage, power, remaining, updatedAt)

    @Test fun timestampOnlyChangeDoesNotNotify() {
        assertFalse(BatteryStatusStore.hasMeaningfulChange(snapshot(), snapshot(updatedAt = 2_000L)))
    }

    @Test fun telemetryNoiseBelowThresholdDoesNotNotify() {
        assertFalse(BatteryStatusStore.hasMeaningfulChange(
            snapshot(), snapshot(temperature = 30.2f, voltage = 4.02f, power = 8.2f, remaining = 630_000L)
        ))
    }

    @Test fun visibleBatteryStateChangesNotify() {
        assertTrue(BatteryStatusStore.hasMeaningfulChange(snapshot(), snapshot(level = 59)))
        assertTrue(BatteryStatusStore.hasMeaningfulChange(snapshot(), snapshot(charging = false, plugged = 0)))
        assertTrue(BatteryStatusStore.hasMeaningfulChange(snapshot(), snapshot(temperature = 30.5f)))
        assertTrue(BatteryStatusStore.hasMeaningfulChange(snapshot(), snapshot(voltage = 4.06f)))
        assertTrue(BatteryStatusStore.hasMeaningfulChange(snapshot(), snapshot(power = 8.6f)))
        assertTrue(BatteryStatusStore.hasMeaningfulChange(snapshot(), snapshot(remaining = 660_000L)))
    }

    @Test fun unavailableTelemetryTransitionIsDetected() {
        assertTrue(BatteryStatusStore.hasMeaningfulChange(snapshot(power = null), snapshot()))
    }
}
