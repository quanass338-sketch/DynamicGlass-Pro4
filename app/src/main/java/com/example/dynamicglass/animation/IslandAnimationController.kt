package com.example.dynamicglass.animation

import android.content.Context
import android.graphics.Canvas
import android.graphics.drawable.AnimatedVectorDrawable
import android.view.View
import com.example.dynamicglass.R

/**
 * Owns packaged AnimatedVectorDrawable assets used by the capsule.
 *
 * Animation playback is gated by the host view lifecycle and current activity
 * state so detached/paused overlays do not keep drawable animators running.
 */
class IslandAnimationController(
    context: Context,
    private val host: View
) {
    private val callPulse: AnimatedVectorDrawable? by lazy {
        (context.getDrawable(R.drawable.dg_avd_call_pulse) as? AnimatedVectorDrawable)
            ?.also { it.callback = host }
    }

    private val otpPulse: AnimatedVectorDrawable? by lazy {
        (context.getDrawable(R.drawable.dg_avd_otp_pulse) as? AnimatedVectorDrawable)
            ?.also { it.callback = host }
    }

    fun sync(callRinging: Boolean, otpActive: Boolean, attached: Boolean, paused: Boolean) {
        syncDrawable(callPulse, callRinging && attached && !paused)
        syncDrawable(otpPulse, otpActive && attached && !paused)
    }

    fun drawCall(canvas: Canvas, centerX: Float, centerY: Float, size: Int): Boolean =
        draw(callPulse, canvas, centerX, centerY, size)

    fun drawOtp(canvas: Canvas, centerX: Float, centerY: Float, size: Int): Boolean =
        draw(otpPulse, canvas, centerX, centerY, size)

    fun stopAll() {
        callPulse?.stop()
        otpPulse?.stop()
    }

    private fun syncDrawable(drawable: AnimatedVectorDrawable?, shouldRun: Boolean) {
        drawable ?: return
        if (shouldRun) {
            if (!drawable.isRunning) drawable.start()
        } else if (drawable.isRunning) {
            drawable.stop()
        }
    }

    private fun draw(
        drawable: AnimatedVectorDrawable?,
        canvas: Canvas,
        centerX: Float,
        centerY: Float,
        size: Int
    ): Boolean {
        drawable ?: return false
        val half = size / 2f
        drawable.setBounds(
            (centerX - half).toInt(),
            (centerY - half).toInt(),
            (centerX + half).toInt(),
            (centerY + half).toInt()
        )
        drawable.draw(canvas)
        return true
    }
}
