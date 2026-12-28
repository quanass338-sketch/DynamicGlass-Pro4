package com.example.dynamicglass

import org.junit.Assert.assertEquals
import org.junit.Test

class NoticeActionSelectionPolicyTest {
    @Test
    fun replyActionBeyondFirstTwoIsPrioritized() {
        assertEquals(
            listOf(2, 0),
            NoticeActionSelectionPolicy.selectIndices(
                requiresReply = listOf(false, false, true, false),
                maxActions = 2
            )
        )
    }

    @Test
    fun preservesOriginalOrderWithinReplyAndOrdinaryGroups() {
        assertEquals(
            listOf(1, 3),
            NoticeActionSelectionPolicy.selectIndices(
                requiresReply = listOf(false, true, false, true),
                maxActions = 2
            )
        )
    }

    @Test
    fun respectsLimitAndHandlesEmptyOrZeroLimit() {
        assertEquals(
            listOf(0),
            NoticeActionSelectionPolicy.selectIndices(listOf(true, true, false), 1)
        )
        assertEquals(emptyList<Int>(), NoticeActionSelectionPolicy.selectIndices(listOf(true), 0))
        assertEquals(emptyList<Int>(), NoticeActionSelectionPolicy.selectIndices(emptyList(), 2))
    }
}
