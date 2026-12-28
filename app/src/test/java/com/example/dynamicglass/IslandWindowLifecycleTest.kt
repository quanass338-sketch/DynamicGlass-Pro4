package com.example.dynamicglass

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class IslandWindowLifecycleTest {
    @Test
    fun registrationWithoutWindowEntersRegisteredPhase() {
        assertEquals(IslandWindowPhase.REGISTERED, IslandWindowLifecycle.afterRegister(false))
    }

    @Test
    fun registrationKeepsAnAlreadyAttachedWindowAttached() {
        assertEquals(IslandWindowPhase.ATTACHED, IslandWindowLifecycle.afterRegister(true))
    }

    @Test
    fun removingWindowKeepsLiveOwnerReadyForRecovery() {
        assertEquals(IslandWindowPhase.REGISTERED, IslandWindowLifecycle.afterRemove(true))
    }

    @Test
    fun removingWindowWithoutOwnerIsDetached() {
        assertEquals(IslandWindowPhase.DETACHED, IslandWindowLifecycle.afterRemove(false))
    }

    @Test
    fun recoveryRequiresOwnerAndMissingAttachedView() {
        assertTrue(IslandWindowLifecycle.shouldAttach(hasOwner = true, isViewAttached = false))
        assertFalse(IslandWindowLifecycle.shouldAttach(hasOwner = false, isViewAttached = false))
        assertFalse(IslandWindowLifecycle.shouldAttach(hasOwner = true, isViewAttached = true))
    }

    @Test
    fun detachAlwaysClearsLifecyclePhase() {
        assertEquals(IslandWindowPhase.DETACHED, IslandWindowLifecycle.afterDetach())
    }
}
