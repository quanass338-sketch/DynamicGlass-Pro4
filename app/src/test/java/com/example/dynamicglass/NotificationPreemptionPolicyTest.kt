package com.example.dynamicglass

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NotificationPreemptionPolicyTest {
    @Test
    fun higherPriorityNoticePreemptsInCombinedQueue() {
        assertTrue(
            NotificationPreemptionPolicy.shouldPreempt(
                selectedPriority = 2,
                highestPriority = 5,
                isGroupFiltered = false
            )
        )
    }

    @Test
    fun equalOrLowerPriorityDoesNotPreempt() {
        assertFalse(NotificationPreemptionPolicy.shouldPreempt(5, 5, false))
        assertFalse(NotificationPreemptionPolicy.shouldPreempt(5, 2, false))
    }

    @Test
    fun appGroupFilterPreventsCrossAppPreemption() {
        assertFalse(NotificationPreemptionPolicy.shouldPreempt(1, 5, true))
    }

    @Test
    fun missingSelectionOrQueueDoesNotPreempt() {
        assertFalse(NotificationPreemptionPolicy.shouldPreempt(null, 5, false))
        assertFalse(NotificationPreemptionPolicy.shouldPreempt(2, null, false))
    }
}
