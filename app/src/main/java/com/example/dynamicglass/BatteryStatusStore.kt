package com.example.dynamicglass

import android.content.Context
import android.content.Intent
import android.os.BatteryManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.math.abs

/** Process-wide battery snapshot shared by the foreground island and settings UI. */
data class BatterySnapshot(
    val levelPercent: Int,
    val charging: Boolean,
    val plugged: Int,
    val temperatureC: Float?,
    val voltageV: Float?,
    val powerW: Float?,
    val chargeTimeRemainingMs: Long?,
    val updatedAtMs: Long,
    val status: Int = BatteryManager.BATTERY_STATUS_UNKNOWN
) {
    val pluggedIn: Boolean get() = plugged != 0
    val fullyCharged: Boolean get() = status == BatteryManager.BATTERY_STATUS_FULL

    fun detailLabel(): String {
        val state = when {
            fullyCharged -> "已充满"
            charging -> "充电中"
            pluggedIn -> "充电保护 / 已暂停"
            else -> "未充电"
        }
        val temperature = temperatureC?.let { " · ${"%.1f".format(it)}℃" }.orEmpty()
        val power = powerW?.let { " · ${"%.1f".format(it)}W" }.orEmpty()
        return "$state · $levelPercent%$power$temperature"
    }
}

object BatteryStatusStore {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val listeners = CopyOnWriteArrayList<() -> Unit>()

    @Volatile
    private var current: BatterySnapshot? = null

    fun snapshot(): BatterySnapshot? = current

    fun addListener(listener: () -> Unit) {
        if (!listeners.contains(listener)) listeners.add(listener)
    }

    fun removeListener(listener: () -> Unit) {
        listeners.remove(listener)
    }

    fun update(context: Context, intent: Intent?) {
        if (intent?.action != Intent.ACTION_BATTERY_CHANGED) return
        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
        if (level < 0 || scale <= 0) return

        val percent = ((level * 100f) / scale).toInt().coerceIn(0, 100)
        val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, BatteryManager.BATTERY_STATUS_UNKNOWN)
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL
        val plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)
        val rawTemperature = intent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE)
        val rawVoltage = intent.getIntExtra(BatteryManager.EXTRA_VOLTAGE, -1)
        val temperature = if (rawTemperature != Int.MIN_VALUE) rawTemperature / 10f else null
        val voltage = if (rawVoltage > 0) rawVoltage / 1000f else null

        val manager = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
        val currentMicroAmps = try {
            manager?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW) ?: Int.MIN_VALUE
        } catch (_: Exception) {
            Int.MIN_VALUE
        }
        val power = if (voltage != null && currentMicroAmps != Int.MIN_VALUE) {
            (voltage * abs(currentMicroAmps.toLong()).toDouble() / 1_000_000.0).toFloat()
                .takeIf { it.isFinite() && it in 0f..100f }
        } else null

        val remaining = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && charging) {
            try { manager?.computeChargeTimeRemaining()?.takeIf { it >= 0L } }
            catch (_: Exception) { null }
        } else null

        val next = BatterySnapshot(
            levelPercent = percent,
            charging = charging,
            plugged = plugged,
            temperatureC = temperature,
            voltageV = voltage,
            powerW = power,
            chargeTimeRemainingMs = remaining,
            updatedAtMs = System.currentTimeMillis(),
            status = status
        )
        val previous = current
        // Keep the freshest snapshot for settings/details, but avoid waking every
        // presentation listener for noisy battery telemetry that cannot be seen.
        current = next
        if (previous == null || hasMeaningfulBatteryChange(previous, next)) {
            mainHandler.post { listeners.forEach { listener -> runCatching { listener() } } }
        }
    }

}

internal fun hasMeaningfulBatteryChange(previous: BatterySnapshot, next: BatterySnapshot): Boolean {
    fun floatChanged(a: Float?, b: Float?, threshold: Float): Boolean {
        if (a == null || b == null) return a != b
        return !a.isFinite() || !b.isFinite() || abs(a - b) >= threshold
    }

    fun timeChanged(a: Long?, b: Long?): Boolean {
        if (a == null || b == null) return a != b
        return abs(a - b) >= 60_000L
    }

    return previous.levelPercent != next.levelPercent ||
        previous.status != next.status ||
        previous.charging != next.charging ||
        previous.plugged != next.plugged ||
        floatChanged(previous.temperatureC, next.temperatureC, 0.5f) ||
        floatChanged(previous.voltageV, next.voltageV, 0.05f) ||
        floatChanged(previous.powerW, next.powerW, 0.5f) ||
        timeChanged(previous.chargeTimeRemainingMs, next.chargeTimeRemainingMs)
}
