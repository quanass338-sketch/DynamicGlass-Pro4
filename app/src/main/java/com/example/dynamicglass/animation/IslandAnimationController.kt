package com.example.dynamicglass.animation

import android.content.Context
import android.graphics.Canvas
import android.graphics.drawable.AnimatedVectorDrawable
import android.view.View
import com.example.dynamicglass.R
import com.example.dynamicglass.NotificationAnimationKind

/**
 * Owns packaged AnimatedVectorDrawable assets used by the capsule.
 *
 * Animation playback is gated by the host view lifecycle and current activity
 * state so detached/paused overlays do not keep drawable animators running.
 */
class IslandAnimationController(
    private val appContext: Context,
    private val host: View
) {
    private val callPulse: AnimatedVectorDrawable? by lazy {
        (appContext.getDrawable(R.drawable.dg_avd_call_pulse) as? AnimatedVectorDrawable)
            ?.also { it.callback = host }
    }

    private val otpPulse: AnimatedVectorDrawable? by lazy {
        (appContext.getDrawable(R.drawable.dg_avd_otp_pulse) as? AnimatedVectorDrawable)
            ?.also { it.callback = host }
    }

    private val messageMotion: AnimatedVectorDrawable? by lazy { load(R.drawable.dg_avd_message_motion) }
    private val deliveryMotion: AnimatedVectorDrawable? by lazy { load(R.drawable.dg_avd_delivery_motion) }
    private val rideMotion: AnimatedVectorDrawable? by lazy { load(R.drawable.dg_avd_ride_motion) }
    private val navigationMotion: AnimatedVectorDrawable? by lazy { load(R.drawable.dg_avd_navigation_motion) }
    private var activeNotificationKind: NotificationAnimationKind? = null

    private fun load(resourceId: Int): AnimatedVectorDrawable? =
        (appContext.getDrawable(resourceId) as? AnimatedVectorDrawable)?.also { it.callback = host }

    fun sync(callRinging: Boolean, otpActive: Boolean, attached: Boolean, paused: Boolean) {
        syncDrawable(callPulse, callRinging && attached && !paused)
        syncDrawable(otpPulse, otpActive && attached && !paused)
    }

    fun syncNotification(kind: NotificationAnimationKind, active: Boolean, attached: Boolean, paused: Boolean) {
        val desiredKind = kind.takeIf { active && attached && !paused && it != NotificationAnimationKind.GENERIC }
        // Do not restart a completed one-shot animation on every notification update.
        if (desiredKind == activeNotificationKind) return
        stopNotificationMotions()
        activeNotificationKind = desiredKind
        when (desiredKind) {
            NotificationAnimationKind.MESSAGE -> messageMotion?.start()
            NotificationAnimationKind.DELIVERY -> deliveryMotion?.start()
            NotificationAnimationKind.RIDE -> rideMotion?.start()
            NotificationAnimationKind.NAVIGATION -> navigationMotion?.start()
            else -> Unit
        }
    }

    private fun stopNotificationMotions() {
        messageMotion?.stop()
        deliveryMotion?.stop()
        rideMotion?.stop()
        navigationMotion?.stop()
        activeNotificationKind = null
    }

    fun drawNotification(canvas: Canvas, kind: NotificationAnimationKind, centerX: Float, centerY: Float, size: Int): Boolean {
        val drawable = when (kind) {
            NotificationAnimationKind.MESSAGE -> messageMotion
            NotificationAnimationKind.DELIVERY -> deliveryMotion
            NotificationAnimationKind.RIDE -> rideMotion
            NotificationAnimationKind.NAVIGATION -> navigationMotion
            NotificationAnimationKind.GENERIC -> null
        }
        return draw(drawable, canvas, centerX, centerY, size)
    }

    fun drawCall(canvas: Canvas, centerX: Float, centerY: Float, size: Int): Boolean =
        draw(callPulse, canvas, centerX, centerY, size)

    fun drawOtp(canvas: Canvas, centerX: Float, centerY: Float, size: Int): Boolean =
        draw(otpPulse, canvas, centerX, centerY, size)

    fun stopAll() {
        callPulse?.stop()
        otpPulse?.stop()
        messageMotion?.stop()
        deliveryMotion?.stop()
        rideMotion?.stop()
        navigationMotion?.stop()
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
