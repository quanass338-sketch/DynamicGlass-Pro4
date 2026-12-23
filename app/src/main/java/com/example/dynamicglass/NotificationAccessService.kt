package com.example.dynamicglass

import android.content.ComponentName
import android.content.Context
import android.media.session.PlaybackState
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log

/**
 * Reads notification content and active media sessions after the user grants
 * Android's notification-listener access in system settings.
 */
class NotificationAccessService : NotificationListenerService() {

    override fun onListenerConnected() {
        super.onListenerConnected()
        refreshMediaController()
        updateFromActiveNotifications()
    }

    override fun onListenerDisconnected() {
        MediaBridge.clear()
        super.onListenerDisconnected()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        updateNotification(sbn)
        refreshMediaController()
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        updateFromActiveNotifications()
        refreshMediaController()
    }

    private fun refreshMediaController() {
        try {
            val sessions = getActiveSessions(
                ComponentName(this, NotificationAccessService::class.java)
            )
            val active = sessions.firstOrNull {
                it.playbackState?.state == PlaybackState.STATE_PLAYING
            } ?: sessions.firstOrNull()

            // MediaBridge owns the controller, callback, playback state and album art.
            MediaBridge.attach(active)

            if (active == null) {
                clearSavedMedia()
                return
            }

            val metadata = active.metadata
            val title = metadata?.getString(android.media.MediaMetadata.METADATA_KEY_TITLE)
                .orEmpty().ifBlank { "未知曲目" }
            val artist = metadata?.getString(android.media.MediaMetadata.METADATA_KEY_ARTIST).orEmpty()
            val duration = metadata?.getLong(android.media.MediaMetadata.METADATA_KEY_DURATION) ?: 0L
            saveMedia(title, artist, duration)
        } catch (e: SecurityException) {
            Log.w(TAG, "Notification access is not enabled", e)
            MediaBridge.clear()
        } catch (e: Exception) {
            Log.w(TAG, "Unable to read active media sessions", e)
        }
    }

    private fun updateNotification(sbn: StatusBarNotification) {
        val n = sbn.notification
        val title = n.extras.getCharSequence(android.app.Notification.EXTRA_TITLE)?.toString().orEmpty()
        val body = n.extras.getCharSequence(android.app.Notification.EXTRA_TEXT)?.toString().orEmpty()
        if (title.isNotBlank() || body.isNotBlank()) {
            val isCall = n.category == android.app.Notification.CATEGORY_CALL ||
                (n.extras.getBoolean(android.app.Notification.EXTRA_ONGOING, false) &&
                    (title.contains("call", ignoreCase = true) ||
                        title.contains("通话") || body.contains("来电")))
            getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putString(KEY_NOTICE_TITLE, title)
                .putString(KEY_NOTICE_TEXT, body)
                .putBoolean(KEY_CALL_ACTIVE, isCall)
                .apply()
        }
    }

    private fun updateFromActiveNotifications() {
        try {
            activeNotifications?.lastOrNull()?.let { updateNotification(it) }
        } catch (e: Exception) {
            Log.w(TAG, "Unable to refresh active notifications", e)
        }
    }

    private fun saveMedia(title: String, artist: String, duration: Long) {
        getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY_MEDIA_TITLE, title)
            .putString(KEY_MEDIA_ARTIST, artist)
            .putLong(KEY_MEDIA_DURATION, duration.coerceAtLeast(0L))
            .apply()
    }

    private fun clearSavedMedia() {
        getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .remove(KEY_MEDIA_TITLE)
            .remove(KEY_MEDIA_ARTIST)
            .remove(KEY_MEDIA_DURATION)
            .apply()
    }

    companion object {
        private const val TAG = "DynamicGlass-Listener"
        const val PREFS = "dynamic_glass_state"
        const val KEY_MEDIA_TITLE = "media_title"
        const val KEY_MEDIA_ARTIST = "media_artist"
        const val KEY_NOTICE_TITLE = "notice_title"
        const val KEY_NOTICE_TEXT = "notice_text"
        const val KEY_CALL_ACTIVE = "call_active"
        const val KEY_MEDIA_DURATION = "media_duration"
    }
}
