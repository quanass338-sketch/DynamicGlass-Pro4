package com.example.dynamicglass

import android.app.Notification
import android.app.NotificationManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.content.ComponentName
import android.content.Context
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log

class NotificationAccessService : NotificationListenerService() {
    private val lifecycleLock = Any()
    private val mainHandler = Handler(Looper.getMainLooper())
    private var mediaEmptyClearGeneration = 0L

    @Volatile
    private var listenerConnected = false

    // Invalidates asynchronous reads that began during an earlier listener lifecycle.
    private var lifecycleGeneration = 0L

    // Revision gate prevents an active-notification snapshot from overwriting live events.
    private val notificationSnapshotGate = NotificationSnapshotGate()
    private val notificationKeyEventGate = NotificationKeyEventGate()
    private val mediaRefreshGate = MediaRefreshGate()

    override fun onCreate() {
        super.onCreate()
        NotificationStore.initialize(applicationContext)
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        synchronized(lifecycleLock) {
            lifecycleGeneration++
            listenerConnected = true
            NotificationStore.isPermissionGranted = true
        }
        connectedInstance = this
        refreshMediaController()
        syncActiveNotifications()
    }

    override fun onListenerDisconnected() {
        if (connectedInstance === this) connectedInstance = null
        synchronized(lifecycleLock) {
            lifecycleGeneration++
            listenerConnected = false
            NotificationStore.isPermissionGranted = false
            NotificationStore.clearAll()
            notificationKeyEventGate.clear()
            MediaBridge.attach(null)
        }
        super.onListenerDisconnected()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        val ignored = shouldIgnoreNotification(sbn)
        val requestState = synchronized(lifecycleLock) {
            if (!listenerConnected) return
            notificationSnapshotGate.onNotificationPosted()
            if (ignored) {
                notificationKeyEventGate.invalidate(sbn.key)
                NotificationStore.removeByKey(sbn.key)
                return
            }
            lifecycleGeneration to notificationKeyEventGate.begin(sbn.key)
        }

        val item = processNotification(sbn)
        var acceptedAsNew = false
        synchronized(lifecycleLock) {
            if (listenerConnected &&
                lifecycleGeneration == requestState.first &&
                notificationKeyEventGate.isCurrent(requestState.second)
            ) {
                notificationKeyEventGate.finish(requestState.second)
                if (item != null) {
                    acceptedAsNew = NotificationStore.addOrUpdate(item)
                } else {
                    NotificationStore.removeByKey(sbn.key)
                }
            }
        }

        // Only a genuinely new notification from a selected app may trigger
        // auto-expand. Progress/text updates to an existing key must not
        // repeatedly reopen a popup the user has already collapsed.
        if (acceptedAsNew && item != null) {
            val autoExpandPrefs = getSharedPreferences(GlassTheme.PREFS_NAME, MODE_PRIVATE)
            val autoExpandPackages = autoExpandPrefs
                .getStringSet("auto_expand_notification_packages", emptySet()).orEmpty()
            val enabled = autoExpandPrefs.getBoolean("auto_expand_notifications_enabled", true)
            // Keep notifications in the queue while locked or asleep, but do not
            // open the island over the keyguard or a sleeping display.
            if (NotificationAutoExpandPolicy.shouldAutoExpand(
                    enabled = enabled,
                    selectedApp = item.packageName in autoExpandPackages,
                    isNewNotification = true,
                    isKeyguardLocked = isKeyguardLockedNow(),
                    isInteractive = isDisplayInteractive()
                )) {
                mainHandler.post {
                    // Recheck all policy inputs at dispatch time: the user may
                    // lock the phone or turn the display off after this callback
                    // was queued.
                    val stillEnabled = autoExpandPrefs.getBoolean("auto_expand_notifications_enabled", true)
                    val stillSelected = item.packageName in autoExpandPrefs
                        .getStringSet("auto_expand_notification_packages", emptySet()).orEmpty()
                    val current = NotificationStore.getCurrent()
                    val isPrimaryNotification =
                        current?.key == item.key &&
                        IslandActivityScheduler.primaryActivity() == IslandActivityScheduler.Activity.NOTIFICATION
                    if (NotificationAutoExpandPolicy.shouldAutoExpand(
                            enabled = stillEnabled,
                            selectedApp = stillSelected,
                            isNewNotification = true,
                            isKeyguardLocked = isKeyguardLockedNow(),
                            isInteractive = isDisplayInteractive(),
                            currentIsPrimaryNotification = isPrimaryNotification
                        )) {
                        AccessibilityIslandWindow.view?.expandForSelectedNotification()
                    }
                }
            }
        }
        refreshMediaController()
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        synchronized(lifecycleLock) {
            if (!listenerConnected) return
            // Always invalidate pending work, even if the notification now matches
            // an ignore rule; removal is authoritative for this system key.
            notificationSnapshotGate.onNotificationRemoved()
            notificationKeyEventGate.invalidate(sbn.key)
            NotificationStore.removeByKey(sbn.key)
        }
        refreshMediaController()
    }

    override fun onDestroy() {
        if (connectedInstance === this) connectedInstance = null
        synchronized(lifecycleLock) {
            lifecycleGeneration++
            listenerConnected = false
            NotificationStore.isPermissionGranted = false
            NotificationStore.clearAll()
            notificationKeyEventGate.clear()
            MediaBridge.attach(null)
        }
        super.onDestroy()
    }

    private fun isKeyguardLockedNow(): Boolean =
        (getSystemService(Context.KEYGUARD_SERVICE) as? android.app.KeyguardManager)
            ?.isKeyguardLocked ?: true

    private fun isDisplayInteractive(): Boolean =
        (getSystemService(Context.POWER_SERVICE) as? android.os.PowerManager)
            ?.isInteractive ?: false

    private fun refreshMediaController() {
        val requestState = synchronized(lifecycleLock) {
            if (!listenerConnected) return
            lifecycleGeneration to mediaRefreshGate.beginRefresh()
        }
        try {
            val sessions = getSystemService(Context.MEDIA_SESSION_SERVICE) as MediaSessionManager
            val activeList = sessions.getActiveSessions(
                ComponentName(this, NotificationAccessService::class.java)
            )
            val active = activeList.firstOrNull {
                it.playbackState?.state == PlaybackState.STATE_PLAYING
            } ?: activeList.firstOrNull()
            synchronized(lifecycleLock) {
                if (listenerConnected &&
                    lifecycleGeneration == requestState.first &&
                    mediaRefreshGate.isCurrent(requestState.second)
                ) {
                    if (active != null) {
                        // A non-empty snapshot supersedes any pending empty-session cleanup.
                        mediaEmptyClearGeneration++
                        MediaBridge.attach(active)
                    } else {
                        // MediaSessionManager can briefly return an empty snapshot while a
                        // player is transitioning/re-publishing its session. Do not make the
                        // island disappear on that transient read; confirm emptiness first.
                        val clearGeneration = ++mediaEmptyClearGeneration
                        val lifecycle = requestState.first
                        mainHandler.postDelayed({
                            synchronized(lifecycleLock) {
                                if (listenerConnected &&
                                    lifecycleGeneration == lifecycle &&
                                    mediaEmptyClearGeneration == clearGeneration
                                ) {
                                    MediaBridge.attach(null)
                                }
                            }
                        }, EMPTY_MEDIA_SESSION_GRACE_MS)
                    }
                }
            }
        } catch (e: SecurityException) {
            synchronized(lifecycleLock) {
                if (listenerConnected &&
                    lifecycleGeneration == requestState.first &&
                    mediaRefreshGate.isCurrent(requestState.second)
                ) {
                    NotificationStore.isPermissionGranted = false
                    MediaBridge.attach(null)
                }
            }
            Log.w(TAG, "Notification access not granted", e)
        } catch (e: Exception) {
            Log.w(TAG, "Unable to read media sessions", e)
        }
    }

    private fun syncActiveNotifications() {
        val requestState = synchronized(lifecycleLock) {
            if (!listenerConnected) return
            notificationSnapshotGate.beginSnapshot(lifecycleGeneration)
        }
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

    /**
     * Avoid feeding Android/One UI's own overlay-permission status notification
     * back into the island. Unrelated system notifications remain available.
     */
    private fun shouldIgnoreNotification(sbn: StatusBarNotification): Boolean {
        val hiddenPackages = getSharedPreferences(GlassTheme.PREFS_NAME, MODE_PRIVATE)
            .getStringSet("hidden_notification_packages", emptySet()).orEmpty()
        if (NotificationFilterPolicy.shouldIgnore(
                packageName = sbn.packageName,
                ownPackageName = applicationInfo.packageName,
                hiddenPackages = hiddenPackages
            )) return true
        val systemPackages = setOf(
            "android",
            "com.android.systemui",
            "com.google.android.permissioncontroller",
            "com.samsung.android.permissioncontroller"
        )
        if (sbn.packageName !in systemPackages) return false
        val extras = sbn.notification?.extras ?: return false
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
        val content = (title + " " + text).lowercase()
        val overlayIndicators = listOf(
            "显示在其他应用上层",
            "显示在其他应用上方",
            "正在其他应用上层显示",
            "显示在顶部",
            "draw over other apps",
            "display over other apps",
            "appear on top",
            "appearing on top"
        )
        val doNotDisturbIndicators = listOf(
            "勿扰模式", "请勿打扰", "免打扰模式",
            "do not disturb", "disturb mode", "dnd is on"
        )
        return overlayIndicators.any(content::contains) ||
            doNotDisturbIndicators.any(content::contains)
    }

    private fun processNotification(sbn: StatusBarNotification): NoticeItem? {
        // Defense in depth: no call path may turn DynamicGlass's own service
        // notification into an island item, including initial snapshots.
        if (sbn.packageName == applicationInfo.packageName) return null
        val notification = sbn.notification ?: return null
        val extras = notification.extras ?: return null
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()
        if (title.isBlank() && text.isBlank()) return null
        val appName = try {
            packageManager.getApplicationLabel(packageManager.getApplicationInfo(sbn.packageName, 0)).toString()
        } catch (_: Exception) { sbn.packageName }
        val isCall = notification.category == Notification.CATEGORY_CALL && sbn.isOngoing
        // Keep ordinary actions and all keyed reply inputs. Attachment-only inputs
        // are retained so the UI can reject unsupported mixed reply contracts safely.
        val actionCandidates = notification.actions.orEmpty().mapNotNull { action ->
            val label = action.title?.toString()?.trim().orEmpty()
            val pendingIntent = action.actionIntent ?: return@mapNotNull null
            if (label.isBlank()) return@mapNotNull null
            val declaredRemoteInputs = action.remoteInputs.orEmpty()
            // Preserve the fact that this is a reply action even when Android
            // exposes only data-only inputs (for example image attachments).
            // The current UI supports text/choice inputs, not URI attachments.
            val requiresReply = declaredRemoteInputs.isNotEmpty()
            // Preserve every declared input, including blank and duplicate keys.
            // The reply contract validator must see the original declaration and
            // reject malformed keys instead of silently sanitizing the contract.
            val remoteInputs = declaredRemoteInputs.toList()
            NoticeAction(
                label = if (requiresReply) "回复" else label.take(12),
                pendingIntent = pendingIntent,
                requiresReply = requiresReply,
                remoteInputs = remoteInputs
            )
        }
        // Keep the UI's two-action limit, but do not discard a reply action
        // merely because the notification placed ordinary actions before it.
        val actions = NoticeActionSelectionPolicy
            .selectIndices(actionCandidates.map { it.requiresReply }, maxActions = 2)
            .map(actionCandidates::get)
        val appIcon = try {
            val appDrawable = try { packageManager.getApplicationIcon(sbn.packageName) }
                catch (_: Exception) { notification.smallIcon?.loadDrawable(this) }
            appDrawable?.let { drawable ->
                val bitmap = Bitmap.createBitmap(48, 48, Bitmap.Config.ARGB_8888)
                val iconCanvas = Canvas(bitmap)
                drawable.setBounds(0, 0, 48, 48)
                drawable.draw(iconCanvas)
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
            contentIntent = notification.contentIntent,
            // Android O+ channel importance is the user's effective notification
            // priority. Fall back to the legacy per-notification value when the
            // channel is unavailable or this device is running an older API.
            priority = NotificationPriorityPolicy.fromChannelImportance(
                channelImportance = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    (getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager)
                        ?.getNotificationChannel(notification.channelId)
                        ?.importance
                } else {
                    null
                },
                legacyPriority = notification.priority
            )
        )
    }

    companion object {
        @Volatile
        private var connectedInstance: NotificationAccessService? = null

        fun refreshActiveNotifications() {
            connectedInstance?.syncActiveNotifications()
        }

        private const val TAG = "DynamicGlass-Listener"
        private const val EMPTY_MEDIA_SESSION_GRACE_MS = 2_500L
    }
}
