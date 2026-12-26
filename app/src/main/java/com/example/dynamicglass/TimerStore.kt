package com.example.dynamicglass

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Countdown uses elapsedRealtime while the process is alive and a persisted
 * wall-clock deadline to recover after process death or device reboot.
 */
object TimerStore {
    enum class State { IDLE, RUNNING, PAUSED, FINISHED }

    private const val PREFS = "dynamic_glass_timer"
    private const val KEY_STATE = "state"
    private const val KEY_DURATION = "duration"
    private const val KEY_REMAINING = "remaining"
    private const val KEY_DEADLINE_WALL = "deadline_wall"
    private const val CHANNEL_ID = "dynamic_glass_timer"
    private const val NOTIFICATION_ID = 7102
    const val ACTION_FINISH = "com.example.dynamicglass.action.TIMER_FINISH"

    private val handler = Handler(Looper.getMainLooper())
    private val listeners = CopyOnWriteArrayList<() -> Unit>()
    @Volatile private var appContext: Context? = null
    @Volatile var state: State = State.IDLE
        private set
    @Volatile private var deadlineElapsed: Long = 0L
    @Volatile private var deadlineWall: Long = 0L
    @Volatile private var remainingWhenPaused: Long = 0L
    @Volatile var durationMs: Long = 0L
        private set

    private val ticker = object : Runnable {
        override fun run() {
            if (state != State.RUNNING) return
            if (remainingMs() <= 0L) {
                finishAndNotify()
            } else {
                notifyListeners()
                handler.postDelayed(this, 250L)
            }
        }
    }

    /** Must be called from application entry points before reading timer state. */
    @Synchronized
    fun initialize(context: Context) {
        val app = context.applicationContext
        appContext = app
        createNotificationChannel(app)
        val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val storedState = runCatching { State.valueOf(prefs.getString(KEY_STATE, State.IDLE.name) ?: State.IDLE.name) }
            .getOrDefault(State.IDLE)
        durationMs = prefs.getLong(KEY_DURATION, 0L).coerceIn(0L, MAX_DURATION)
        when (storedState) {
            State.RUNNING -> {
                deadlineWall = prefs.getLong(KEY_DEADLINE_WALL, 0L)
                val remaining = (deadlineWall - System.currentTimeMillis()).coerceAtLeast(0L)
                if (deadlineWall <= 0L || remaining == 0L) {
                    state = State.FINISHED
                    remainingWhenPaused = 0L
                    cancelAlarm(app)
                    persist()
                    if (deadlineWall > 0L) showFinishedNotification(app)
                } else {
                    remainingWhenPaused = remaining
                    startInternal(app, remaining)
                }
            }
            State.PAUSED -> {
                state = State.PAUSED
                remainingWhenPaused = prefs.getLong(KEY_REMAINING, durationMs).coerceIn(0L, MAX_DURATION)
                deadlineWall = 0L
                cancelAlarm(app)
            }
            else -> {
                state = storedState
                remainingWhenPaused = 0L
                deadlineWall = 0L
                cancelAlarm(app)
            }
        }
        notifyListeners()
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

    @Synchronized
    fun setDuration(milliseconds: Long) {
        val app = appContext
        handler.removeCallbacks(ticker)
        if (app != null) cancelAlarm(app)
        durationMs = milliseconds.coerceIn(1_000L, MAX_DURATION)
        remainingWhenPaused = durationMs
        deadlineElapsed = 0L
        deadlineWall = 0L
        state = State.PAUSED
        persist()
        notifyListeners()
    }

    @Synchronized
    fun start() {
        if (state != State.PAUSED || remainingWhenPaused <= 0L) return
        val app = appContext
        if (app != null) startInternal(app, remainingWhenPaused)
        else {
            deadlineElapsed = safeAdd(SystemClock.elapsedRealtime(), remainingWhenPaused)
            deadlineWall = safeAdd(System.currentTimeMillis(), remainingWhenPaused)
            state = State.RUNNING
            handler.removeCallbacks(ticker)
            handler.post(ticker)
            notifyListeners()
        }
    }

    private fun startInternal(context: Context, remaining: Long) {
        remainingWhenPaused = remaining.coerceIn(1L, MAX_DURATION)
        deadlineElapsed = safeAdd(SystemClock.elapsedRealtime(), remainingWhenPaused)
        deadlineWall = safeAdd(System.currentTimeMillis(), remainingWhenPaused)
        state = State.RUNNING
        persist()
        scheduleAlarm(context, deadlineWall)
        handler.removeCallbacks(ticker)
        handler.post(ticker)
        notifyListeners()
    }

    @Synchronized
    fun pause() {
        if (state != State.RUNNING) return
        remainingWhenPaused = remainingMs()
        handler.removeCallbacks(ticker)
        appContext?.let { cancelAlarm(it) }
        deadlineWall = 0L
        state = if (remainingWhenPaused > 0L) State.PAUSED else State.FINISHED
        persist()
        notifyListeners()
        if (state == State.FINISHED) appContext?.let { showFinishedNotification(it) }
    }

    fun toggle() {
        when (state) {
            State.RUNNING -> pause()
            State.PAUSED -> start()
            else -> Unit
        }
    }

    @Synchronized
    fun reset() {
        handler.removeCallbacks(ticker)
        appContext?.let { cancelAlarm(it) }
        state = State.IDLE
        durationMs = 0L
        remainingWhenPaused = 0L
        deadlineElapsed = 0L
        deadlineWall = 0L
        persist()
        appContext?.let { it.getSystemService(NotificationManager::class.java).cancel(NOTIFICATION_ID) }
        notifyListeners()
    }

    /** Called by the manifest receiver when the scheduled deadline is reached. */
    @Synchronized
    fun onAlarm(context: Context) {
        if (appContext == null) initialize(context) else initializeContextOnly(context)
        if (state != State.RUNNING) return
        val remaining = (deadlineWall - System.currentTimeMillis()).coerceAtLeast(0L)
        if (remaining > 0L) {
            startInternal(context.applicationContext, remaining)
        } else {
            finishAndNotify()
        }
    }

    private fun initializeContextOnly(context: Context) {
        if (appContext == null) {
            appContext = context.applicationContext
            createNotificationChannel(context.applicationContext)
        }
    }

    @Synchronized
    private fun finishAndNotify() {
        handler.removeCallbacks(ticker)
        appContext?.let {
            cancelAlarm(it)
            showFinishedNotification(it)
        }
        state = State.FINISHED
        remainingWhenPaused = 0L
        deadlineWall = 0L
        deadlineElapsed = 0L
        persist()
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

    private fun persist() {
        val app = appContext ?: return
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY_STATE, state.name)
            .putLong(KEY_DURATION, durationMs)
            .putLong(KEY_REMAINING, if (state == State.RUNNING) remainingMs() else remainingWhenPaused)
            .putLong(KEY_DEADLINE_WALL, if (state == State.RUNNING) deadlineWall else 0L)
            .apply()
    }

    private fun scheduleAlarm(context: Context, triggerAt: Long) {
        val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return
        val pending = alarmPendingIntent(context) ?: return
        try {
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pending)
        } catch (_: SecurityException) {
            // Inexact allow-while-idle alarms do not require exact-alarm access.
        }
    }

    private fun cancelAlarm(context: Context) {
        val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return
        alarmPendingIntent(context)?.let { alarmManager.cancel(it) }
    }

    private fun alarmPendingIntent(context: Context): PendingIntent? {
        val intent = Intent(context, TimerAlarmReceiver::class.java).setAction(ACTION_FINISH)
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) PendingIntent.FLAG_IMMUTABLE else 0
        return PendingIntent.getBroadcast(context, 7102, intent, flags)
    }

    private fun createNotificationChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID, "倒计时提醒", NotificationManager.IMPORTANCE_DEFAULT
            ).apply { description = "倒计时结束时发送提醒" }
            context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    private fun showFinishedNotification(context: Context) {
        if (Build.VERSION.SDK_INT >= 33 &&
            context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val openApp = PendingIntent.getActivity(
            context, 7103, Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) PendingIntent.FLAG_IMMUTABLE else 0
        )
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(context, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(context)
        }
        val notification = builder
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("倒计时结束")
            .setContentText("你的 Dynamic Glass 倒计时已完成")
            .setContentIntent(openApp)
            .setAutoCancel(true)
            .build()
        context.getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, notification)
    }

    private fun safeAdd(a: Long, b: Long): Long =
        try { Math.addExact(a, b) } catch (_: ArithmeticException) { Long.MAX_VALUE }

    private const val MAX_DURATION = 24L * 60L * 60L * 1000L
}
