package com.example.dynamicglass.animation

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.AnimatedVectorDrawable
import android.view.View
import com.airbnb.lottie.LottieCompositionFactory
import com.airbnb.lottie.LottieDrawable
import com.airbnb.lottie.LottieProperty
import com.airbnb.lottie.SimpleColorFilter
import com.airbnb.lottie.model.KeyPath
import com.airbnb.lottie.value.LottieValueCallback
import com.example.dynamicglass.R
import com.example.dynamicglass.NotificationAnimationKind

/**
 * Owns local-only vector and Lottie motion used by the capsule.
 * Lottie compositions are parsed from res/raw and never fetched at runtime.
 * Playback is gated by host visibility and activity state to limit battery use.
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

    private val messageMotion by lazy { loadLottie(R.raw.dg_lottie_notification) }
    private val deliveryMotion by lazy { loadLottie(R.raw.dg_lottie_package) }
    private val navigationMotion by lazy { loadLottie(R.raw.dg_lottie_map_pin) }
    private val batteryMotion by lazy {
        loadLottie(R.raw.dg_lottie_battery_charging)?.apply {
            repeatCount = LottieDrawable.INFINITE
        }
    }

    private val rideMotion: AnimatedVectorDrawable? by lazy { loadVector(R.drawable.dg_avd_ride_motion) }
    private var activeNotificationKind: NotificationAnimationKind? = null

    private fun loadVector(resourceId: Int): AnimatedVectorDrawable? =
        (appContext.getDrawable(resourceId) as? AnimatedVectorDrawable)?.also { it.callback = host }

    private fun loadLottie(resourceId: Int): LottieDrawable? {
        val composition = LottieCompositionFactory.fromRawResSync(appContext, resourceId).value ?: return null
        return LottieDrawable().apply {
            setComposition(composition)
            repeatCount = 0
            addValueCallback(
                KeyPath("**"),
                LottieProperty.COLOR_FILTER,
                LottieValueCallback(SimpleColorFilter(Color.WHITE))
            )
            callback = host
        }
    }

    fun sync(callRinging: Boolean, otpActive: Boolean, attached: Boolean, paused: Boolean) {
        syncVector(callPulse, callRinging && attached && !paused)
        syncVector(otpPulse, otpActive && attached && !paused)
    }

    fun syncBattery(charging: Boolean, attached: Boolean, paused: Boolean) {
        val shouldRun = charging && attached && !paused
        val drawable = batteryMotion ?: return
        if (shouldRun) {
            if (!drawable.isAnimating) drawable.playAnimation()
        } else if (drawable.isAnimating) {
            drawable.cancelAnimation()
        }
    }

    fun syncNotification(kind: NotificationAnimationKind, active: Boolean, attached: Boolean, paused: Boolean) {
        val desiredKind = kind.takeIf {
            active && attached && !paused && it != NotificationAnimationKind.GENERIC
        }
        if (desiredKind == activeNotificationKind) return
        stopNotificationMotions()
        activeNotificationKind = desiredKind
        when (desiredKind) {
            NotificationAnimationKind.MESSAGE -> messageMotion?.playAnimation()
            NotificationAnimationKind.DELIVERY -> deliveryMotion?.playAnimation()
            NotificationAnimationKind.RIDE -> rideMotion?.start()
            NotificationAnimationKind.NAVIGATION -> navigationMotion?.playAnimation()
            else -> Unit
        }
    }

    private fun stopNotificationMotions() {
        messageMotion?.cancelAnimation()
        deliveryMotion?.cancelAnimation()
        rideMotion?.stop()
        navigationMotion?.cancelAnimation()
        activeNotificationKind = null
    }

    fun drawNotification(
        canvas: Canvas,
        kind: NotificationAnimationKind,
        centerX: Float,
        centerY: Float,
        size: Int
    ): Boolean {
        val lottie = when (kind) {
            NotificationAnimationKind.MESSAGE -> messageMotion
            NotificationAnimationKind.DELIVERY -> deliveryMotion
            NotificationAnimationKind.NAVIGATION -> navigationMotion
            else -> null
        }
        if (lottie?.isAnimating == true) {
            drawLottie(lottie, canvas, centerX, centerY, size)
            return true
        }
        val vector = if (kind == NotificationAnimationKind.RIDE) rideMotion else null
        return drawVector(vector, canvas, centerX, centerY, size)
    }

    fun drawBattery(canvas: Canvas, centerX: Float, centerY: Float, size: Int): Boolean {
        val drawable = batteryMotion ?: return false
        if (!drawable.isAnimating) return false
        drawLottie(drawable, canvas, centerX, centerY, size)
        return true
    }

    fun drawCall(canvas: Canvas, centerX: Float, centerY: Float, size: Int): Boolean =
        drawVector(callPulse, canvas, centerX, centerY, size)

    fun drawOtp(canvas: Canvas, centerX: Float, centerY: Float, size: Int): Boolean =
        drawVector(otpPulse, canvas, centerX, centerY, size)

    fun stopAll() {
        callPulse?.stop()
        otpPulse?.stop()
        stopNotificationMotions()
        batteryMotion?.cancelAnimation()
    }

    private fun syncVector(drawable: AnimatedVectorDrawable?, shouldRun: Boolean) {
        drawable ?: return
        if (shouldRun) {
            if (!drawable.isRunning) drawable.start()
        } else if (drawable.isRunning) {
            drawable.stop()
        }
    }

    private fun drawVector(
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

    private fun drawLottie(
        drawable: LottieDrawable,
        canvas: Canvas,
        centerX: Float,
        centerY: Float,
        size: Int
    ) {
        val save = canvas.save()
        val half = size / 2f
        canvas.translate(centerX - half, centerY - half)
        drawable.setBounds(0, 0, size, size)
        drawable.draw(canvas)
        canvas.restoreToCount(save)
    }
}
