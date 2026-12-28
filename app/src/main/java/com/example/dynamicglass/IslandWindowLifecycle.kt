package com.example.dynamicglass

/** Small, Android-free lifecycle model used by the window controller and JVM tests. */
internal enum class IslandWindowPhase {
    DETACHED,
    REGISTERED,
    ATTACHED
}

internal object IslandWindowLifecycle {
    fun afterRegister(isViewAttached: Boolean): IslandWindowPhase =
        if (isViewAttached) IslandWindowPhase.ATTACHED else IslandWindowPhase.REGISTERED

    fun afterAttach(): IslandWindowPhase = IslandWindowPhase.ATTACHED

    fun afterRemove(hasOwner: Boolean): IslandWindowPhase =
        if (hasOwner) IslandWindowPhase.REGISTERED else IslandWindowPhase.DETACHED

    fun afterDetach(): IslandWindowPhase = IslandWindowPhase.DETACHED

    fun shouldAttach(hasOwner: Boolean, isViewAttached: Boolean): Boolean =
        hasOwner && !isViewAttached
}
