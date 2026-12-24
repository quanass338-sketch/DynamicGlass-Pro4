package com.example.dynamicglass

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log

class NotificationAccessService : NotificationListenerService() {
    override fun onListenerConnected() {
        super.onListenerConnected()
        NotificationStore.isPermissionGranted = true
        refreshMediaController()
        syncActiveNotifications()
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        NotificationStore.isPermissionGranted = false
        MediaBridge.attach(null)
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        if (sbn.packageName == packageName) return
        processNotification(sbn)?.let { NotificationStore.addOrUpdate(it) }
        refreshMediaController()
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        NotificationStore.removeByKey(sbn.key)
        refreshMediaController()
    }

    private fun refreshMediaController() {
        try {
            val sessions = getSystemService(Context.MEDIA_SESSION_SERVICE) as MediaSessionManager
            val activeList = sessions.getActiveSessions(
                ComponentName(this, NotificationAccessService::class.java)
            )
            val active = activeList.firstOrNull {
                it.playbackState?.state == PlaybackState.STATE_PLAYING
            } ?: activeList.firstOrNull()
            MediaBridge.attach(active)
        } catch (e: SecurityException) {
            NotificationStore.isPermissionGranted = false
            MediaBridge.attach(null)
            Log.w(TAG, "Notification access not granted", e)
        } catch (e: Exception) {
            Log.w(TAG, "Unable to read media sessions", e)
        }
    }

    private fun syncActiveNotifications() {
        try {
            val list = activeNotifications
                ?.filter { it.packageName != packageName }
                ?.mapNotNull { processNotification(it) }
                ?.sortedByDescending { it.timestamp }
                .orEmpty()
            NotificationStore.replaceAll(list)
        } catch (e: Exception) {
            Log.w(TAG, "Unable to synchronize active notifications", e)
        }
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
        // Expose only ordinary action buttons. RemoteInput actions are intentionally
        // withheld until a dedicated, focusable inline-reply surface is implemented.
        val actions = notification.actions.orEmpty().mapNotNull { action ->
            val label = action.title?.toString()?.trim().orEmpty()
            val pendingIntent = action.actionIntent
            if (label.isBlank() || pendingIntent == null ||
                action.remoteInputs?.isNotEmpty() == true) null
            else NoticeAction(label.take(12), pendingIntent, requiresReply = false)
        }.take(2)
        return NoticeItem(
            key = sbn.key,
            appName = appName,
            title = title.ifBlank { appName },
            text = text,
            isCall = isCall,
            timestamp = sbn.postTime,
            actions = actions
        )
    }

    companion object { private const val TAG = "DynamicGlass-Listener" }
}
