package com.example.dynamicglass

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaSeekStateTest {

    @Test
    fun rapidSeeksKeepLatestTarget() {
        val state = MediaSeekState()
        state.issue(10_000L, 1_000L)
        state.issue(25_000L, 1_050L)

        val result = state.resolve(8_000L, 1_060L, 1_100L, false, 1f)

        assertEquals(25_000L, result.positionMs)
        assertEquals(1_100L, result.updateTimeMs)
    }

    @Test
    fun stalePlaybackCallbackDoesNotOverwritePendingSeek() {
        val state = MediaSeekState()
        state.issue(60_000L, 5_000L)

        val result = state.resolve(12_000L, 4_900L, 5_300L, false, 1f)

        assertEquals(60_000L, result.positionMs)
    }

    @Test
    fun expiredProtectionWindowAcceptsSystemPosition() {
        val state = MediaSeekState()
        state.issue(60_000L, 5_000L)

        val result = state.resolve(62_000L, 6_900L, 6_801L, true, 1f)

        assertEquals(62_000L, result.positionMs)
        assertEquals(6_900L, result.updateTimeMs)
        assertFalse(state.hasPending())
    }

    @Test
    fun playingPositionAdvancesAtPlaybackSpeed() {
        val state = MediaSeekState()
        state.issue(20_000L, 1_000L)

        val result = state.resolve(0L, 0L, 1_500L, true, 1.5f)

        assertEquals(20_750L, result.positionMs)
    }

    @Test
    fun pausedPositionDoesNotAdvance() {
        val state = MediaSeekState()
        state.issue(20_000L, 1_000L)

        val result = state.resolve(0L, 0L, 1_500L, false, 2f)

        assertEquals(20_000L, result.positionMs)
    }

    @Test
    fun clearRemovesPendingSeekAfterFailureOrSessionChange() {
        val state = MediaSeekState()
        state.issue(40_000L, 1_000L)

        state.clear()

        val result = state.resolve(3_000L, 2_000L, 2_100L, false, 1f)
        assertEquals(3_000L, result.positionMs)
        assertFalse(state.hasPending())
    }

    @Test
    fun cancelRestoresConfirmedPositionAndClearsPendingSeek() {
        val state = MediaSeekState()
        state.issue(90_000L, 1_000L)

        val rollback = state.cancel(12_345L, 950L)

        assertEquals(12_345L, rollback.positionMs)
        assertEquals(950L, rollback.updateTimeMs)
        assertFalse(state.hasPending())
    }

    @Test
    fun protectionWindowIncludesExactBoundary() {
        val state = MediaSeekState()
        state.issue(30_000L, 2_000L)

        val result = state.resolve(5_000L, 3_000L, 3_800L, false, 1f)

        assertEquals(30_000L, result.positionMs)
        assertTrue(state.hasPending())
    }

    @Test
    fun invalidPlaybackSpeedDoesNotAdvancePendingPosition() {
        val state = MediaSeekState()
        state.issue(30_000L, 2_000L)

        val result = state.resolve(5_000L, 2_000L, 2_500L, true, Float.NaN)

        assertEquals(30_000L, result.positionMs)
    }

    @Test
    fun playbackAdvanceSaturatesInsteadOfOverflowing() {
        val state = MediaSeekState()
        state.issue(Long.MAX_VALUE - 10L, 1_000L)

        val result = state.resolve(0L, 0L, 1_500L, true, 4f)

        assertEquals(Long.MAX_VALUE, result.positionMs)
    }

    @Test
    fun pendingSeekCanBeExplicitlyReset() {
        val state = MediaSeekState()
        state.issue(40_000L, 1_000L)

        assertTrue(state.hasPending())
        state.clear()
        assertFalse(state.hasPending())
    }
}
