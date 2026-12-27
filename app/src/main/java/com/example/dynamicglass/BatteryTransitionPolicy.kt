package com.example.dynamicglass

/** Detects only physical power-connection edges; charge/protection status changes are not plug events. */
internal object BatteryTransitionPolicy {
    enum class Transition { PLUGGED_IN, UNPLUGGED }

    fun transition(previousPluggedIn: Boolean?, nextPluggedIn: Boolean): Transition? {
        previousPluggedIn ?: return null
        if (previousPluggedIn == nextPluggedIn) return null
        return if (nextPluggedIn) Transition.PLUGGED_IN else Transition.UNPLUGGED
    }
}
