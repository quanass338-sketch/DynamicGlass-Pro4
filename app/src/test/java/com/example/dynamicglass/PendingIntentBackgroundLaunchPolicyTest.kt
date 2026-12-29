package com.example.dynamicglass

import android.app.ActivityOptions
import android.os.Build
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PendingIntentBackgroundLaunchPolicyTest {
    @Test
    fun api33AndEarlierKeepPlatformDefault() {
        assertNull(PendingIntentBackgroundLaunchPolicy.modeFor(33))
    }

    @Test
    fun api34And35OptInForUserInitiatedPendingIntentSend() {
        assertEquals(
            ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED,
            PendingIntentBackgroundLaunchPolicy.modeFor(34)
        )
        assertEquals(
            ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED,
            PendingIntentBackgroundLaunchPolicy.modeFor(35)
        )
    }

    @Test
    fun api36AndLaterUseAllowIfVisible() {
        assertEquals(
            ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOW_IF_VISIBLE,
            PendingIntentBackgroundLaunchPolicy.modeFor(36)
        )
        assertEquals(
            ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOW_IF_VISIBLE,
            PendingIntentBackgroundLaunchPolicy.modeFor(37)
        )
    }
}
