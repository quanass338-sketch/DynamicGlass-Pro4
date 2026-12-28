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
}
