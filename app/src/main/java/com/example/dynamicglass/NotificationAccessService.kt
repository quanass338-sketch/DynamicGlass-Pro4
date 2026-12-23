package com.example.dynamicglass

import android.content.ComponentName
import android.content.Context
import android.media.session.MediaController
import android.media.session.PlaybackState
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log

/**
 * Optional notification access bridge.
 * Android shows the system permission screen; the app never grants this permission itself.
 */
class NotificationAccessService : NotificationListenerService() {

    override fun onListenerConnected() {
        super.onListenerConnected()
        refreshMediaController()
        updateFromActiveNotifications()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        updateNotification(sbn)
        refreshMediaController()
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        updateFromActiveNotifications()
    }

    private fun refreshMediaController() {
        try {
            val sessions = getActiveSessions(
                ComponentName(this, NotificationAccessService::class.java)
            )
            val active = sessions.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING }
                ?: sessions.firstOrNull()
            MediaBridge.controller = active
            active?.metadata?.let { metadata ->
                val title = metadata.getString(android.media.MediaMetadata.METADATA_KEY_TITLE).orEmpty()
                val artist = metadata.getString(android.media.MediaMetadata.METADATA_KEY_ARTIST).orEmpty()
                val duration = metadata.getLong(android.media.MediaMetadata.METADATA_KEY_DURATION)
                val art = metadata.getBitmap(android.media.MediaMetadata.METADATA_KEY_ALBUM_ART)
                    ?: metadata.getBitmap(android.media.MediaMetadata.METADATA_KEY_ART)
                saveMedia(title.ifBlank { "正在播放" }, artist, duration)
                MediaBridge.albumArt = art
            }
        } catch (e: SecurityException) {
            Log.w("DynamicGlass", "Notification access is not enabled", e)
        } catch (e: Exception) {
            Log.w("DynamicGlass", "Unable to read active media sessions", e)
        }
    }

    private fun updateNotification(sbn: StatusBarNotification) {
        val n = sbn.notification
        val title = n.extras.getCharSequence(android.app.Notification.EXTRA_TITLE)?.toString().orEmpty()
        val body = n.extras.getCharSequence(android.app.Notification.EXTRA_TEXT)?.toString().orEmpty()
        if (title.isNotBlank() || body.isNotBlank()) {
            val isCall = n.category == android.app.Notification.CATEGORY_CALL ||
                n.extras.getBoolean(android.app.Notification.EXTRA_ONGOING, false) &&
                (title.contains("call", ignoreCase = true) ||
                 title.contains("通话") || body.contains("来电"))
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
        } catch (_: Exception) {}
    }

    private fun saveMedia(title: String, artist: String, duration: Long) {
        getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY_MEDIA_TITLE, title)
            .putString(KEY_MEDIA_ARTIST, artist)
            .putLong(KEY_MEDIA_DURATION, duration)
            .apply()
    }

    companion object {
        const val PREFS = "dynamic_glass_state"
        const val KEY_MEDIA_TITLE = "media_title"
        const val KEY_MEDIA_ARTIST = "media_artist"
        const val KEY_NOTICE_TITLE = "notice_title"
        const val KEY_NOTICE_TEXT = "notice_text"
        const val KEY_CALL_ACTIVE = "call_active"
        const val KEY_MEDIA_DURATION = "media_duration"
    }
}

object MediaBridge {
    @Volatile var controller: MediaController? = null
    @Volatile var albumArt: android.graphics.Bitmap? = null

    fun togglePlayback() {
        val c = controller ?: return
        val state = c.playbackState?.state
        if (state == PlaybackState.STATE_PLAYING) c.transportControls.pause()
        else c.transportControls.play()
    }

    fun seekBy(deltaMs: Long) {
        val c = controller ?: return
        val current = c.playbackState?.position ?: 0L
        val duration = c.metadata?.getLong(android.media.MediaMetadata.METADATA_KEY_DURATION) ?: Long.MAX_VALUE
        c.transportControls.seekTo((current + deltaMs).coerceIn(0L, duration.coerceAtLeast(0L)))
    }
}
