package com.example.dynamicglass

import kotlin.math.abs

/**
 * Small frame-rate-independent-in-practice damped spring for capsule morph progress.
 *
 * Retargeting preserves velocity, so reversing an in-flight expansion does not restart
 * from an artificial zero-velocity state. The integrator uses bounded substeps to remain
 * stable after delayed frames and runs only while the value is moving.
 */
internal class IslandSpring(
    initialValue: Float = 0f,
    private val stiffness: Float = 360f,
    private val damping: Float = 30f,
    private val positionEpsilon: Float = 0.0015f,
    private val velocityEpsilon: Float = 0.015f
) {
    var value: Float = initialValue
        private set
    var target: Float = initialValue
        private set
    private var velocity: Float = 0f

    val isAtRest: Boolean
        get() = abs(value - target) <= positionEpsilon && abs(velocity) <= velocityEpsilon

    fun animateTo(newTarget: Float) {
        target = newTarget.coerceIn(0f, 1f)
    }

    fun step(deltaSeconds: Float): Boolean {
        if (isAtRest) {
            value = target
            velocity = 0f
            return false
        }
        var remaining = deltaSeconds.coerceIn(0f, 0.064f)
        while (remaining > 0f) {
            val dt = minOf(remaining, 1f / 120f)
            val acceleration = (target - value) * stiffness - velocity * damping
            velocity += acceleration * dt
            value = (value + velocity * dt).coerceIn(-0.08f, 1.08f)
            remaining -= dt
        }
        if (isAtRest) {
            value = target
            velocity = 0f
            return false
        }
        return true
    }
}
