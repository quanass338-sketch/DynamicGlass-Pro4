package com.example.dynamicglass

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NotificationLaunchPolicyTest {
    @Test
    fun launcherFallbackRequiresARealExternalPackageName() {
        assertTrue(NotificationLaunchPolicy.canUseLauncherFallback("com.example.chat", "com.example.dynamicglass"))
        assertFalse(NotificationLaunchPolicy.canUseLauncherFallback(null, "com.example.dynamicglass"))
        assertFalse(NotificationLaunchPolicy.canUseLauncherFallback("", "com.example.dynamicglass"))
        assertFalse(NotificationLaunchPolicy.canUseLauncherFallback("   ", "com.example.dynamicglass"))
        assertFalse(NotificationLaunchPolicy.canUseLauncherFallback("com.example.dynamicglass", "com.example.dynamicglass"))
        assertFalse(NotificationLaunchPolicy.canUseLauncherFallback("unknown", "com.example.dynamicglass"))
    }
}
