package com.example.dynamicglass

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NotificationReplyCapabilityPolicyTest {
    private fun input(
        key: String,
        freeform: Boolean = false,
        choices: List<String> = emptyList(),
        dataTypes: Set<String> = emptySet()
    ) = NotificationReplyInputDescriptor(
        resultKey = key,
        allowFreeFormInput = freeform,
        choices = choices,
        label = null,
        editChoicesBeforeSending = -1,
        allowedDataTypes = dataTypes
    )

    @Test
    fun dataOnlyAttachmentInputIsRejected() {
        assertTrue(
            NotificationReplyCapabilityPolicy.hasUnsupportedDataOnlyInput(
                listOf(input("attachment", dataTypes = setOf("image/*")))
            )
        )
    }

    @Test
    fun mixedTextAndAttachmentInputsAreRejectedAsAWhole() {
        assertTrue(
            NotificationReplyCapabilityPolicy.hasUnsupportedDataOnlyInput(
                listOf(
                    input("message", freeform = true),
                    input("attachment", dataTypes = setOf("image/*"))
                )
            )
        )
    }

    @Test
    fun textInputWithDeclaredDataTypesRemainsUsable() {
        assertFalse(
            NotificationReplyCapabilityPolicy.hasUnsupportedDataOnlyInput(
                listOf(input("message", freeform = true, dataTypes = setOf("image/*")))
            )
        )
    }

    @Test
    fun choiceOnlyTextInputRemainsUsable() {
        assertFalse(
            NotificationReplyCapabilityPolicy.hasUnsupportedDataOnlyInput(
                listOf(input("reply", choices = listOf("Yes", "No")))
            )
        )
    }
}
