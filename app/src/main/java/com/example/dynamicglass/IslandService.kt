package com.example.dynamicglass

import android.app.KeyguardManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.os.Build
import android.os.IBinder
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.WindowManager

class IslandService : Service() {
    private var windowManager: WindowManager? = null
    private var keyguardManager: KeyguardManager? = null
    private var islandView: IslandView? = null
    private var layoutParams: WindowManager.LayoutParams? = null
    private var isReceiverRegistered = false
    private var isBatteryReceiverRegistered = false
    private val recoveryHandler = Handler(Looper.getMainLooper())
    private var recoveryAttempts = 0
    private val overlayRecoveryRunnable = object : Runnable {
        override fun run() {
            if (!Settings.canDrawOverlays(this@IslandService)) {
                cleanupResources()
                stopSelf()
                return
            }
            islandView?.let { staleView ->
                staleView.pauseAnimation()
                try { windowManager?.removeView(staleView) }
                catch (e: Exception) { Log.w(TAG, "Removing stale overlay before recovery failed", e) }
            }
            islandView = null
            layoutParams = null
            val recovered = showIsland()
            isRunning = recovered
            if (recovered) {
                recoveryAttempts = 0
                Log.i(TAG, "Overlay view recovered")
            } else {
                recoveryAttempts++
                if (recoveryAttempts < MAX_RECOVERY_ATTEMPTS) {
                    recoveryHandler.postDelayed(this, RECOVERY_RETRY_DELAY_MS)
                } else {
                    Log.e(TAG, "Overlay recovery exhausted after $recoveryAttempts attempts")
                }
            }
        }
    }

    private fun scheduleOverlayRecovery() {
        if (!Settings.canDrawOverlays(this)) return
        if (recoveryAttempts >= MAX_RECOVERY_ATTEMPTS) recoveryAttempts = 0
        if (!recoveryHandler.hasCallbacks(overlayRecoveryRunnable)) {
            recoveryHandler.postDelayed(overlayRecoveryRunnable, RECOVERY_INITIAL_DELAY_MS)
        }
    }

    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (context != null) BatteryStatusStore.update(context, intent)
        }
    }

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val km = keyguardManager ?: return
            when (intent?.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    islandView?.visibility = View.GONE
                    islandView?.pauseAnimation()
                }
                Intent.ACTION_SCREEN_ON -> if (!km.isKeyguardLocked) {
                    islandView?.visibility = View.VISIBLE
                    islandView?.resumeAnimation()
                }
                Intent.ACTION_USER_PRESENT -> {
                    islandView?.visibility = View.VISIBLE
                    islandView?.resumeAnimation()
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        isRunning = false
        createNotificationChannel()
        try {
            startForeground(NOTIFICATION_ID, buildNotification())
        } catch (e: Exception) {
            Log.e(TAG, "startForeground failed", e)
            stopSelf()
            return
        }
        if (!Settings.canDrawOverlays(this)) {
            Log.w(TAG, "Overlay permission missing during onCreate")
            cleanupResources()
            stopSelf()
            return
        }
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        keyguardManager = getSystemService(KEYGUARD_SERVICE) as KeyguardManager
        QuickActionsHelper.registerTorchCallback(this, this) { islandView?.postInvalidate() }
        registerScreenReceiver()
        registerBatteryReceiver()
        CallStateStore.start(this)
        val shown = showIsland()
        isRunning = shown
        if (!shown) {
            Log.w(TAG, "Initial overlay attach failed; scheduling bounded recovery")
            scheduleOverlayRecovery()
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!Settings.canDrawOverlays(this)) {
            Log.w(TAG, "Overlay permission revoked, cleaning up")
            cleanupResources()
            stopSelf()
            return START_NOT_STICKY
        }
        CallStateStore.start(this)
        if (islandView == null) {
            val shown = showIsland()
            isRunning = shown
            if (!shown) {
                Log.w(TAG, "Overlay attach failed during start; scheduling bounded recovery")
                scheduleOverlayRecovery()
            }
        } else {
            updatePositionIfNeeded()
            islandView?.refreshConfig()
        }
        return START_STICKY
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        updatePositionIfNeeded()
        islandView?.refreshConfig()
    }

    private fun updatePositionIfNeeded() {
        val wm = windowManager ?: return
        val view = islandView ?: return
        val params = layoutParams ?: return
        val bottom = getSharedPreferences(GlassTheme.PREFS_NAME, MODE_PRIVATE)
            .getBoolean("bottom_position", false)
        val targetGravity = (if (bottom) Gravity.BOTTOM else Gravity.TOP) or Gravity.CENTER_HORIZONTAL
        val targetY = if (bottom) dp(28) else 0
        if (params.gravity != targetGravity || params.y != targetY) {
            params.gravity = targetGravity
            params.y = targetY
            try { wm.updateViewLayout(view, params) }
            catch (e: Exception) {
                Log.w(TAG, "updateViewLayout failed; scheduling overlay recovery", e)
                scheduleOverlayRecovery()
            }
        }
    }

    private fun registerBatteryReceiver() {
        if (isBatteryReceiverRegistered) return
        val filter = IntentFilter(Intent.ACTION_BATTERY_CHANGED)
        try {
            val sticky = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                registerReceiver(batteryReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                @Suppress("DEPRECATION")
                registerReceiver(batteryReceiver, filter)
            }
            BatteryStatusStore.update(this, sticky)
            isBatteryReceiverRegistered = true
        } catch (e: Exception) {
            isBatteryReceiverRegistered = false
            Log.w(TAG, "registerBatteryReceiver failed", e)
        }
    }

    private fun registerScreenReceiver() {
        if (isReceiverRegistered) return
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                registerReceiver(screenReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else registerReceiver(screenReceiver, filter)
            isReceiverRegistered = true
        } catch (e: Exception) {
            isReceiverRegistered = false
            Log.w(TAG, "registerScreenReceiver failed", e)
        }
    }

    private fun showIsland(): Boolean {
        if (islandView != null) return true
        val wm = windowManager ?: return false
        if (!Settings.canDrawOverlays(this)) return false
        val view = IslandView(this)
        @Suppress("DEPRECATION")
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else WindowManager.LayoutParams.TYPE_PHONE
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            val bottom = getSharedPreferences(GlassTheme.PREFS_NAME, MODE_PRIVATE)
                .getBoolean("bottom_position", false)
            gravity = (if (bottom) Gravity.BOTTOM else Gravity.TOP) or Gravity.CENTER_HORIZONTAL
            // The collapsed island must sit at the physical top edge so its
            // opaque black capsule can surround the centered selfie-camera cutout.
            y = if (bottom) dp(28) else 0
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        return try {
            wm.addView(view, params)
            islandView = view
            layoutParams = params
            if (keyguardManager?.isKeyguardLocked == true) {
                view.visibility = View.GONE
                view.pauseAnimation()
            }
            true
        } catch (e: Exception) {
            Log.e(TAG, "addView failed", e)
            false
        }
    }

    private fun cleanupResources() {
        recoveryHandler.removeCallbacks(overlayRecoveryRunnable)
        recoveryAttempts = 0
        isRunning = false
        QuickActionsHelper.unregisterTorchCallback(this, this)
        CallStateStore.stop()
        if (isBatteryReceiverRegistered) {
            try { unregisterReceiver(batteryReceiver) }
            catch (e: Exception) { Log.w(TAG, "unregisterBatteryReceiver failed", e) }
            isBatteryReceiverRegistered = false
        }
        if (isReceiverRegistered) {
            try { unregisterReceiver(screenReceiver) }
            catch (e: Exception) { Log.w(TAG, "unregisterReceiver failed", e) }
            isReceiverRegistered = false
        }
        islandView?.let { view ->
            view.pauseAnimation()
            try { windowManager?.removeView(view) }
            catch (e: Exception) { Log.w(TAG, "removeView failed", e) }
        }
        islandView = null
        layoutParams = null
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) stopForeground(STOP_FOREGROUND_REMOVE)
            else {
                @Suppress("DEPRECATION")
                stopForeground(true)
            }
        } catch (_: Exception) { }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    override fun onDestroy() {
        cleanupResources()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(CHANNEL_ID, "Dynamic Glass Pro 5.0",
                NotificationManager.IMPORTANCE_LOW).apply {
                description = "保持灵动岛悬浮窗服务运行"
            }
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    private fun buildNotification(): Notification {
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) Notification.Builder(this, CHANNEL_ID)
        else Notification.Builder(this)
        return builder.setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle("Dynamic Glass Pro 5.0 运行中")
            .setContentText("点击应用以切换玻璃主题或管理设置")
            .setOngoing(true)
            .build()
    }

    companion object {
        private const val TAG = "DynamicGlass-Service"
        const val ACTION_REFRESH = "com.example.dynamicglass.ACTION_REFRESH"
        private const val CHANNEL_ID = "dynamic_glass_service"
        private const val NOTIFICATION_ID = 7001
        private const val MAX_RECOVERY_ATTEMPTS = 3
        private const val RECOVERY_INITIAL_DELAY_MS = 700L
        private const val RECOVERY_RETRY_DELAY_MS = 1_200L
        @Volatile var isRunning: Boolean = false
            private set
    }
}
