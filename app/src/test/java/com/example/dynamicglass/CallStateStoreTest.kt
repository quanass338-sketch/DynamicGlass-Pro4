package com.example.dynamicglass

import org.junit.Assert.assertEquals
import org.junit.Test

class CallStateStoreTest {
    @Test
    fun activeCallEndingProducesTransientEndedState() {
        assertEquals(
            CallStateStore.State.ENDED,
            CallStateStore.resolveObservedState(CallStateStore.State.RINGING, CallStateStore.State.IDLE)
        )
        assertEquals(
            CallStateStore.State.ENDED,
            CallStateStore.resolveObservedState(CallStateStore.State.OFFHOOK, CallStateStore.State.IDLE)
        )
    }

    @Test
    fun endedCallCanReturnToIdleAndReleaseSchedulerPriority() {
        assertEquals(
            CallStateStore.State.IDLE,
            CallStateStore.resolveObservedState(CallStateStore.State.ENDED, CallStateStore.State.IDLE)
        )
    }

    @Test
    fun idleAndNonEndingTransitionsRemainUnchanged() {
        assertEquals(
            CallStateStore.State.IDLE,
            CallStateStore.resolveObservedState(CallStateStore.State.IDLE, CallStateStore.State.IDLE)
        )
        assertEquals(
            CallStateStore.State.OFFHOOK,
            CallStateStore.resolveObservedState(CallStateStore.State.RINGING, CallStateStore.State.OFFHOOK)
        )
        assertEquals(
            CallStateStore.State.RINGING,
            CallStateStore.resolveObservedState(CallStateStore.State.IDLE, CallStateStore.State.RINGING)
        )
    }
}
