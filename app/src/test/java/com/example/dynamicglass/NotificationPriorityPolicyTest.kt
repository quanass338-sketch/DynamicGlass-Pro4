package com.example.dynamicglass

import org.junit.Assert.assertEquals
import org.junit.Test

class NotificationPriorityPolicyTest {
    @Test
    fun channelImportanceUsesComparableRank() {
        assertEquals(0, NotificationPriorityPolicy.fromChannelImportance(0, 2))
        assertEquals(1, NotificationPriorityPolicy.fromChannelImportance(1, 2))
        assertEquals(2, NotificationPriorityPolicy.fromChannelImportance(2, 2))
        assertEquals(3, NotificationPriorityPolicy.fromChannelImportance(3, -2))
        assertEquals(4, NotificationPriorityPolicy.fromChannelImportance(4, -2))
        assertEquals(5, NotificationPriorityPolicy.fromChannelImportance(5, -2))
    }

    @Test
    fun legacyPriorityMapsToEquivalentChannelRank() {
        assertEquals(1, NotificationPriorityPolicy.fromLegacyPriority(-2))
        assertEquals(2, NotificationPriorityPolicy.fromLegacyPriority(-1))
        assertEquals(3, NotificationPriorityPolicy.fromLegacyPriority(0))
        assertEquals(4, NotificationPriorityPolicy.fromLegacyPriority(1))
        assertEquals(5, NotificationPriorityPolicy.fromLegacyPriority(2))
    }

    @Test
    fun missingOrUnknownChannelImportanceFallsBackToLegacyPriority() {
        assertEquals(5, NotificationPriorityPolicy.fromChannelImportance(null, 2))
        assertEquals(4, NotificationPriorityPolicy.fromChannelImportance(-1000, 1))
        assertEquals(3, NotificationPriorityPolicy.fromChannelImportance(99, 0))
    }

    @Test
    fun unknownLegacyPriorityUsesDefaultRank() {
        assertEquals(3, NotificationPriorityPolicy.fromLegacyPriority(99))
    }
}
