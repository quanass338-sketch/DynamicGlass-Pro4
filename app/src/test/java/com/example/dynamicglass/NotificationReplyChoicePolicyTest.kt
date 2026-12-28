package com.example.dynamicglass

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NotificationReplyChoicePolicyTest {
    @Test
    fun placeholderDoesNotProduceAReplyValue() {
        assertNull(NotificationReplyChoicePolicy.selectedChoice(0, listOf("Yes", "No")))
    }

    @Test
    fun selectedPositionMapsToTheMatchingChoice() {
        assertEquals("Yes", NotificationReplyChoicePolicy.selectedChoice(1, listOf("Yes", "No")))
        assertEquals("No", NotificationReplyChoicePolicy.selectedChoice(2, listOf("Yes", "No")))
    }

    @Test
    fun invalidPositionsAreRejected() {
        assertNull(NotificationReplyChoicePolicy.selectedChoice(-1, listOf("Yes")))
        assertNull(NotificationReplyChoicePolicy.selectedChoice(2, listOf("Yes")))
        assertNull(NotificationReplyChoicePolicy.selectedChoice(1, emptyList()))
    }
}
