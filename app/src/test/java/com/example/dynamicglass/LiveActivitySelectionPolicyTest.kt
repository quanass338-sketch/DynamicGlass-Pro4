package com.example.dynamicglass

import org.junit.Assert.assertEquals
import org.junit.Test

class LiveActivitySelectionPolicyTest {
    @Test
    fun keepsSelectionWhenQueueOrderChanges() {
        assertEquals("ride", LiveActivitySelectionPolicy.resolve("ride", listOf("nav", "ride", "music")))
    }

    @Test
    fun removedSelectionFallsBackToHighestPriorityRemainingActivity() {
        assertEquals("nav", LiveActivitySelectionPolicy.resolve("delivery", listOf("nav", "ride")))
    }

    @Test
    fun emptyQueueClearsSelection() {
        assertEquals(null, LiveActivitySelectionPolicy.resolve("nav", emptyList()))
    }

    @Test
    fun firstActivityIsSelectedWhenThereWasNoPreviousSelection() {
        assertEquals("nav", LiveActivitySelectionPolicy.resolve(null, listOf("nav", "music")))
    }
}
