package com.example.dynamicglass

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NotificationReplyInputPolicyTest {
    private fun input(
        key: String = "text",
        freeForm: Boolean = true,
        choices: List<String> = emptyList(),
        label: String? = "Reply",
        editMode: Int = -1,
        dataTypes: Set<String> = emptySet()
    ) = NotificationReplyInputDescriptor(key, freeForm, choices, label, editMode, dataTypes)

    @Test
    fun acceptsUnchangedInputContractsRegardlessOfOrder() {
        assertTrue(NotificationReplyInputPolicy.matches(
            listOf(input(), input(key = "subject", label = "Subject")),
            listOf(input(key = "subject", label = "Subject"), input())
        ))
    }

    @Test
    fun rejectsWhenAnInputKeyWasRemovedOrAdded() {
        assertFalse(NotificationReplyInputPolicy.matches(
            listOf(input(), input(key = "subject")), listOf(input())
        ))
        assertFalse(NotificationReplyInputPolicy.matches(
            listOf(input()), listOf(input(), input(key = "subject"))
        ))
    }

    @Test
    fun rejectsWhenFreeFormCapabilityChanges() {
        assertFalse(NotificationReplyInputPolicy.matches(
            listOf(input(freeForm = true)), listOf(input(freeForm = false))
        ))
    }

    @Test
    fun rejectsWhenChoicesOrLabelChange() {
        assertFalse(NotificationReplyInputPolicy.matches(
            listOf(input(choices = listOf("Yes", "No"))),
            listOf(input(choices = listOf("Yes", "Later")))
        ))
        assertFalse(NotificationReplyInputPolicy.matches(
            listOf(input(label = "Reply")), listOf(input(label = "Message"))
        ))
    }

    @Test
    fun rejectsWhenChoiceModeOrDataTypesChange() {
        assertFalse(NotificationReplyInputPolicy.matches(
            listOf(input(editMode = 0)), listOf(input(editMode = 1))
        ))
        assertFalse(NotificationReplyInputPolicy.matches(
            listOf(input(dataTypes = setOf("image/png"))),
            listOf(input(dataTypes = setOf("image/jpeg")))
        ))
    }

    @Test
    fun rejectsEmptyBlankOrDuplicateKeysOnEitherSide() {
        assertFalse(NotificationReplyInputPolicy.matches(emptyList(), emptyList()))
        assertFalse(NotificationReplyInputPolicy.matches(listOf(input(key = " ")), listOf(input(key = " "))))
        assertFalse(NotificationReplyInputPolicy.matches(listOf(input(), input()), listOf(input())))
        assertFalse(NotificationReplyInputPolicy.matches(listOf(input()), listOf(input(), input())))
        assertFalse(NotificationReplyInputPolicy.matches(listOf(input()), listOf(input(key = ""))))
    }
}
