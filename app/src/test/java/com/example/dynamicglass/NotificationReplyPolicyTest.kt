package com.example.dynamicglass

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NotificationReplyPolicyTest {
    @Test
    fun replyCanSendWhileTheSameNotificationAndActionRemainCurrent() {
        assertTrue(NotificationReplyPolicy.matchesCurrentNotice(
            capturedKey = "chat|42",
            capturedTimestamp = 1200L,
            capturedActionIndex = 0,
            currentKey = "chat|42",
            currentTimestamp = 1200L,
            currentActionCount = 2
        ))
    }

    @Test
    fun replyIsRejectedAfterNotificationIsRemovedOrSelectionChanges() {
        assertFalse(NotificationReplyPolicy.matchesCurrentNotice(
            "chat|42", 1200L, 0, "mail|7", 900L, 1
        ))
        assertFalse(NotificationReplyPolicy.matchesCurrentNotice(
            "chat|42", 1200L, 0, null, null, 0
        ))
    }

    @Test
    fun replyIsRejectedWhenTheSameNotificationWasUpdated() {
        assertFalse(NotificationReplyPolicy.matchesCurrentNotice(
            "chat|42", 1200L, 0, "chat|42", 1400L, 2
        ))
    }

    @Test
    fun replyIsRejectedWhenItsActionIndexNoLongerExists() {
        assertFalse(NotificationReplyPolicy.matchesCurrentNotice(
            "chat|42", 1200L, 1, "chat|42", 1200L, 1
        ))
    }

    @Test
    fun blankKeysAndNegativeActionIndexesAreRejected() {
        assertFalse(NotificationReplyPolicy.matchesCurrentNotice(
            " ", 1200L, 0, " ", 1200L, 1
        ))
        assertFalse(NotificationReplyPolicy.matchesCurrentNotice(
            "chat|42", 1200L, -1, "chat|42", 1200L, 1
        ))
    }
}
