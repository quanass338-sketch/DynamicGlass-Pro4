package com.example.dynamicglass

import org.junit.Assert.assertEquals
import org.junit.Test

class CallStateStoreTest {
    @Test
    fun activeCallEndingProducesTransientEndedState() {
        assertEquals(
            CallStateStore.State.ENDED,
            CallStateTransitions.resolve(CallStateStore.State.RINGING, CallStateStore.State.IDLE)
        )
        assertEquals(
            CallStateStore.State.ENDED,
            CallStateTransitions.resolve(CallStateStore.State.OFFHOOK, CallStateStore.State.IDLE)
        )
    }

    @Test
    fun endedCallCanReturnToIdleAndReleaseSchedulerPriority() {
        assertEquals(
            CallStateStore.State.IDLE,
            CallStateTransitions.resolve(CallStateStore.State.ENDED, CallStateStore.State.IDLE)
        )
    }

    @Test
    fun idleAndNonEndingTransitionsRemainUnchanged() {
        assertEquals(
            CallStateStore.State.IDLE,
            CallStateTransitions.resolve(CallStateStore.State.IDLE, CallStateStore.State.IDLE)
        )
        assertEquals(
            CallStateStore.State.OFFHOOK,
            CallStateTransitions.resolve(CallStateStore.State.RINGING, CallStateStore.State.OFFHOOK)
        )
        assertEquals(
            CallStateStore.State.RINGING,
            CallStateTransitions.resolve(CallStateStore.State.IDLE, CallStateStore.State.RINGING)
        )
    }
}
