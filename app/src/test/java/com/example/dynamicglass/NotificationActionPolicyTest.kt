package com.example.dynamicglass

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NotificationActionPolicyTest {
    @Test
    fun actionRemainsValidForTheSameNotificationAndIndex() {
        assertTrue(NotificationActionPolicy.matchesPressedAction(
            "chat|42", 1200L, 0, "chat|42", 1200L, 2
        ))
    }

    @Test
    fun actionIsRejectedWhenSelectionChanges() {
        assertFalse(NotificationActionPolicy.matchesPressedAction(
            "chat|42", 1200L, 0, "mail|7", 900L, 1
        ))
    }

    @Test
    fun actionIsRejectedWhenNotificationIsRemoved() {
        assertFalse(NotificationActionPolicy.matchesPressedAction(
            "chat|42", 1200L, 0, null, null, 0
        ))
    }

    @Test
    fun actionIsRejectedWhenNotificationUpdatesDuringPress() {
        assertFalse(NotificationActionPolicy.matchesPressedAction(
            "chat|42", 1200L, 0, "chat|42", 1400L, 2
        ))
    }

    @Test
    fun actionIsRejectedWhenIndexIsNoLongerAvailable() {
        assertFalse(NotificationActionPolicy.matchesPressedAction(
            "chat|42", 1200L, 1, "chat|42", 1200L, 1
        ))
    }

    @Test
    fun blankKeysAndNegativeIndexesAreRejected() {
        assertFalse(NotificationActionPolicy.matchesPressedAction(
            " ", 1200L, 0, " ", 1200L, 1
        ))
        assertFalse(NotificationActionPolicy.matchesPressedAction(
            "chat|42", 1200L, -1, "chat|42", 1200L, 1
        ))
    }
}
