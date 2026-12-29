package com.example.dynamicglass

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NotificationReplyPendingIntentPolicyTest {
    @Test
    fun acceptsMutablePendingIntent() {
        assertTrue(NotificationReplyPendingIntentPolicy.canSendRemoteInput(false))
    }

    @Test
    fun rejectsImmutablePendingIntent() {
        assertFalse(NotificationReplyPendingIntentPolicy.canSendRemoteInput(true))
    }
}
