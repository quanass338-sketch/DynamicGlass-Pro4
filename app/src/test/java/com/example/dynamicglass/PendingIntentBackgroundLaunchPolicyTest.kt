package com.example.dynamicglass

import org.junit.Assert.assertEquals
import org.junit.Test

class PendingIntentBackgroundLaunchPolicyTest {
    @Test
    fun usesLegacySendBeforeAndroid14() {
        assertEquals(
            PendingIntentBackgroundLaunchPolicy.SenderMode.LEGACY,
            PendingIntentBackgroundLaunchPolicy.modeForSdk(31)
        )
        assertEquals(
            PendingIntentBackgroundLaunchPolicy.SenderMode.LEGACY,
            PendingIntentBackgroundLaunchPolicy.modeForSdk(33)
        )
    }

    @Test
    fun optsInWithAllowedModeOnAndroid14And15() {
        assertEquals(
            PendingIntentBackgroundLaunchPolicy.SenderMode.ALLOWED,
            PendingIntentBackgroundLaunchPolicy.modeForSdk(34)
        )
        assertEquals(
            PendingIntentBackgroundLaunchPolicy.SenderMode.ALLOWED,
            PendingIntentBackgroundLaunchPolicy.modeForSdk(35)
        )
    }

    @Test
    fun usesAllowIfVisibleFromAndroid16AndLater() {
        assertEquals(
            PendingIntentBackgroundLaunchPolicy.SenderMode.ALLOW_IF_VISIBLE,
            PendingIntentBackgroundLaunchPolicy.modeForSdk(36)
        )
        // Future API levels retain the least-privilege sender mode until Android changes its contract.
        assertEquals(
            PendingIntentBackgroundLaunchPolicy.SenderMode.ALLOW_IF_VISIBLE,
            PendingIntentBackgroundLaunchPolicy.modeForSdk(37)
        )
    }
}
