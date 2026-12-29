package com.example.dynamicglass

import org.junit.Assert.assertEquals
import org.junit.Test

class NotificationReplyPayloadPolicyTest {
    @Test
    fun acceptsOnlyDeclaredRemoteInputKeys() {
        assertEquals(
            mapOf("text" to "hello"),
            NotificationReplyPayloadPolicy.acceptedValues(
                validResultKeys = setOf("text"),
                values = mapOf("text" to "hello", "unexpected" to "ignored")
            )
        )
    }

    @Test
    fun dropsEmptyValuesButKeepsEveryPopulatedInput() {
        assertEquals(
            mapOf("title" to "Meeting", "body" to "At 3 PM"),
            NotificationReplyPayloadPolicy.acceptedValues(
                validResultKeys = setOf("title", "body"),
                values = mapOf("title" to "Meeting", "body" to "At 3 PM", "empty" to "")
            )
        )
    }

    @Test
    fun rejectsPayloadWhenNoSupportedValueWasProvided() {
        assertEquals(
            emptyMap<String, CharSequence>(),
            NotificationReplyPayloadPolicy.acceptedValues(
                validResultKeys = setOf("text"),
                values = mapOf("text" to "")
            )
        )
    }
    @Test
    fun rejectsWhitespaceOnlyValuesAndNormalizesSurroundingWhitespace() {
        assertEquals(
            mapOf("text" to "hello"),
            NotificationReplyPayloadPolicy.acceptedValues(
                validResultKeys = setOf("text", "blank"),
                values = mapOf("text" to "  hello  ", "blank" to "   \n\t")
            )
        )
    }

    @Test
    fun rejectsBlankDeclaredKeysAndEmptyContracts() {
        assertEquals(
            emptyMap<String, CharSequence>(),
            NotificationReplyPayloadPolicy.acceptedValues(
                validResultKeys = setOf(" "),
                values = mapOf(" " to "hello")
            )
        )
        assertEquals(
            emptyMap<String, CharSequence>(),
            NotificationReplyPayloadPolicy.acceptedValues(
                validResultKeys = emptySet(),
                values = mapOf("text" to "hello")
            )
        )
    }

}
