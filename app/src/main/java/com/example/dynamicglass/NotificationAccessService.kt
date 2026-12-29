package com.example.dynamicglass

import android.app.Notification
import android.graphics.Bitmap
import android.graphics.Canvas
import android.content.ComponentName
import android.content.Context
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.SystemClock
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log

class NotificationAccessService : NotificationListenerService() {
    private val lifecycleLock = Any()
    // Keep expensive PackageManager/icon work off the notification callback thread.
    // A single worker preserves the order in which posted/removed events are received.
    private val notificationWorkerThread = HandlerThread("DynamicGlass-Notifications").apply { start() }
    private val notificationWorker = Handler(notificationWorkerThread.looper)
    private val workerMetrics = NotificationWorkerMetrics()
    private var mediaRefreshEnqueuedAtNanos = 0L

    @Volatile
    private var listenerConnected = false

    // Invalidates asynchronous reads that began during an earlier listener lifecycle.
    private var lifecycleGeneration = 0L

    // Revision gate prevents an active-notification snapshot from overwriting live events.
    private val notificationSnapshotGate = NotificationSnapshotGate()
    private val mediaRefreshGate = MediaRefreshGate()
    private val mediaSessionHandler = Handler(Looper.getMainLooper())
    private val mediaSessionRefreshRunnable = Runnable { refreshMediaController() }
    // Coalesce media-session binder queries on the notification worker, never on the UI thread.
    private var pendingMediaRefreshState: Pair<Long, Long>? = null
    private val mediaRefreshRunnable = Runnable {
        runMeasuredWorkerTask(
            NotificationWorkerTaskType.MEDIA_REFRESH,
            mediaRefreshEnqueuedAtNanos
        ) { performMediaControllerRefresh() }
    }
    private val activeSessionsListener =
        MediaSessionManager.OnActiveSessionsChangedListener { scheduleMediaControllerRefresh() }
    private var registeredMediaSessionManager: MediaSessionManager? = null
    private var mediaSessionListenerRegistered = false

    override fun onListenerConnected() {
        super.onListenerConnected()
        synchronized(lifecycleLock) {
            lifecycleGeneration++
            listenerConnected = true
            NotificationStore.isPermissionGranted = true
        }
        registerMediaSessionListener()
        refreshMediaController()
        syncActiveNotifications()
    }

    override fun onListenerDisconnected() {
        synchronized(lifecycleLock) {
            lifecycleGeneration++
            listenerConnected = false
            unregisterMediaSessionListenerLocked()
            NotificationStore.isPermissionGranted = false
            NotificationStore.clearAll()
            MediaBridge.setMatchingSourceNotification(false)
            MediaBridge.attach(null)
        }
        super.onListenerDisconnected()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        val requestGeneration = synchronized(lifecycleLock) {
            if (!listenerConnected) return
            notificationSnapshotGate.onNotificationPosted()
            lifecycleGeneration
        }
        postWorkerTask(NotificationWorkerTaskType.NOTIFICATION_POSTED) {
            if (!isCurrentLifecycle(requestGeneration)) return@postWorkerTask
            try {
                if (!shouldIgnoreNotification(sbn)) {
                    val item = processNotification(sbn)
                    if (item != null) {
                        synchronized(lifecycleLock) {
                            if (listenerConnected && lifecycleGeneration == requestGeneration) {
                                NotificationStore.addOrUpdate(item)
                            }
                        }
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "Unable to process posted notification", e)
            } finally {
                mediaSessionHandler.post { refreshMediaController() }
            }
        }
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        // Capture the immutable key on the callback thread; only the String crosses
        // into the worker queue, not the framework StatusBarNotification object.
        val notificationKey = sbn.key
        val requestGeneration = synchronized(lifecycleLock) {
            if (!listenerConnected) return
            notificationSnapshotGate.onNotificationRemoved()
            lifecycleGeneration
        }
        postWorkerTask(NotificationWorkerTaskType.NOTIFICATION_REMOVED) {
            synchronized(lifecycleLock) {
                if (listenerConnected && lifecycleGeneration == requestGeneration) {
                    NotificationStore.removeByKey(notificationKey)
                }
            }
            mediaSessionHandler.post { refreshMediaController() }
        }
    }


    /**
     * Adds a task to the ordered worker queue and records timing only when DEBUG
     * logging is enabled. The task itself is never dropped or coalesced here.
     */
    private fun postWorkerTask(type: NotificationWorkerTaskType, task: () -> Unit) {
        val enqueuedAtNanos = SystemClock.elapsedRealtimeNanos()
        notificationWorker.post {
            runMeasuredWorkerTask(type, enqueuedAtNanos, task)
        }
    }

    private fun runMeasuredWorkerTask(
        type: NotificationWorkerTaskType,
        enqueuedAtNanos: Long,
        task: () -> Unit
    ) {
        if (!Log.isLoggable(TAG, Log.DEBUG)) {
            task()
            return
        }

        val startedAtNanos = SystemClock.elapsedRealtimeNanos()
        try {
            task()
        } finally {
            val finishedAtNanos = SystemClock.elapsedRealtimeNanos()
            val nowElapsedMs = SystemClock.elapsedRealtime()
            workerMetrics.record(type, enqueuedAtNanos, startedAtNanos, finishedAtNanos, nowElapsedMs)
            val window = workerMetrics.snapshotIfWindowElapsed(
                nowElapsedMs,
                WORKER_METRICS_LOG_INTERVAL_MS
            )
            if (!window.isNullOrEmpty()) {
                val summary = window.joinToString(separator = "; ") { stats ->
                    "${stats.type.label}: n=${stats.count}, " +
                        "queueAvg=${stats.averageQueueWaitMs}ms, queueMax=${stats.maxQueueWaitMs}ms, " +
                        "runAvg=${stats.averageExecutionMs}ms, runMax=${stats.maxExecutionMs}ms"
                }
                Log.d(TAG, "Worker timing window: $summary")
            }
        }
    }

    private fun isCurrentLifecycle(generation: Long): Boolean = synchronized(lifecycleLock) {
        listenerConnected && lifecycleGeneration == generation
    }

    override fun onDestroy() {
        synchronized(lifecycleLock) {
            lifecycleGeneration++
            listenerConnected = false
            unregisterMediaSessionListenerLocked()
            NotificationStore.isPermissionGranted = false
            NotificationStore.clearAll()
            MediaBridge.setMatchingSourceNotification(false)
            MediaBridge.attach(null)
        }
        notificationWorker.removeCallbacksAndMessages(null)
        notificationWorkerThread.quitSafely()
        super.onDestroy()
    }

    /**
     * Coalesce bursts of session-list changes. Player apps can publish several
     * session updates during startup; one delayed refresh avoids repeated binder
     * queries while notification callbacks still trigger immediate refreshes.
     */
    private fun scheduleMediaControllerRefresh() {
        synchronized(lifecycleLock) {
            if (!listenerConnected || !mediaSessionListenerRegistered) return
            mediaSessionHandler.removeCallbacks(mediaSessionRefreshRunnable)
            mediaSessionHandler.postDelayed(
                mediaSessionRefreshRunnable,
                MEDIA_SESSION_REFRESH_DEBOUNCE_MS
            )
        }
    }

    /**
     * Media sessions can become active or switch players without a new notification
     * being posted. Observe session-list changes so the island and lock-screen
     * fallback controls follow the active player immediately.
     */
    private fun registerMediaSessionListener() {
        val sessions = getSystemService(Context.MEDIA_SESSION_SERVICE) as? MediaSessionManager
            ?: return
        synchronized(lifecycleLock) {
            if (!listenerConnected || mediaSessionListenerRegistered) return
            try {
                sessions.addOnActiveSessionsChangedListener(
                    activeSessionsListener,
                    ComponentName(this, NotificationAccessService::class.java),
                    mediaSessionHandler
                )
                registeredMediaSessionManager = sessions
                mediaSessionListenerRegistered = true
            } catch (e: Exception) {
                Log.w(TAG, "Unable to observe active media-session changes", e)
            }
        }
    }

    /** Must be called while holding lifecycleLock. */
    private fun unregisterMediaSessionListenerLocked() {
        mediaSessionHandler.removeCallbacks(mediaSessionRefreshRunnable)
        notificationWorker.removeCallbacks(mediaRefreshRunnable)
        pendingMediaRefreshState = null
        mediaRefreshGate.invalidate()
        val sessions = registeredMediaSessionManager
        registeredMediaSessionManager = null
        mediaSessionListenerRegistered = false
        if (sessions != null) {
            try {
                sessions.removeOnActiveSessionsChangedListener(activeSessionsListener)
            } catch (e: Exception) {
                Log.w(TAG, "Unable to unregister media-session listener", e)
            }
        }
    }

    private fun refreshMediaController() {
        synchronized(lifecycleLock) {
            if (!listenerConnected) return
            pendingMediaRefreshState = lifecycleGeneration to mediaRefreshGate.beginRefresh()
            // Keep only the newest request. An in-flight older query is rejected by its token.
            notificationWorker.removeCallbacks(mediaRefreshRunnable)
            mediaRefreshEnqueuedAtNanos = SystemClock.elapsedRealtimeNanos()
            notificationWorker.post(mediaRefreshRunnable)
        }
    }

    /**
     * Binder queries and notification matching run off the main thread. Only the
     * final MediaBridge publication is returned to the main thread.
     */
    private fun performMediaControllerRefresh() {
        val requestState = synchronized(lifecycleLock) {
            val pending = pendingMediaRefreshState ?: return
            pendingMediaRefreshState = null
            if (!listenerConnected ||
                lifecycleGeneration != pending.first ||
                !mediaRefreshGate.isCurrent(pending.second)
            ) return
            pending
        }

        try {
            val sessions = getSystemService(Context.MEDIA_SESSION_SERVICE) as MediaSessionManager
            val activeList = sessions.getActiveSessions(
                ComponentName(this, NotificationAccessService::class.java)
            )
            val active = activeList.firstOrNull {
                it.playbackState?.state == PlaybackState.STATE_PLAYING
            } ?: activeList.firstOrNull()
            val matchingSourceNotification = active?.let { activeController ->
                MediaNotificationPolicy.hasMatchingSourceNotification(
                    activeController.packageName,
                    activeNotifications.orEmpty().map { sbn ->
                        val notification = sbn.notification
                        ActiveMediaNotification(
                            packageName = sbn.packageName,
                            category = notification?.category,
                            template = notification?.extras?.getString("android.template")
                        )
                    }
                )
            } ?: false

            mediaSessionHandler.post {
                synchronized(lifecycleLock) {
                    if (listenerConnected &&
                        lifecycleGeneration == requestState.first &&
                        mediaRefreshGate.isCurrent(requestState.second)
                    ) {
                        MediaBridge.setMatchingSourceNotification(matchingSourceNotification)
                        MediaBridge.attach(active)
                    }
                }
            }
        } catch (e: SecurityException) {
            mediaSessionHandler.post {
                synchronized(lifecycleLock) {
                    if (listenerConnected &&
                        lifecycleGeneration == requestState.first &&
                        mediaRefreshGate.isCurrent(requestState.second)
                    ) {
                        NotificationStore.isPermissionGranted = false
                        MediaBridge.attach(null)
                    }
                }
            }
            Log.w(TAG, "Notification access not granted", e)
        } catch (e: Exception) {
            mediaSessionHandler.post {
                synchronized(lifecycleLock) {
                    if (listenerConnected &&
                        lifecycleGeneration == requestState.first &&
                        mediaRefreshGate.isCurrent(requestState.second)
                    ) {
                        // Do not keep a stale "source notification exists" decision
                        // after a failed refresh; otherwise fallback controls can stay hidden.
                        MediaBridge.setMatchingSourceNotification(false)
                    }
                }
            }
            Log.w(TAG, "Unable to read media sessions", e)
        }
    }

    private fun syncActiveNotifications() {
        val requestState = synchronized(lifecycleLock) {
            if (!listenerConnected) return
            notificationSnapshotGate.beginSnapshot(lifecycleGeneration)
        }
        postWorkerTask(NotificationWorkerTaskType.ACTIVE_SNAPSHOT) {
            try {
                val list = activeNotifications
                    ?.filterNot(::shouldIgnoreNotification)
                    ?.mapNotNull { processNotification(it) }
                    ?.sortedByDescending { it.timestamp }
                    .orEmpty()
                synchronized(lifecycleLock) {
                    if (notificationSnapshotGate.canApply(
                            token = requestState,
                            currentLifecycleGeneration = lifecycleGeneration,
                            listenerConnected = listenerConnected
                        )
                    ) {
                        NotificationStore.replaceAll(list)
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "Unable to synchronize active notifications", e)
            }
        }
    }

    /**
     * Avoid feeding Android/One UI's own overlay-permission status notification
     * back into the island. Unrelated system notifications remain available.
     */
    private fun shouldIgnoreNotification(sbn: StatusBarNotification): Boolean {
        val extras = sbn.notification?.extras
        val title = extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString()
        val text = extras?.getCharSequence(Notification.EXTRA_TEXT)?.toString()
        return NotificationFilterPolicy.shouldIgnore(
            notificationPackage = sbn.packageName,
            ownPackage = packageName,
            title = title,
            text = text
        ) || !NotificationAppAllowlist.isAllowed(this, sbn.packageName)
    }

    private fun processNotification(sbn: StatusBarNotification): NoticeItem? {
        val notification = sbn.notification ?: return null
        val extras = notification.extras ?: return null
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()
        if (title.isBlank() && text.isBlank()) return null
        val appName = try {
            packageManager.getApplicationLabel(packageManager.getApplicationInfo(sbn.packageName, 0)).toString()
        } catch (_: Exception) { sbn.packageName }
        val isCall = notification.category == Notification.CATEGORY_CALL && sbn.isOngoing
        // Keep ordinary actions and text-reply actions, but never expose data-only inputs.
        val actions = notification.actions.orEmpty().mapNotNull { action ->
            val label = action.title?.toString()?.trim().orEmpty()
            val pendingIntent = action.actionIntent ?: return@mapNotNull null
            if (label.isBlank()) return@mapNotNull null
            val remoteInputs = action.remoteInputs.orEmpty()
                .filter { it.allowFreeFormInput || !it.choices.isNullOrEmpty() }
            val requiresReply = remoteInputs.isNotEmpty()
            NoticeAction(
                label = if (requiresReply) "回复" else label.take(12),
                pendingIntent = pendingIntent,
                requiresReply = requiresReply,
                remoteInputs = remoteInputs
            )
        }.take(2)
        val appIcon = try {
            // Prefer the originating application's launcher icon. Notification
            // smallIcon is often a tiny monochrome status glyph, not an app icon.
            val drawable = try {
                packageManager.getApplicationIcon(sbn.packageName)
            } catch (_: Exception) {
                notification.smallIcon?.loadDrawable(this)
            }
            drawable?.let {
                val bitmap = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888)
                val iconCanvas = Canvas(bitmap)
                it.setBounds(0, 0, 96, 96)
                it.draw(iconCanvas)
                bitmap
            }
        } catch (_: Exception) {
            null
        }
        return NoticeItem(
            key = sbn.key,
            appName = appName,
            title = title.ifBlank { appName },
            text = text,
            isCall = isCall,
            timestamp = sbn.postTime,
            actions = actions,
            appIcon = appIcon,
            packageName = sbn.packageName,
            notificationCategory = notification.category,
            contentIntent = notification.contentIntent
        )
    }

    companion object {
        private const val TAG = "DynamicGlass-Listener"
        private const val MEDIA_SESSION_REFRESH_DEBOUNCE_MS = 120L
        private const val WORKER_METRICS_LOG_INTERVAL_MS = 30_000L
    }
}
