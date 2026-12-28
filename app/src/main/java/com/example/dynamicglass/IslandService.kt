package com.example.dynamicglass

import android.app.KeyguardManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.hardware.display.DisplayManager
import android.graphics.Color
import android.graphics.PixelFormat
import android.os.Build
import android.os.IBinder
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.Log
import android.view.Display
import android.view.DisplayCutout
import android.view.Gravity
import android.view.View
import android.view.WindowManager

class IslandService : Service() {
    private var windowManager: WindowManager? = null
    private var keyguardManager: KeyguardManager? = null
    private var displayManager: DisplayManager? = null
    private var isDisplayListenerRegistered = false
    private var islandView: IslandView? = null
    private var layoutParams: WindowManager.LayoutParams? = null
    private var latestDisplayCutout: DisplayCutout? = null
    private var hasReceivedWindowInsets = false
    private var isReceiverRegistered = false
    private var isBatteryReceiverRegistered = false
    private var isPresentationListenersRegistered = false
    private var lastForegroundSignature: String? = null
    private var lastLiveUpdateSignature: String? = null
    private val presentationListener: () -> Unit = { refreshForegroundPresentation() }
    private val recoveryHandler = Handler(Looper.getMainLooper())
    private var recoveryAttempts = 0
    private val overlayRecoveryRunnable = object : Runnable {
        override fun run() {
            if (!Settings.canDrawOverlays(this@IslandService)) {
                switchToNotificationFallback()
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
            isRunning = true
            if (recovered) {
                recoveryAttempts = 0
                isOverlayActive = true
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

    private val displayListener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) = Unit

        override fun onDisplayRemoved(displayId: Int) = Unit

        override fun onDisplayChanged(displayId: Int) {
            if (displayId == Display.DEFAULT_DISPLAY) {
                // Some foldable display-mode transitions update display metrics
                // before (or without) a useful configuration callback.
                refreshDisplayGeometry()
            }
        }
    }

    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (context == null || intent?.action != Intent.ACTION_BATTERY_CHANGED) return
            val previous = BatteryStatusStore.snapshot()
            BatteryStatusStore.update(context, intent)
            val next = BatteryStatusStore.snapshot() ?: return
            handleBatteryAlerts(previous, next)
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
                    refreshCutoutAlignment()
                }
                Intent.ACTION_USER_PRESENT -> {
                    islandView?.visibility = View.VISIBLE
                    islandView?.resumeAnimation()
                    refreshCutoutAlignment()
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
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        keyguardManager = getSystemService(KEYGUARD_SERVICE) as KeyguardManager
        displayManager = getSystemService(DISPLAY_SERVICE) as DisplayManager
        registerDisplayListener()
        QuickActionsHelper.registerTorchCallback(this, this) { islandView?.postInvalidate() }
        registerScreenReceiver()
        registerBatteryReceiver()
        TimerStore.initialize(this)
        CallStateStore.start(this)
        registerPresentationListeners()
        if (Settings.canDrawOverlays(this)) {
            val shown = showIsland()
            isOverlayActive = shown
            if (!shown) {
                Log.w(TAG, "Initial overlay attach failed; using notification fallback")
                refreshForegroundPresentation()
                scheduleOverlayRecovery()
            }
        } else {
            switchToNotificationFallback()
        }
        isRunning = true
        refreshForegroundPresentation()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_MEDIA_TOGGLE -> MediaBridge.togglePlayback()
            ACTION_MEDIA_NEXT -> MediaBridge.skipToNext()
            ACTION_MEDIA_PREVIOUS -> MediaBridge.skipToPrevious()
            ACTION_TIMER_TOGGLE -> TimerStore.toggle()
        }
        CallStateStore.start(this)
        if (!Settings.canDrawOverlays(this)) {
            switchToNotificationFallback()
            isRunning = true
            return START_STICKY
        }
        if (islandView == null) {
            val shown = showIsland()
            isRunning = shown
            isOverlayActive = shown
            if (!shown) {
                Log.w(TAG, "Overlay attach failed during start; using notification fallback")
                refreshForegroundPresentation()
                scheduleOverlayRecovery()
            }
        } else {
            isOverlayActive = true
            updatePositionIfNeeded()
            islandView?.refreshConfig()
        }
        isRunning = true
        refreshForegroundPresentation()
        return START_STICKY
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        refreshDisplayGeometry()
    }

    private fun registerDisplayListener() {
        if (isDisplayListenerRegistered) return
        val manager = displayManager ?: return
        try {
            manager.registerDisplayListener(displayListener, Handler(Looper.getMainLooper()))
            isDisplayListenerRegistered = true
        } catch (e: Exception) {
            isDisplayListenerRegistered = false
            Log.w(TAG, "registerDisplayListener failed", e)
        }
    }

    private fun refreshDisplayGeometry() {
        islandView?.refreshConfig()
        refreshCutoutAlignment()
    }

    /**
     * Re-query window insets after display configuration or keyguard transitions.
     * The insets listener applies the latest cutout bounds when dispatch completes.
     */
    private fun refreshCutoutAlignment() {
        val view = islandView ?: return
        view.post {
            if (islandView !== view || view.windowToken == null) return@post
            view.requestApplyInsets()
            updatePositionIfNeeded()
        }
    }

    private fun updatePositionIfNeeded() {
        val wm = windowManager ?: return
        val view = islandView ?: return
        val params = layoutParams ?: return
        val bottom = getSharedPreferences(GlassTheme.PREFS_NAME, MODE_PRIVATE)
            .getBoolean("bottom_position", false)
        val targetGravity = (if (bottom) Gravity.BOTTOM else Gravity.TOP) or Gravity.CENTER_HORIZONTAL
        // Keep the island below the status-bar content. Aligning the capsule
        // directly over the camera cutout causes it to collide with clock and
        // system indicators on compact Samsung status bars.
        // Prefer the physical camera cutout as the top anchor on devices that have one.
        // Fall back to the status-bar-safe position on displays without a cutout.
        val targetY = if (bottom) dp(28) else
            (resolveTopCutoutOffset(view) ?: resolveTopSafeOffset(view))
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

    /**
     * Place the capsule below the system status bar so it never covers the
     * clock, notification icons, connectivity indicators, or battery status.
     * The camera cutout is no longer used as the vertical anchor in this mode.
     */
    private fun resolveTopSafeOffset(view: View): Int {
        val statusBarInset = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                windowManager?.currentWindowMetrics?.windowInsets
                    ?.getInsets(android.view.WindowInsets.Type.statusBars())?.top ?: 0
            } else {
                @Suppress("DEPRECATION")
                view.rootWindowInsets?.stableInsetTop ?: 0
            }
        } catch (e: Exception) {
            Log.w(TAG, "Could not read status bar inset", e)
            0
        }
        return statusBarInset + dp(6)
    }

    /**
     * Align the compact capsule's vertical center with the physical camera cutout.
     * Prefer the latest insets delivered to this overlay; those are refreshed when
     * the foldable changes display mode. Use WindowMetrics only before first insets.
     */
    private fun resolveTopCutoutOffset(view: View): Int? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return null
        val wm = windowManager ?: return null
        val cutout = (if (hasReceivedWindowInsets) {
            latestDisplayCutout
        } else try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                wm.currentWindowMetrics.windowInsets.displayCutout
            } else {
                view.rootWindowInsets?.displayCutout
            }
        } catch (e: Exception) {
            Log.w(TAG, "Could not read display cutout bounds", e)
            null
        }) ?: return null
        val screenCenterX = resources.displayMetrics.widthPixels / 2
        val cameraBounds = cutout.boundingRects
            .filter { !it.isEmpty }
            .minByOrNull { kotlin.math.abs(it.centerX() - screenCenterX) }
            ?: return null
        val compactCapsuleHeight = dp(38)
        return (cameraBounds.centerY() - compactCapsuleHeight / 2).coerceAtLeast(0)
    }

    private fun switchToNotificationFallback() {
        recoveryHandler.removeCallbacks(overlayRecoveryRunnable)
        islandView?.let { view ->
            view.pauseAnimation()
            try { windowManager?.removeView(view) }
            catch (e: Exception) { Log.w(TAG, "Removing overlay after permission loss failed", e) }
        }
        islandView = null
        layoutParams = null
        latestDisplayCutout = null
        hasReceivedWindowInsets = false
        isOverlayActive = false
        isRunning = true
        refreshForegroundPresentation()
    }

    private fun registerPresentationListeners() {
        if (isPresentationListenersRegistered) return
        NotificationStore.addListener(presentationListener)
        MediaBridge.addListener(presentationListener)
        TimerStore.addListener(presentationListener)
        CallStateStore.addListener(presentationListener)
        LiveActivityStore.addListener(presentationListener)
        BatteryStatusStore.addListener(presentationListener)
        isPresentationListenersRegistered = true
        refreshForegroundPresentation()
    }

    private fun unregisterPresentationListeners() {
        if (!isPresentationListenersRegistered) return
        NotificationStore.removeListener(presentationListener)
        MediaBridge.removeListener(presentationListener)
        TimerStore.removeListener(presentationListener)
        CallStateStore.removeListener(presentationListener)
        LiveActivityStore.removeListener(presentationListener)
        BatteryStatusStore.removeListener(presentationListener)
        isPresentationListenersRegistered = false
    }

    private fun refreshForegroundPresentation() {
        refreshLiveUpdateNotification()
        val content = resolveFallbackContent()
        val signature = listOf(
            content.first,
            content.second,
            MediaBridge.hasActiveSession.toString(),
            MediaBridge.isPlaying.toString(),
            MediaBridge.hasPausedSession.toString(),
            MediaBridge.canPlay.toString(),
            MediaBridge.canPause.toString(),
            MediaBridge.canSkipNext.toString(),
            MediaBridge.canSkipPrev.toString(),
            MediaBridge.controller?.packageName.orEmpty(),
            MediaBridge.controller?.sessionToken?.hashCode()?.toString().orEmpty(),
            MediaBridge.hasMatchingSourceNotification.toString(),
            MediaBridge.albumArt?.takeUnless { it.isRecycled }?.generationId?.toString().orEmpty(),
            TimerStore.state.name,
            NotificationStore.getCurrent()?.let { notice -> notice.key + ":" + notice.contentIntent?.hashCode() + ":" + notice.actions.joinToString("|") { it.label } }.orEmpty()
        ).joinToString("::")
        if (signature == lastForegroundSignature) return
        lastForegroundSignature = signature
        try {
            getSystemService(NotificationManager::class.java)
                .notify(NOTIFICATION_ID, buildNotification(content.first, content.second))
        } catch (e: Exception) {
            Log.w(TAG, "Could not refresh system notification presentation", e)
        }
    }

    private fun refreshLiveUpdateNotification() {
        if (Build.VERSION.SDK_INT < 36) return
        val notificationManager = getSystemService(NotificationManager::class.java)
        val channel = notificationManager.getNotificationChannel(LIVE_UPDATE_CHANNEL_ID)
        val canPromote = androidx.core.app.NotificationManagerCompat.from(this)
            .canPostPromotedNotifications()
        if (!canPromote || channel?.importance == NotificationManager.IMPORTANCE_MIN) {
            notificationManager.cancel(LIVE_UPDATE_NOTIFICATION_ID)
            lastLiveUpdateSignature = null
            return
        }
        val snapshot = LiveActivityStore.snapshot()
        if (snapshot == null || !LiveActivityFormatter.isOngoing(snapshot)) {
            notificationManager.cancel(LIVE_UPDATE_NOTIFICATION_ID)
            lastLiveUpdateSignature = null
            return
        }
        val presentation = LiveActivityFormatter.format(snapshot) ?: run {
            // Do not leave a previous card visible if a snapshot is no longer renderable.
            notificationManager.cancel(LIVE_UPDATE_NOTIFICATION_ID)
            lastLiveUpdateSignature = null
            return
        }
        val signature = "${snapshot.packageName}|${snapshot.category}|${snapshot.text}"
        if (signature == lastLiveUpdateSignature) return

        // A Live Update belongs to the source activity app. Open that app when
        // the user taps the lock-screen card; fall back to DynamicGlass only if
        // Android cannot resolve a launcher activity for the source package.
        val openIntent = LiveActivityIntentFactory.create(this, snapshot.packageName)
        val openApp = PendingIntent.getActivity(
            this, LIVE_UPDATE_NOTIFICATION_ID, openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = androidx.core.app.NotificationCompat.Builder(this, LIVE_UPDATE_CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setLargeIcon(LiveActivityIntentFactory.loadSourceAppIcon(this, snapshot.packageName))
            .setContentTitle("${presentation.category} · ${presentation.stage}")
            .setContentText(presentation.detail.ifBlank { presentation.stage })
            .setStyle(buildLiveUpdateProgressStyle(presentation))
            .setContentIntent(openApp)
            .setCategory(androidx.core.app.NotificationCompat.CATEGORY_PROGRESS)
            .setVisibility(androidx.core.app.NotificationCompat.VISIBILITY_PRIVATE)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setRequestPromotedOngoing(true)
            .setShortCriticalText(presentation.stage.take(7))
            .build()
        if (!notification.hasPromotableCharacteristics()) {
            Log.w(TAG, "Live Update notification does not meet system promotion requirements")
            notificationManager.cancel(LIVE_UPDATE_NOTIFICATION_ID)
            lastLiveUpdateSignature = null
            return
        }
        try {
            notificationManager.notify(LIVE_UPDATE_NOTIFICATION_ID, notification)
            lastLiveUpdateSignature = signature
        } catch (e: Exception) {
            Log.w(TAG, "Could not post lock-screen Live Update", e)
        }
    }

    /**
     * Use the platform Live Update progress template for active delivery and ride stages.
     * Navigation stays indeterminate because the accessibility snapshot does not contain
     * a reliable total route length or measured route completion.
     */
    private fun buildLiveUpdateProgressStyle(
        presentation: LiveActivityPresentation
    ): androidx.core.app.NotificationCompat.ProgressStyle {
        val style = androidx.core.app.NotificationCompat.ProgressStyle()
        val accent = when (presentation.category) {
            "外卖" -> Color.rgb(255, 149, 0)
            "打车" -> Color.rgb(48, 132, 255)
            else -> Color.rgb(142, 142, 147)
        }
        style.addProgressSegment(
            androidx.core.app.NotificationCompat.ProgressStyle.Segment(100).setColor(accent)
        )
        val progress = presentation.stageProgress
        if (progress == null) {
            style.setProgressIndeterminate(true)
        } else {
            style.setProgress(progress)
            listOf(20, 40, 60, 80).forEach { position ->
                style.addProgressPoint(
                    androidx.core.app.NotificationCompat.ProgressStyle.Point(position)
                        .setColor(Color.WHITE)
                )
            }
        }
        style.setStyledByProgress(true)
        return style
    }

    private fun resolveFallbackContent(): Pair<String, String> {
        val activeSnapshot = LiveActivityStore.snapshot()
        if (activeSnapshot != null) {
            val presentation = LiveActivityFormatter.format(activeSnapshot)
            if (presentation != null) {
                return ("实时活动 · " + presentation.compactLabel) to
                    presentation.detail.ifBlank { presentation.stage }
            }
        }
        if (isOverlayActive) {
            return "DynamicGlass Pro 5.0 运行中" to "自定义灵动岛正在显示"
        }
        return when {
            CallStateStore.state == CallStateStore.State.RINGING -> "来电动态" to "有来电，请使用系统电话界面"
            CallStateStore.state == CallStateStore.State.OFFHOOK -> "通话进行中" to ("通话时长 " + CallStateStore.durationLabel())
            CallStateStore.state == CallStateStore.State.ENDED -> "通话已结束" to "通话状态已更新"
            TimerStore.state == TimerStore.State.RUNNING -> ("倒计时 · " + TimerStore.formattedRemaining()) to "倒计时正在运行"
            TimerStore.state == TimerStore.State.PAUSED -> "倒计时已暂停" to ("剩余 " + TimerStore.formattedRemaining())
            TimerStore.state == TimerStore.State.FINISHED -> "倒计时结束" to "你的 Dynamic Glass 倒计时已完成"
            NotificationStore.getCurrent()?.otpCode != null -> "收到验证码通知" to "打开应用查看验证码"
            LiveActivityStore.snapshot() != null -> {
                val snapshot = LiveActivityStore.snapshot()!!
                val presentation = LiveActivityFormatter.format(snapshot)
                if (presentation == null) "实时活动" to snapshot.text.take(48)
                else ("实时活动 · " + presentation.compactLabel) to presentation.detail.ifBlank { presentation.stage }
            }
            MediaBridge.hasActiveSession && MediaBridge.isPlaying ->
                ("正在播放 · " + MediaBridge.title) to MediaBridge.artist.ifBlank { "媒体播放活动" }
            NotificationStore.getCurrent() != null -> {
                val notice = NotificationStore.getCurrent()!!
                notice.appName to listOf(notice.title, notice.text).filter { it.isNotBlank() }.joinToString(" · ")
            }
            MediaBridge.hasPausedSession -> "媒体已暂停" to MediaBridge.title
            BatteryStatusStore.snapshot() != null -> "电池状态" to ("电量 " + (BatteryStatusStore.snapshot()?.levelPercent ?: 0) + "%")
            else -> "DynamicGlass Pro 5.0 已运行" to "开启悬浮窗权限以显示自定义灵动岛；当前使用系统通知模式"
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
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            view.setOnApplyWindowInsetsListener { target, insets ->
                latestDisplayCutout = insets.displayCutout
                hasReceivedWindowInsets = true
                // Apply the new geometry after inset dispatch completes.
                target.post { updatePositionIfNeeded() }
                insets
            }
        }
        @Suppress("DEPRECATION")
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else WindowManager.LayoutParams.TYPE_PHONE
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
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
            // Overlay insets are available only after attachment on some OEM builds.
            // Re-evaluate once the view has received its initial window insets.
            view.post {
                view.requestApplyInsets()
                updatePositionIfNeeded()
            }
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
        isOverlayActive = false
        getSystemService(NotificationManager::class.java).cancel(LIVE_UPDATE_NOTIFICATION_ID)
        lastLiveUpdateSignature = null
        unregisterPresentationListeners()
        if (isDisplayListenerRegistered) {
            try { displayManager?.unregisterDisplayListener(displayListener) }
            catch (e: Exception) { Log.w(TAG, "unregisterDisplayListener failed", e) }
            isDisplayListenerRegistered = false
        }
        displayManager = null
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
        latestDisplayCutout = null
        hasReceivedWindowInsets = false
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

    private fun handleBatteryAlerts(previous: BatterySnapshot?, next: BatterySnapshot) {
        val prefs = getSharedPreferences(BatteryAlertPolicy.PREFS_NAME, MODE_PRIVATE)
        val alerts = BatteryAlertPolicy.evaluate(
            previous = previous,
            next = next,
            lowEnabled = prefs.getBoolean(BatteryAlertPolicy.KEY_LOW_ENABLED, false),
            fullEnabled = prefs.getBoolean(BatteryAlertPolicy.KEY_FULL_ENABLED, false),
            lowThreshold = prefs.getInt(
                BatteryAlertPolicy.KEY_LOW_THRESHOLD, BatteryAlertPolicy.DEFAULT_LOW_THRESHOLD
            )
        )
        alerts.forEach { alert ->
            val title: String
            val message: String
            when (alert) {
                BatteryAlertPolicy.Alert.LOW_BATTERY -> {
                    title = "电量偏低"
                    message = "当前电量 ${next.levelPercent}%，请及时充电。"
                }
                BatteryAlertPolicy.Alert.FULLY_CHARGED -> {
                    title = "电池已充满"
                    message = "电量已达到 ${next.levelPercent}%，可以断开充电器。"
                }
            }
            try {
                val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    Notification.Builder(this, BATTERY_ALERT_CHANNEL_ID)
                } else Notification.Builder(this)
                val openApp = PendingIntent.getActivity(
                    this, 7300 + alert.ordinal, Intent(this, MainActivity::class.java),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                builder.setSmallIcon(android.R.drawable.ic_dialog_alert)
                    .setContentTitle(title)
                    .setContentText(message)
                    .setAutoCancel(true)
                    .setContentIntent(openApp)
                    .setCategory(Notification.CATEGORY_STATUS)
                    .setDefaults(Notification.DEFAULT_ALL)
                getSystemService(NotificationManager::class.java)
                    .notify(BATTERY_ALERT_NOTIFICATION_ID + alert.ordinal, builder.build())
            } catch (e: Exception) {
                Log.w(TAG, "Could not post battery alert", e)
            }
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(CHANNEL_ID, "Dynamic Glass Pro 5.0",
                NotificationManager.IMPORTANCE_LOW).apply {
                description = "保持灵动岛悬浮窗服务运行"
            }
            val batteryChannel = NotificationChannel(
                BATTERY_ALERT_CHANNEL_ID, "电池提醒", NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "在电量偏低或充电完成时提醒"
            }
            val liveUpdateChannel = NotificationChannel(
                LIVE_UPDATE_CHANNEL_ID, "锁屏实时活动", NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "显示正在进行的导航、打车和配送状态"
                setShowBadge(false)
            }
            getSystemService(NotificationManager::class.java).apply {
                createNotificationChannel(channel)
                createNotificationChannel(batteryChannel)
                createNotificationChannel(liveUpdateChannel)
            }
        }
    }

    private fun mediaAction(icon: Int, label: String, action: String, requestCode: Int): Notification.Action {
        val intent = Intent(this, IslandService::class.java).setAction(action)
        val pending = PendingIntent.getService(
            this, requestCode, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return Notification.Action.Builder(icon, label, pending).build()
    }

    private fun buildNotification(title: String = "DynamicGlass Pro 5.0 已运行",
                                  text: String = "灵动岛状态正在同步"): Notification {
        val openApp = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val currentNotice = NotificationStore.getCurrent()
        val hasMediaPresentation = IslandActivityScheduler.hasMediaPresentation(
            isPlaying = MediaBridge.isPlaying,
            hasPausedMedia = MediaBridge.hasPausedSession
        )
        val useFallbackMediaStyle = !isOverlayActive && hasMediaPresentation &&
            !MediaBridge.hasMatchingSourceNotification
        val canOpenSourceNotification = !isOverlayActive &&
            CallStateStore.state != CallStateStore.State.RINGING &&
            CallStateStore.state != CallStateStore.State.OFFHOOK &&
            TimerStore.state != TimerStore.State.RUNNING &&
            TimerStore.state != TimerStore.State.PAUSED &&
            LiveActivityStore.snapshot() == null &&
            !hasMediaPresentation
        val sourceIntent = if (canOpenSourceNotification) currentNotice?.contentIntent else null
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) Notification.Builder(this, CHANNEL_ID)
        else Notification.Builder(this)
        builder.setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(Notification.BigTextStyle().bigText(text))
            .setContentIntent(sourceIntent ?: openApp)
            .setCategory(if (useFallbackMediaStyle) Notification.CATEGORY_TRANSPORT else Notification.CATEGORY_SERVICE)
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .setOngoing(true)

        if (useFallbackMediaStyle) {
            MediaBridge.albumArt?.takeIf { !it.isRecycled }?.let { builder.setLargeIcon(it) }
            if (MediaBridge.artist.isNotBlank()) builder.setSubText(MediaBridge.artist)
            val compactActionIndexes = ArrayList<Int>(3)
            if (MediaBridge.canSkipPrev) {
                compactActionIndexes.add(compactActionIndexes.size)
                builder.addAction(
                    mediaAction(android.R.drawable.ic_media_previous, "上一首", ACTION_MEDIA_PREVIOUS, 7201)
                )
            }
            if (MediaBridge.isPlaying && MediaBridge.canPause || !MediaBridge.isPlaying && MediaBridge.canPlay) {
                val label = if (MediaBridge.isPlaying) "暂停" else "播放"
                val icon = if (MediaBridge.isPlaying) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play
                compactActionIndexes.add(compactActionIndexes.size)
                builder.addAction(mediaAction(icon, label, ACTION_MEDIA_TOGGLE, 7202))
            }
            if (MediaBridge.canSkipNext) {
                compactActionIndexes.add(compactActionIndexes.size)
                builder.addAction(
                    mediaAction(android.R.drawable.ic_media_next, "下一首", ACTION_MEDIA_NEXT, 7203)
                )
            }
            val sessionToken = MediaBridge.controller?.sessionToken
            if (sessionToken != null) {
                val mediaStyle = Notification.MediaStyle()
                    .setMediaSession(sessionToken)
                if (compactActionIndexes.isNotEmpty()) {
                    mediaStyle.setShowActionsInCompactView(*compactActionIndexes.toIntArray())
                }
                builder.setStyle(mediaStyle)
            } else {
                Log.w(TAG, "Active media controller has no session token; keeping standard notification style")
            }
        } else if (!isOverlayActive && hasMediaPresentation) {
            // The source player already owns a system media notification. Keep
            // DynamicGlass's foreground notification as a service notice to avoid
            // publishing a second MediaStyle card for the same MediaSession.
        } else if (!isOverlayActive && (TimerStore.state == TimerStore.State.RUNNING || TimerStore.state == TimerStore.State.PAUSED)) {
            val running = TimerStore.state == TimerStore.State.RUNNING
            builder.addAction(
                mediaAction(
                    if (running) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play,
                    if (running) "暂停倒计时" else "继续倒计时",
                    ACTION_TIMER_TOGGLE,
                    7204
                )
            )
        } else if (!isOverlayActive) {
            NotificationStore.getCurrent()?.actions.orEmpty().take(2).forEach { action ->
                try {
                    val actionBuilder = Notification.Action.Builder(
                        android.R.drawable.ic_menu_send,
                        action.label,
                        action.pendingIntent
                    )
                    action.remoteInputs.forEach { actionBuilder.addRemoteInput(it) }
                    actionBuilder.setAllowGeneratedReplies(action.requiresReply)
                    builder.addAction(actionBuilder.build())
                } catch (e: Exception) {
                    Log.w(TAG, "Could not forward notification action", e)
                }
            }
        }
        return builder.build()
    }

    companion object {
        private const val TAG = "DynamicGlass-Service"
        const val ACTION_REFRESH = "com.example.dynamicglass.ACTION_REFRESH"
        const val ACTION_MEDIA_TOGGLE = "com.example.dynamicglass.ACTION_MEDIA_TOGGLE"
        const val ACTION_MEDIA_NEXT = "com.example.dynamicglass.ACTION_MEDIA_NEXT"
        const val ACTION_MEDIA_PREVIOUS = "com.example.dynamicglass.ACTION_MEDIA_PREVIOUS"
        const val ACTION_TIMER_TOGGLE = "com.example.dynamicglass.ACTION_TIMER_TOGGLE"
        private const val CHANNEL_ID = "dynamic_glass_service"
        private const val BATTERY_ALERT_CHANNEL_ID = "dynamic_glass_battery_alerts"
        const val LIVE_UPDATE_CHANNEL_ID = "dynamic_glass_live_updates"
        private const val LIVE_UPDATE_NOTIFICATION_ID = 7002
        private const val BATTERY_ALERT_NOTIFICATION_ID = 7300
        private const val NOTIFICATION_ID = 7001
        private const val MAX_RECOVERY_ATTEMPTS = 3
        private const val RECOVERY_INITIAL_DELAY_MS = 700L
        private const val RECOVERY_RETRY_DELAY_MS = 1_200L
        @Volatile var isRunning: Boolean = false
            private set
        @Volatile var isOverlayActive: Boolean = false
            private set
    }
}
