package com.example.dynamicglass

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NotificationFilterPolicyTest {
    @Test
    fun ignoresNotificationsFromThisApp() {
        assertTrue(NotificationFilterPolicy.shouldIgnore(
            "com.example.dynamicglass", "com.example.dynamicglass", "Dynamic Glass", "Running"
        ))
    }

    @Test
    fun ignoresKnownOverlayPermissionStatusFromSystemUi() {
        assertTrue(NotificationFilterPolicy.shouldIgnore(
            "com.android.systemui", "com.example.dynamicglass", "Dynamic Glass",
            "显示在其他应用上层"
        ))
    }

    @Test
    fun keepsUnrelatedSystemNotifications() {
        assertFalse(NotificationFilterPolicy.shouldIgnore(
            "com.android.systemui", "com.example.dynamicglass", "Screenshot saved",
            "Tap to view your screenshot"
        ))
    }

    @Test
    fun keepsOtherAppsNotificationsEvenIfTextMentionsOverlay() {
        assertFalse(NotificationFilterPolicy.shouldIgnore(
            "com.example.maps", "com.example.dynamicglass", "Permission help",
            "draw over other apps"
        ))
    }
}
