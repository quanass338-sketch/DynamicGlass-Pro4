package com.example.dynamicglass

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.audiofx.Visualizer
import android.util.Log
import kotlin.math.floor
import kotlin.math.sqrt

/**
 * Optional playback-mix spectrum capture. No PCM audio is stored or exposed.
 * The capture is active only while the user opted in and media is playing.
 */
class MediaVisualizerController(context: Context) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(GlassTheme.PREFS_NAME, Context.MODE_PRIVATE)

    @Volatile private var visualizer: Visualizer? = null
    @Volatile private var latestBars: FloatArray? = null

    @Synchronized
    fun startIfAllowed() {
        if (!prefs.getBoolean(PREF_ENABLED, false) ||
            appContext.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            stop()
            return
        }
        if (visualizer != null) return

        var created: Visualizer? = null
        try {
            created = Visualizer(0)
            val range = Visualizer.getCaptureSizeRange()
            val target = 512.coerceIn(range[0], range[1])
            val captureSize = Integer.highestOneBit(target).coerceAtLeast(range[0])
            check(created.setCaptureSize(captureSize) == Visualizer.SUCCESS) {
                "Visualizer setCaptureSize failed"
            }
            created.setScalingMode(Visualizer.SCALING_MODE_NORMALIZED)
            val rate = minOf(10_000, Visualizer.getMaxCaptureRate()).coerceAtLeast(1_000)
            val listener = object : Visualizer.OnDataCaptureListener {
                override fun onWaveFormDataCapture(visualizer: Visualizer?, waveform: ByteArray?, samplingRate: Int) = Unit

                override fun onFftDataCapture(source: Visualizer?, fft: ByteArray?, samplingRate: Int) {
                    if (source === visualizer && fft != null) {
                        latestBars = MediaFftReducer.reduce(fft)
                    }
                }
            }
            check(created.setDataCaptureListener(listener, rate, false, true) == Visualizer.SUCCESS) {
                "Visualizer callback registration failed"
            }
            check(created.setEnabled(true) == Visualizer.SUCCESS) {
                "Visualizer enable failed"
            }
            visualizer = created
        } catch (error: Exception) {
            Log.w(TAG, "Playback visualizer unavailable; using offline fallback", error)
            try { created?.enabled = false } catch (_: Exception) { }
            try { created?.release() } catch (_: Exception) { }
            visualizer = null
            latestBars = null
        }
    }

    fun snapshot(): FloatArray? = latestBars

    @Synchronized
    fun stop() {
        val current = visualizer
        visualizer = null
        latestBars = null
        if (current != null) {
            try { current.enabled = false } catch (_: Exception) { }
            try { current.release() } catch (error: Exception) {
                Log.w(TAG, "Visualizer release failed", error)
            }
        }
    }

    companion object {
        const val PREF_ENABLED = "media_visualizer_enabled"
        private const val TAG = "DynamicGlass-Visualizer"
    }
}

/** Converts Android's signed complex FFT byte layout into normalized visual bars. */
internal object MediaFftReducer {
    const val BAR_COUNT = 13

    fun reduce(fft: ByteArray, barCount: Int = BAR_COUNT): FloatArray {
        if (barCount <= 0) return FloatArray(0)
        // Android layout: DC at [0], Nyquist at [1], then (real, imaginary)
        // pairs at [2*k] and [2*k+1] for bins 1 until N/2.
        if (fft.size < 4 || fft.size % 2 != 0) return FloatArray(barCount)
        val binCount = fft.size / 2
        val maxBin = (binCount - 1).coerceAtLeast(1)
        return FloatArray(barCount) { band ->
            val startFraction = band.toDouble() / barCount
            val endFraction = (band + 1).toDouble() / barCount
            val start = floor(maxBin.toDouble().pow(startFraction)).toInt().coerceIn(1, maxBin)
            val end = floor(maxBin.toDouble().pow(endFraction)).toInt().coerceIn(start, maxBin)
            var sum = 0.0
            var count = 0
            for (bin in start..end) {
                val realIndex = bin * 2
                val imaginaryIndex = realIndex + 1
                if (imaginaryIndex >= fft.size) continue
                val real = fft[realIndex].toInt()
                val imaginary = fft[imaginaryIndex].toInt()
                sum += sqrt((real * real + imaginary * imaginary).toDouble())
                count++
            }
            if (count == 0) 0f else (sum / count / 181.0).toFloat().coerceIn(0f, 1f)
        }
    }

    private fun Double.pow(exponent: Double): Double = kotlin.math.exp(kotlin.math.ln(this.coerceAtLeast(1.0)) * exponent)
}
