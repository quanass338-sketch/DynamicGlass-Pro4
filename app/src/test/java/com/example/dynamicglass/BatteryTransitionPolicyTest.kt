package com.example.dynamicglass

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BatteryTransitionPolicyTest {
    @Test fun firstSnapshotDoesNotAnimate() {
        assertNull(BatteryTransitionPolicy.transition(null, true))
        assertNull(BatteryTransitionPolicy.transition(null, false))
    }

    @Test fun detectsPlugInAndUnplugEdges() {
        assertEquals(BatteryTransitionPolicy.Transition.PLUGGED_IN, BatteryTransitionPolicy.transition(false, true))
        assertEquals(BatteryTransitionPolicy.Transition.UNPLUGGED, BatteryTransitionPolicy.transition(true, false))
    }

    @Test fun ignoresRepeatedConnectionState() {
        assertNull(BatteryTransitionPolicy.transition(true, true))
        assertNull(BatteryTransitionPolicy.transition(false, false))
    }

    @Test fun chargingAndProtectionChangesDoNotImplyCableRemoval() {
        assertNull(BatteryTransitionPolicy.transition(true, true))
    }
}
