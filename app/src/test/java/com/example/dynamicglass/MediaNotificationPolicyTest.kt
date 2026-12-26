package com.example.dynamicglass

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaNotificationPolicyTest {
    @Test
    fun matchingTransportNotificationSuppressesMirroredMediaStyle() {
        assertTrue(
            MediaNotificationPolicy.hasMatchingSourceNotification(
                "com.example.player",
                listOf(ActiveMediaNotification("com.example.player", "transport", null))
            )
        )
    }

    @Test
    fun matchingMediaStyleTemplateIsRecognizedWithoutTransportCategory() {
        assertTrue(
            MediaNotificationPolicy.hasMatchingSourceNotification(
                "com.example.player",
                listOf(
                    ActiveMediaNotification(
                        "com.example.player",
                        "service",
                        "android.app.Notification\$MediaStyle"
                    )
                )
            )
        )
    }

    @Test
    fun unrelatedPackageDoesNotSuppressFallbackControls() {
        assertFalse(
            MediaNotificationPolicy.hasMatchingSourceNotification(
                "com.example.player",
                listOf(ActiveMediaNotification("com.other.player", "transport", null))
            )
        )
    }

    @Test
    fun emptyActiveNotificationSnapshotAllowsFallbackControls() {
        assertFalse(
            MediaNotificationPolicy.hasMatchingSourceNotification(
                "com.example.player",
                emptyList()
            )
        )
    }

    @Test
    fun missingSessionPackageDoesNotMatch() {
        assertFalse(
            MediaNotificationPolicy.hasMatchingSourceNotification(
                null,
                listOf(ActiveMediaNotification("com.example.player", "transport", null))
            )
        )
    }
}
