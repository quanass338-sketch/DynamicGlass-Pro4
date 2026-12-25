package com.example.dynamicglass

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.SystemClock
import android.telephony.TelephonyCallback
import android.telephony.TelephonyManager
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Minimal call-state observer. It intentionally does not request or read caller IDs,
 * phone numbers, contacts, or call audio.
 */
object CallStateStore {
    enum class State { IDLE, RINGING, OFFHOOK }

    @Volatile
    var state: State = State.IDLE
        private set

    @Volatile
    var permissionGranted: Boolean = false
        private set

    private val listeners = CopyOnWriteArrayList<() -> Unit>()
    private var telephonyManager: TelephonyManager? = null
    private var callback: TelephonyCallback? = null
    @Volatile private var callStartedAtElapsedRealtime: Long = 0L

    fun addListener(listener: () -> Unit) {
        if (!listeners.contains(listener)) listeners.add(listener)
    }

    fun removeListener(listener: () -> Unit) {
        listeners.remove(listener)
    }

    @Synchronized
    fun start(context: Context): Boolean {
        val app = context.applicationContext
        if (app.checkSelfPermission(Manifest.permission.READ_PHONE_STATE) != PackageManager.PERMISSION_GRANTED) {
            permissionGranted = false
            return false
        }
        if (callback != null) return true
        return try {
            val manager = app.getSystemService(Context.TELEPHONY_SERVICE) as TelephonyManager
            val listener = object : TelephonyCallback(), TelephonyCallback.CallStateListener {
                override fun onCallStateChanged(callState: Int) {
                    val next = when (callState) {
                        TelephonyManager.CALL_STATE_RINGING -> State.RINGING
                        TelephonyManager.CALL_STATE_OFFHOOK -> State.OFFHOOK
                        else -> State.IDLE
                    }
                    update(next)
                }
            }
            manager.registerTelephonyCallback(app.mainExecutor, listener)
            telephonyManager = manager
            callback = listener
            permissionGranted = true
            true
        } catch (_: SecurityException) {
            permissionGranted = false
            false
        } catch (_: Exception) {
            permissionGranted = false
            false
        }
    }

    @Synchronized
    fun stop() {
        val manager = telephonyManager
        val listener = callback
        if (manager != null && listener != null) {
            try { manager.unregisterTelephonyCallback(listener) } catch (_: Exception) { }
        }
        telephonyManager = null
        callback = null
        permissionGranted = false
        update(State.IDLE)
    }

    private fun update(next: State) {
        if (state == next) return
        if (next == State.OFFHOOK && state != State.OFFHOOK) {
            callStartedAtElapsedRealtime = SystemClock.elapsedRealtime()
        } else if (next == State.IDLE) {
            callStartedAtElapsedRealtime = 0L
        }
        state = next
        listeners.forEach { listener -> try { listener() } catch (_: Exception) { } }
    }

    fun durationLabel(): String {
        if (state != State.OFFHOOK || callStartedAtElapsedRealtime <= 0L) return "00:00"
        val seconds = ((SystemClock.elapsedRealtime() - callStartedAtElapsedRealtime).coerceAtLeast(0L) / 1000L)
        val hours = seconds / 3600L
        val minutes = (seconds % 3600L) / 60L
        val remainder = seconds % 60L
        return if (hours > 0L) "%d:%02d:%02d".format(hours, minutes, remainder)
        else "%02d:%02d".format(minutes, remainder)
    }

    fun displayLabel(): String = when (state) {
        State.RINGING -> "来电中"
        State.OFFHOOK -> "通话中"
        State.IDLE -> "通话结束"
    }
}
