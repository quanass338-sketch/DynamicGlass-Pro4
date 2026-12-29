package com.example.dynamicglass

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NotificationReplyInputPolicyTest {
    @Test
    fun acceptsUnchangedResultKeysRegardlessOfOrder() {
        assertTrue(NotificationReplyInputPolicy.matches(setOf("text", "subject"), setOf("subject", "text")))
    }

    @Test
    fun rejectsWhenAnInputKeyWasRemoved() {
        assertFalse(NotificationReplyInputPolicy.matches(setOf("text", "subject"), setOf("text")))
    }

    @Test
    fun rejectsWhenTheInputContractWasExpanded() {
        assertFalse(NotificationReplyInputPolicy.matches(setOf("text"), setOf("text", "attachment")))
    }

    @Test
    fun rejectsEmptyOrBlankCapturedKeys() {
        assertFalse(NotificationReplyInputPolicy.matches(emptySet(), emptySet()))
        assertFalse(NotificationReplyInputPolicy.matches(setOf(" "), setOf(" ")))
    }
}
