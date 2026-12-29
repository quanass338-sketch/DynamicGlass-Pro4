package com.example.dynamicglass

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LiveActivitySlotSchedulerTest {
    private fun snapshot(
        packageName: String,
        activityId: String = packageName,
        foreground: Boolean = false,
        completed: Boolean = false
    ) = LiveActivityStore.Snapshot(
        packageName = packageName,
        category = "实时活动",
        text = "状态更新",
        updatedAt = 1L,
        isForegroundContext = foreground,
        activityId = activityId,
        isCompleted = completed
    )

    @Test
    fun assignsFirstTwoCandidatesToIndependentSlots() {
        val first = snapshot("provider.one", foreground = true)
        val second = snapshot("provider.two")
        val third = snapshot("provider.three")

        val slots = LiveActivitySlotScheduler.resolve(listOf(first, second, third))

        assertEquals(first, slots.primary)
        assertEquals(second, slots.secondary)
    }

    @Test
    fun emptyCollectionProducesEmptySlots() {
        val slots = LiveActivitySlotScheduler.resolve(emptyList())

        assertNull(slots.primary)
        assertNull(slots.secondary)
    }

    @Test
    fun oneActivityLeavesSecondarySlotEmpty() {
        val only = snapshot("provider.one")

        val slots = LiveActivitySlotScheduler.resolve(listOf(only))

        assertEquals(only, slots.primary)
        assertNull(slots.secondary)
    }

    @Test
    fun duplicateActivityIdentityCannotOccupyBothSlots() {
        val first = snapshot("provider.one", activityId = "same-session")
        val duplicate = snapshot("provider.one", activityId = "same-session")
        val next = snapshot("provider.two")

        val slots = LiveActivitySlotScheduler.resolve(listOf(first, duplicate, next))

        assertEquals(first, slots.primary)
        assertEquals(next, slots.secondary)
    }

    @Test
    fun slotCountNeverExceedsTwo() {
        val candidates = (1..8).map { snapshot("provider.$it") }

        val slots = LiveActivitySlotScheduler.resolve(candidates)

        assertEquals(2, listOfNotNull(slots.primary, slots.secondary).size)
        assertEquals(candidates[0], slots.primary)
        assertEquals(candidates[1], slots.secondary)
    }


    @Test
    fun primaryProviderUpdatesDoNotChangeSecondaryAnimationIdentity() {
        val primaryBefore = snapshot("provider.one")
        val primaryAfter = primaryBefore.copy(updatedAt = 2L, isForegroundContext = true)
        val secondary = snapshot("provider.two")
        val beforeSlots = LiveActivitySlotScheduler.resolve(listOf(primaryBefore, secondary))
        val afterSlots = LiveActivitySlotScheduler.resolve(listOf(primaryAfter, secondary))
        val before = LiveActivitySlotTransitionPolicy.identity(beforeSlots.secondary)
        val after = LiveActivitySlotTransitionPolicy.identity(afterSlots.secondary)

        assertEquals(before, after)
        assertEquals("provider.two|provider.two|实时活动", after.activity)
    }

    @Test
    fun replacingSecondaryProviderChangesItsActivityAndStageIdentity() {
        val first = LiveActivitySlotTransitionPolicy.identity(snapshot("provider.two"))
        val replacement = LiveActivitySlotTransitionPolicy.identity(snapshot("provider.three"))

        org.junit.Assert.assertNotEquals(first.activity, replacement.activity)
        org.junit.Assert.assertNotEquals(first.stage, replacement.stage)
    }

    @Test
    fun payloadTimestampRefreshDoesNotRestartSecondaryStageAnimation() {
        val initial = snapshot("provider.two")
        val refreshed = initial.copy(updatedAt = 99L)
        val first = LiveActivitySlotTransitionPolicy.identity(initial)
        val next = LiveActivitySlotTransitionPolicy.identity(refreshed)

        assertEquals(first.activity, next.activity)
        assertEquals(first.stage, next.stage)
    }

    @Test
    fun emptySecondarySlotHasNoAnimationIdentity() {
        assertEquals(
            LiveActivitySlotAnimationIdentity(null, null),
            LiveActivitySlotTransitionPolicy.identity(null)
        )
    }

    @Test
    fun removedSecondaryActivityRequiresExitAnimation() {
        assertEquals(true, LiveActivitySlotTransitionPolicy.shouldAnimateExit(
            snapshot("provider.two"), null
        ))
    }

    @Test
    fun replacingSecondaryProviderRequiresExitAnimation() {
        assertEquals(true, LiveActivitySlotTransitionPolicy.shouldAnimateExit(
            snapshot("provider.two"), snapshot("provider.three")
        ))
    }

    @Test
    fun changedSecondaryStageRequiresExitAnimation() {
        val previous = snapshot("provider.two", activityId = "activity-2")
        val next = previous.copy(text = "配送状态已经改变", updatedAt = 2L)

        assertEquals(true, LiveActivitySlotTransitionPolicy.shouldAnimateExit(previous, next))
    }

    @Test
    fun timestampRefreshDoesNotRequireExitAnimation() {
        val previous = snapshot("provider.two")
        val next = previous.copy(updatedAt = 99L)

        assertEquals(false, LiveActivitySlotTransitionPolicy.shouldAnimateExit(previous, next))
    }

    @Test
    fun firstActivityDoesNotRequireExitAnimation() {
        assertEquals(false, LiveActivitySlotTransitionPolicy.shouldAnimateExit(
            null, snapshot("provider.two")
        ))
    }

    @Test
    fun expandedLayoutReservesSpaceForSecondaryActivity() {
        assertEquals(
            LiveActivitySlotLayoutPolicy.SECONDARY_ACTIVITY_HEIGHT_DP,
            LiveActivitySlotLayoutPolicy.expandedHeightDp(
                hasSecondaryActivity = true,
                noticeDetailProgress = 0f
            ),
            0.001f
        )
    }

    @Test
    fun singleActivityKeepsExistingExpandedHeightPolicy() {
        assertEquals(
            103f,
            LiveActivitySlotLayoutPolicy.expandedHeightDp(
                hasSecondaryActivity = false,
                noticeDetailProgress = 0.5f
            ),
            0.001f
        )
    }
}
