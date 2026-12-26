package com.example.dynamicglass

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.telephony.TelephonyCallback
import android.telephony.TelephonyManager
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Minimal call-state observer. It intentionally does not request or read caller IDs,
 * phone numbers, contacts, or call audio.
 */
object CallStateStore {
    enum class State { IDLE, RINGING, OFFHOOK, ENDED }

    @Volatile
    var state: State = State.IDLE
        private set

    @Volatile
    var permissionGranted: Boolean = false
        private set

    private val listeners = CopyOnWriteArrayList<() -> Unit>()
    private val mainHandler = Handler(Looper.getMainLooper())
    private val finishEndedState = Runnable { update(State.IDLE) }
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
        mainHandler.removeCallbacks(finishEndedState)
        callStartedAtElapsedRealtime = 0L
        if (state != State.IDLE) {
            state = State.IDLE
            listeners.forEach { listener -> try { listener() } catch (_: Exception) { } }
        }
    }

    private fun update(next: State) {
        val resolved = CallStateTransitions.resolve(state, next)
        if (state == resolved) return
        mainHandler.removeCallbacks(finishEndedState)
        if (resolved == State.ENDED) {
            state = State.ENDED
            listeners.forEach { listener -> try { listener() } catch (_: Exception) { } }
            mainHandler.postDelayed(finishEndedState, 1800L)
            return
        }
        if (resolved == State.OFFHOOK && state != State.OFFHOOK) {
            callStartedAtElapsedRealtime = SystemClock.elapsedRealtime()
        } else if (resolved == State.IDLE) {
            callStartedAtElapsedRealtime = 0L
        }
        state = resolved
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
        State.ENDED -> "通话结束"
        State.IDLE -> "通话结束"
    }
}


/** Pure call-state transition policy, isolated from Android service initialization for unit tests. */
internal object CallStateTransitions {
    fun resolve(current: CallStateStore.State, observed: CallStateStore.State): CallStateStore.State =
        if (observed == CallStateStore.State.IDLE &&
            current != CallStateStore.State.IDLE &&
            current != CallStateStore.State.ENDED
        ) CallStateStore.State.ENDED else observed
}
