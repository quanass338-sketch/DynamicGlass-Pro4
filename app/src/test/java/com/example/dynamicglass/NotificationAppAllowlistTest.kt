package com.example.dynamicglass

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NotificationAppAllowlistTest {
    @Test
    fun keepsAllAppsEnabledBeforeFirstConfiguration() {
        assertTrue(isNotificationPackageAllowed("com.example.chat", false, emptySet()))
    }

    @Test
    fun allowsSelectedPackagesAfterConfiguration() {
        assertTrue(isNotificationPackageAllowed(
            "com.example.chat", true, setOf("com.example.chat", "com.example.music")
        ))
    }

    @Test
    fun blocksPackagesNotSelectedAfterConfiguration() {
        assertFalse(isNotificationPackageAllowed(
            "com.example.chat", true, setOf("com.example.music")
        ))
    }

    @Test
    fun emptyConfiguredSelectionBlocksAllPackages() {
        assertFalse(isNotificationPackageAllowed("com.example.chat", true, emptySet()))
    }
}
