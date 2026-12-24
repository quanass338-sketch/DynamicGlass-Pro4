package com.example.dynamicglass

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import java.util.concurrent.CopyOnWriteArrayList

/**
 * In-process countdown timer based on elapsedRealtime, so wall-clock changes
 * do not alter the remaining duration. The owner UI/service controls lifecycle.
 */
object TimerStore {
    enum class State { IDLE, RUNNING, PAUSED, FINISHED }

    private val handler = Handler(Looper.getMainLooper())
    private val listeners = CopyOnWriteArrayList<() -> Unit>()
    @Volatile var state: State = State.IDLE
        private set
    @Volatile private var deadlineElapsed: Long = 0L
    @Volatile private var remainingWhenPaused: Long = 0L
    @Volatile var durationMs: Long = 0L
        private set

    private val ticker = object : Runnable {
        override fun run() {
            if (state != State.RUNNING) return
            if (remainingMs() <= 0L) {
                state = State.FINISHED
                remainingWhenPaused = 0L
                notifyListeners()
            } else {
                notifyListeners()
                handler.postDelayed(this, 250L)
            }
        }
    }

    fun addListener(listener: () -> Unit) {
        if (!listeners.contains(listener)) listeners.add(listener)
    }

    fun removeListener(listener: () -> Unit) { listeners.remove(listener) }

    private fun notifyListeners() {
        listeners.forEach { listener ->
            try { listener() } catch (_: Exception) { }
        }
    }

    fun setDuration(milliseconds: Long) {
        handler.removeCallbacks(ticker)
        durationMs = milliseconds.coerceIn(1_000L, 24L * 60L * 60L * 1000L)
        remainingWhenPaused = durationMs
        deadlineElapsed = 0L
        state = State.PAUSED
        notifyListeners()
    }

    fun start() {
        if (state != State.PAUSED || remainingWhenPaused <= 0L) return
        deadlineElapsed = safeAdd(SystemClock.elapsedRealtime(), remainingWhenPaused)
        state = State.RUNNING
        handler.removeCallbacks(ticker)
        handler.post(ticker)
        notifyListeners()
    }

    fun pause() {
        if (state != State.RUNNING) return
        remainingWhenPaused = remainingMs()
        handler.removeCallbacks(ticker)
        state = if (remainingWhenPaused > 0L) State.PAUSED else State.FINISHED
        notifyListeners()
    }

    fun toggle() {
        when (state) {
            State.RUNNING -> pause()
            State.PAUSED -> start()
            else -> Unit
        }
    }

    fun reset() {
        handler.removeCallbacks(ticker)
        state = State.IDLE
        durationMs = 0L
        remainingWhenPaused = 0L
        deadlineElapsed = 0L
        notifyListeners()
    }

    fun remainingMs(): Long = when (state) {
        State.RUNNING -> (deadlineElapsed - SystemClock.elapsedRealtime()).coerceAtLeast(0L)
        State.PAUSED -> remainingWhenPaused.coerceAtLeast(0L)
        else -> 0L
    }

    fun formattedRemaining(): String {
        val totalSeconds = (remainingMs() + 999L) / 1000L
        val hours = totalSeconds / 3600L
        val minutes = (totalSeconds % 3600L) / 60L
        val seconds = totalSeconds % 60L
        return if (hours > 0L) String.format("%d:%02d:%02d", hours, minutes, seconds)
            else String.format("%02d:%02d", minutes, seconds)
    }

    private fun safeAdd(a: Long, b: Long): Long =
        try { Math.addExact(a, b) } catch (_: ArithmeticException) { Long.MAX_VALUE }
}
