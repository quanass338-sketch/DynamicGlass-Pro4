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
import android.os.Handler
import android.os.Looper
import android.os.IBinder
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
    private val mainHandler = Handler(Looper.getMainLooper())
    // Invalidates older delayed restores without cancelling unrelated Handler work.
    private var restoreGeneration = 0

    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (context != null) BatteryStatusStore.update(context, intent)
        }
    }

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    // The display is off; keep the window attached and only pause
                    // frame work. Hiding it here prevented lock-screen restoration.
                    islandView?.pauseAnimation()
                }
                Intent.ACTION_SCREEN_ON -> {
                    // Restore on the keyguard too: the island is intended to remain
                    // visible on the lock screen, not only after authentication.
                    scheduleIslandRestoreRetries()
                }
                Intent.ACTION_USER_PRESENT -> {
                    val generation = ++restoreGeneration
                    mainHandler.postDelayed({
                        if (generation == restoreGeneration) restoreIslandWindow()
                    }, USER_PRESENT_RESTORE_DELAY_MS)
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        instance = this
        isRunning = false
        createNotificationChannel()
        try {
            startForeground(NOTIFICATION_ID, buildNotification())
        } catch (e: Exception) {
            Log.e(TAG, "startForeground failed", e)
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
            cleanupResources()
            stopSelf()
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        CallStateStore.start(this)
        // A non-null reference can still point to a window detached by the
        // display power transition. Always reconcile against the accessibility host.
        AccessibilityIslandWindow.ensureAttached()
        val hosted = AccessibilityIslandWindow.view
        if (hosted != null) {
            islandView = hosted
            updatePositionIfNeeded()
            hosted.refreshConfig()
            hosted.visibility = View.VISIBLE
            hosted.resumeAnimation()
        } else {
            val shown = showIsland()
            isRunning = shown
            if (!shown) {
                cleanupResources()
                stopSelf()
                return START_NOT_STICKY
            }
        }
        return START_STICKY
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        updatePositionIfNeeded()
        islandView?.refreshConfig()
    }

    private fun updatePositionIfNeeded() {
        AccessibilityIslandWindow.ensureAttached()
        AccessibilityIslandWindow.updatePosition()
        islandView = AccessibilityIslandWindow.view
    }

    /**
     * Re-check the accessibility overlay after the display wakes. Android may
     * detach an accessibility window while the display is sleeping; showing a
     * stale View reference does not recreate that window.
     */
    private fun scheduleIslandRestoreRetries() {
        val generation = ++restoreGeneration
        listOf(650L, 1_400L, 2_600L).forEach { delay ->
            mainHandler.postDelayed({
                if (generation == restoreGeneration) restoreIslandWindow()
            }, delay)
        }
    }

    private fun restoreIslandWindow() {
        try {
            AccessibilityIslandWindow.ensureAttached()
            val restored = AccessibilityIslandWindow.view
            if (restored == null) {
                Log.w(TAG, "Accessibility island is not available after screen wake")
                return
            }
            islandView = restored
            restored.visibility = View.VISIBLE
            restored.resumeAnimation()
        } catch (error: Exception) {
            Log.e(TAG, "Unable to restore accessibility island after screen wake", error)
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
        // The AccessibilityService owns TYPE_ACCESSIBILITY_OVERLAY and may connect
        // after this foreground coordinator starts. Keep the coordinator alive
        // while waiting; onServiceConnected will attach the view.
        val accessibilityServiceEnabled = try {
            val enabled = android.provider.Settings.Secure.getString(
                contentResolver,
                android.provider.Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            ).orEmpty()
            val target = android.content.ComponentName(
                this, DynamicGlassAccessibilityService::class.java
            ).flattenToString()
            enabled.split(':').any { it.equals(target, ignoreCase = true) }
        } catch (_: Exception) { false }

        if (accessibilityServiceEnabled) {
            AccessibilityIslandWindow.ensureAttached()
            val hosted = AccessibilityIslandWindow.view
            if (hosted != null) {
                islandView = hosted
                return true
            }
        }
        Log.w(TAG, "Accessibility overlay host is not connected yet; waiting for service connection")
        return true
    }

    fun attachAccessibilityWindow(view: IslandView?) {
        islandView = view
        if (view != null) {
            view.visibility = View.VISIBLE
            view.resumeAnimation()
        }
    }

    private fun cleanupResources() {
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
        restoreGeneration++
        mainHandler.removeCallbacksAndMessages(null)
        islandView?.pauseAnimation()
        AccessibilityIslandWindow.removeWindow()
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
        if (instance === this) instance = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(CHANNEL_ID, "Dynamic Glass 后台服务",
                NotificationManager.IMPORTANCE_LOW).apply {
                description = "保持灵动岛活动服务运行"
                setShowBadge(false)
                enableVibration(false)
                setSound(null, null)
                lockscreenVisibility = Notification.VISIBILITY_PRIVATE
            }
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    private fun buildNotification(): Notification {
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) Notification.Builder(this, CHANNEL_ID)
        else Notification.Builder(this)
        return builder.setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle("Dynamic Glass 后台服务")
            .setContentText("灵动岛服务运行中")
            .setCategory(Notification.CATEGORY_SERVICE)
            .setOnlyAlertOnce(true)
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .setOngoing(true)
            .build()
    }

    companion object {
        private const val TAG = "DynamicGlass-Service"
        const val ACTION_REFRESH = "com.example.dynamicglass.ACTION_REFRESH"
        private const val CHANNEL_ID = "dynamic_glass_service_quiet"
        private const val NOTIFICATION_ID = 7001
        private const val SCREEN_WAKE_RESTORE_DELAY_MS = 650L
        private const val USER_PRESENT_RESTORE_DELAY_MS = 250L
        @Volatile private var instance: IslandService? = null
        fun onAccessibilityWindowAttached(view: IslandView?) {
            instance?.attachAccessibilityWindow(view)
        }
        fun stopForAccessibilityUnavailable() {
            instance?.stopSelf()
        }
        @Volatile var isRunning: Boolean = false
            private set
    }
}
