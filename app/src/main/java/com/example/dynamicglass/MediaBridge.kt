package com.example.dynamicglass

import android.graphics.Bitmap
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import java.lang.ref.WeakReference
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicLong

object MediaBridge {
    private const val TAG = "DynamicGlass-Media"
    private const val MAX_ART_SIZE = 256
    private val listeners = CopyOnWriteArrayList<() -> Unit>()
    private val mainHandler = Handler(Looper.getMainLooper())
    private val generationCounter = AtomicLong(0L)
    private val dispatchGate = MediaDispatchGate()

    @Volatile private var currentGeneration = 0L
    private val pendingSeek = MediaSeekState()
    private var activeCallback: MediaController.Callback? = null
    private var callbackRegistered = false
    private var lastRawArtRef: WeakReference<Bitmap>? = null
    private var lastArtMetaKey = ""
    private var cachedScaledArt: Bitmap? = null

    @Volatile var controller: MediaController? = null
        private set
    @Volatile var albumArt: Bitmap? = null
        private set
    @Volatile var title = "未在播放"
        private set
    @Volatile var artist = ""
        private set
    @Volatile var mediaId = ""
        private set
    @Volatile var isPlaying = false
        private set
    @Volatile var playbackStateCode = PlaybackState.STATE_NONE
        private set
    @Volatile var durationMs = 0L
        private set
    @Volatile var positionMs = 0L
        private set
    @Volatile var lastPositionUpdateTime = 0L
        private set
    @Volatile var playbackSpeed = 0f
        private set
    @Volatile var hasActiveSession = false
        private set
    @Volatile var canPlay = false
        private set
    @Volatile var canPause = false
        private set
    @Volatile var canSkipNext = false
        private set
    @Volatile var canSkipPrev = false
        private set
    @Volatile var canSeek = false
        private set

    private class SessionCallback(
        private val generation: Long,
        private val targetController: MediaController
    ) : MediaController.Callback() {
        override fun onPlaybackStateChanged(state: PlaybackState?) {
            runOnMain {
                if (generation != currentGeneration || controller !== targetController) return@runOnMain
                updatePlaybackState(state)
                notifyListenersNow()
            }
        }
        override fun onMetadataChanged(metadata: MediaMetadata?) {
            runOnMain {
                if (generation != currentGeneration || controller !== targetController) return@runOnMain
                updateFromMetadata(metadata)
                notifyListenersNow()
            }
        }
        override fun onSessionDestroyed() {
            runOnMain {
                if (generation != currentGeneration || controller !== targetController) return@runOnMain
                clearInternal()
            }
        }
    }

    private fun runOnMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) block() else mainHandler.post(block)
    }

    fun addListener(listener: () -> Unit) {
        if (!listeners.contains(listener)) listeners.add(listener)
    }
    fun removeListener(listener: () -> Unit) { listeners.remove(listener) }

    private fun notifyListenersNow() {
        listeners.forEach { listener ->
            try { listener() } catch (_: Exception) { }
        }
    }

    fun attach(newController: MediaController?) {
        val request = dispatchGate.issue()
        runOnMain {
            if (!dispatchGate.isCurrent(request)) return@runOnMain
            attachInternal(newController)
        }
    }

    private fun attachInternal(newController: MediaController?) {
        if (newController != null && controller === newController) {
            hasActiveSession = true
            ensureCallbackRegistered(newController)
            updatePlaybackState(newController.playbackState)
            updateFromMetadata(newController.metadata)
            notifyListenersNow()
            return
        }
        unregisterCurrentCallback()
        pendingSeek.clear()
        if (newController == null) {
            clearInternal()
            return
        }
        val gen = generationCounter.incrementAndGet()
        currentGeneration = gen
        controller = newController
        hasActiveSession = true
        updatePlaybackState(newController.playbackState)
        updateFromMetadata(newController.metadata)
        registerCallbackForController(newController, gen)
        notifyListenersNow()
    }

    private fun registerCallbackForController(target: MediaController, gen: Long) {
        val callback = SessionCallback(gen, target)
        activeCallback = callback
        callbackRegistered = try {
            target.registerCallback(callback, mainHandler)
            true
        } catch (e: Exception) {
            Log.w(TAG, "registerCallback failed, will retry on next attach", e)
            activeCallback = null
            false
        }
    }

    private fun ensureCallbackRegistered(target: MediaController) {
        if (!callbackRegistered || activeCallback == null) {
            registerCallbackForController(target, currentGeneration)
        }
    }

    private fun unregisterCurrentCallback() {
        val oldController = controller
        val oldCallback = activeCallback
        if (oldController != null && oldCallback != null) {
            try { oldController.unregisterCallback(oldCallback) }
            catch (e: Exception) { Log.w(TAG, "unregisterCallback failed", e) }
        }
        activeCallback = null
        callbackRegistered = false
    }

    private fun updateFromMetadata(metadata: MediaMetadata?) {
        if (metadata == null) {
            pendingSeek.clear()
            title = "未在播放"
            artist = ""
            mediaId = ""
            durationMs = 0L
            albumArt = null
            lastRawArtRef = null
            lastArtMetaKey = ""
            cachedScaledArt = null
            return
        }
        val rawTitle = metadata.getString(MediaMetadata.METADATA_KEY_TITLE).orEmpty()
        val rawArtist = metadata.getString(MediaMetadata.METADATA_KEY_ARTIST).orEmpty()
        val nextTitle = rawTitle.ifBlank { "未知曲目" }
        val nextMediaId = metadata.getString(MediaMetadata.METADATA_KEY_MEDIA_ID).orEmpty()
        val nextDuration = metadata.getLong(MediaMetadata.METADATA_KEY_DURATION).coerceAtLeast(0L)
        if (title != nextTitle || artist != rawArtist || mediaId != nextMediaId || durationMs != nextDuration) {
            // A pending seek belongs to the previous track, never carry it forward.
            pendingSeek.clear()
        }
        title = nextTitle
        artist = rawArtist
        mediaId = nextMediaId
        durationMs = nextDuration
        // Players expose artwork under different metadata keys. Read each
        // independently so a malformed/unsupported key cannot block fallbacks.
        val rawArt = MediaArtworkPolicy.firstAvailable(
            { metadata.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART) },
            { metadata.getBitmap(MediaMetadata.METADATA_KEY_ART) },
            { metadata.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON) },
            isUsable = { candidate -> !candidate.isRecycled }
        )
        albumArt = getOrScaleBitmap(rawArt, "$mediaId|$title|$artist|$durationMs")
    }

    private fun updatePlaybackState(state: PlaybackState?) {
        val code = state?.state ?: PlaybackState.STATE_NONE
        playbackStateCode = code
        val now = SystemClock.elapsedRealtime()
        val incomingPosition = (state?.position ?: 0L).coerceAtLeast(0L)
        val incomingUpdateTime = (state?.lastPositionUpdateTime ?: now).coerceAtLeast(0L)
        val rawSpeed = state?.playbackSpeed ?: 0f
        playbackSpeed = if (rawSpeed.isFinite() && rawSpeed >= 0f) rawSpeed else 0f
        val resolvedPosition = pendingSeek.resolve(
            incomingPositionMs = incomingPosition,
            incomingUpdateTimeMs = incomingUpdateTime,
            nowMs = now,
            isPlaying = code == PlaybackState.STATE_PLAYING,
            playbackSpeed = playbackSpeed
        )
        positionMs = resolvedPosition.positionMs
        lastPositionUpdateTime = resolvedPosition.updateTimeMs
        val actions = state?.actions ?: 0L
        hasActiveSession = controller != null
        canSeek = (actions and PlaybackState.ACTION_SEEK_TO) != 0L
        when (code) {
            PlaybackState.STATE_PLAYING -> {
                isPlaying = true
                canPlay = false
                canPause = (actions and PlaybackState.ACTION_PAUSE) != 0L ||
                    (actions and PlaybackState.ACTION_PLAY_PAUSE) != 0L
                canSkipNext = (actions and PlaybackState.ACTION_SKIP_TO_NEXT) != 0L
                canSkipPrev = (actions and PlaybackState.ACTION_SKIP_TO_PREVIOUS) != 0L
            }
            PlaybackState.STATE_PAUSED -> {
                isPlaying = false
                canPlay = (actions and PlaybackState.ACTION_PLAY) != 0L ||
                    (actions and PlaybackState.ACTION_PLAY_PAUSE) != 0L
                canPause = false
                canSkipNext = (actions and PlaybackState.ACTION_SKIP_TO_NEXT) != 0L
                canSkipPrev = (actions and PlaybackState.ACTION_SKIP_TO_PREVIOUS) != 0L
            }
            PlaybackState.STATE_STOPPED, PlaybackState.STATE_NONE -> {
                isPlaying = false
                canPlay = (actions and PlaybackState.ACTION_PLAY) != 0L
                canPause = false
                canSkipNext = false
                canSkipPrev = false
                canSeek = false
            }
            else -> {
                isPlaying = false
                canPlay = (actions and PlaybackState.ACTION_PLAY) != 0L ||
                    (actions and PlaybackState.ACTION_PLAY_PAUSE) != 0L
                canPause = (actions and PlaybackState.ACTION_PAUSE) != 0L
                canSkipNext = (actions and PlaybackState.ACTION_SKIP_TO_NEXT) != 0L
                canSkipPrev = (actions and PlaybackState.ACTION_SKIP_TO_PREVIOUS) != 0L
            }
        }
    }

    fun getCurrentPositionMs(): Long {
        val base = positionMs.coerceAtLeast(0L)
        val computed = if (isPlaying && lastPositionUpdateTime > 0L && playbackSpeed > 0f) {
            val delta = (SystemClock.elapsedRealtime() - lastPositionUpdateTime).coerceAtLeast(0L)
            val advanceDouble = delta.toDouble() * playbackSpeed.toDouble()
            val advance = if (advanceDouble.isFinite() && advanceDouble > 0.0) {
                advanceDouble.coerceAtMost((Long.MAX_VALUE - base).toDouble()).toLong()
            } else 0L
            safeAdd(base, advance)
        } else base
        return if (durationMs > 0L) computed.coerceIn(0L, durationMs) else computed.coerceAtLeast(0L)
    }

    private fun safeAdd(a: Long, b: Long): Long {
        return try { Math.addExact(a, b) }
        catch (_: ArithmeticException) { if (b > 0L) Long.MAX_VALUE else 0L }
    }

    private fun getOrScaleBitmap(bitmap: Bitmap?, metaKey: String): Bitmap? {
        if (bitmap == null) {
            lastRawArtRef = null
            lastArtMetaKey = ""
            cachedScaledArt = null
            return null
        }

        // MediaSession artwork can be released by its owner while metadata is
        // being refreshed. Read all cache-key inputs as one guarded snapshot;
        // a recycle between isRecycled, width/height, and generationId must not
        // escape the media callback and interrupt fallback/session updates.
        val dimensionsAndGeneration = try {
            if (bitmap.isRecycled) null
            else Triple(bitmap.width, bitmap.height, bitmap.generationId)
        } catch (_: Exception) {
            null
        }
        val (artWidth, artHeight, generationId) = dimensionsAndGeneration
            ?: run {
                lastRawArtRef = null
                lastArtMetaKey = ""
                cachedScaledArt = null
                return null
            }
        if (artWidth <= 0 || artHeight <= 0) {
            lastRawArtRef = null
            lastArtMetaKey = ""
            cachedScaledArt = null
            return null
        }

        val fullKey = "$metaKey|${artWidth}x${artHeight}|$generationId"
        val existing = cachedScaledArt
        if (lastRawArtRef?.get() === bitmap && lastArtMetaKey == fullKey &&
            existing != null && !existing.isRecycled) return existing
        val maxDim = maxOf(artWidth, artHeight)
        val result = if (maxDim <= MAX_ART_SIZE) bitmap else {
            val ratio = MAX_ART_SIZE.toFloat() / maxDim.toFloat()
            val w = (artWidth * ratio).toInt().coerceAtLeast(1)
            val h = (artHeight * ratio).toInt().coerceAtLeast(1)
            try { Bitmap.createScaledBitmap(bitmap, w, h, true) } catch (_: Exception) { bitmap }
        }
        lastRawArtRef = WeakReference(bitmap)
        lastArtMetaKey = fullKey
        cachedScaledArt = result
        return result
    }

    fun clear() {
        val request = dispatchGate.issue()
        runOnMain {
            if (!dispatchGate.isCurrent(request)) return@runOnMain
            clearInternal()
        }
    }

    private fun clearInternal() {
        currentGeneration = generationCounter.incrementAndGet()
        unregisterCurrentCallback()
        controller = null
        albumArt = null
        lastRawArtRef = null
        lastArtMetaKey = ""
        cachedScaledArt = null
        title = "未在播放"
        artist = ""
        mediaId = ""
        isPlaying = false
        playbackStateCode = PlaybackState.STATE_NONE
        durationMs = 0L
        positionMs = 0L
        pendingSeek.clear()
        lastPositionUpdateTime = 0L
        playbackSpeed = 0f
        hasActiveSession = false
        canPlay = false
        canPause = false
        canSkipNext = false
        canSkipPrev = false
        canSeek = false
        notifyListenersNow()
    }

    fun togglePlayback() {
        runOnMain {
            val c = controller ?: return@runOnMain
            try {
                if (isPlaying && canPause) c.transportControls.pause()
                else if (!isPlaying && canPlay) c.transportControls.play()
            } catch (e: Exception) { Log.w(TAG, "togglePlayback failed", e) }
        }
    }

    fun skipToNext() {
        runOnMain {
            if (!canSkipNext) return@runOnMain
            try { controller?.transportControls?.skipToNext() }
            catch (e: Exception) { Log.w(TAG, "skipToNext failed", e) }
        }
    }

    fun skipToPrevious() {
        runOnMain {
            if (!canSkipPrev) return@runOnMain
            try { controller?.transportControls?.skipToPrevious() }
            catch (e: Exception) { Log.w(TAG, "skipToPrevious failed", e) }
        }
    }

    fun seekToPosition(targetPositionMs: Long) {
        runOnMain {
            val c = controller ?: return@runOnMain
            if (!canSeek) return@runOnMain
            val previousPosition = positionMs
            val previousUpdateTime = lastPositionUpdateTime
            try {
                val target = if (durationMs > 0L) targetPositionMs.coerceIn(0L, durationMs) else targetPositionMs.coerceAtLeast(0L)
                val now = SystemClock.elapsedRealtime()
                pendingSeek.issue(target, now)
                positionMs = target
                lastPositionUpdateTime = now
                notifyListenersNow()
                c.transportControls.seekTo(target)
            } catch (e: Exception) {
                val rollback = pendingSeek.cancel(previousPosition, previousUpdateTime)
                positionMs = rollback.positionMs
                lastPositionUpdateTime = rollback.updateTimeMs
                notifyListenersNow()
                Log.w(TAG, "seekToPosition failed", e)
            }
        }
    }

    fun seekBy(deltaMs: Long) {
        runOnMain {
            if (controller == null || !canSeek) return@runOnMain
            val targetRaw = safeAdd(getCurrentPositionMs(), deltaMs)
            val target = if (durationMs > 0L) targetRaw.coerceIn(0L, durationMs)
                else targetRaw.coerceAtLeast(0L)
            seekToPosition(target)
        }
    }
}
