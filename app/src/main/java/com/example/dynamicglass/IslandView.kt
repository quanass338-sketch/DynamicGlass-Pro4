package com.example.dynamicglass

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.app.AlertDialog
import android.app.RemoteInput
import android.content.ClipData
import android.content.ClipboardManager
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import com.example.dynamicglass.animation.IslandAnimationController
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.os.PowerManager
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.util.Log
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.Toast
import android.widget.EditText
import android.text.InputType
import android.view.WindowManager
import java.text.BreakIterator
import java.util.Locale
import kotlin.math.abs
import kotlin.math.sin

/**
 * Compact Dynamic Island surface.
 *
 * The collapsed state is intentionally a small, solid-black capsule.
 * The expanded state remains a horizontal capsule instead of turning into
 * a large notification card.
 */
class IslandView(context: Context) : View(context) {
    private val density = resources.displayMetrics.density
    private val handler = Handler(Looper.getMainLooper())
    private val mediaVisualizer = MediaVisualizerController(context)
    private val animationController by lazy { IslandAnimationController(context, this) }

    private var expanded = false
    private var expansionProgress = 0f
    private val expansionSpring = IslandSpring(initialValue = 0f)
    private var expansionFrameTimeMs = 0L
    private val expansionSpringRunnable = object : Runnable {
        override fun run() {
            if (isPaused || !isAttachedToWindow) return
            val now = SystemClock.uptimeMillis()
            val dt = if (expansionFrameTimeMs == 0L) 1f / 60f else
                ((now - expansionFrameTimeMs) / 1000f).coerceIn(0f, 0.032f)
            expansionFrameTimeMs = now
            val moving = expansionSpring.step(dt)
            expansionProgress = expansionSpring.value
            requestLayout()
            invalidate()
            if (moving) handler.postDelayed(this, 16L) else expansionFrameTimeMs = 0L
        }
    }
    private var autoExpandedForCall = false
    private var callExpansionUserOverride = false
    private var lastCallState = CallStateStore.State.IDLE
    private var phase = 0f
    private var isPaused = false
    // Scale only the media panel's vertical content when a foldable cover
    // display or constrained window cannot provide the full 238dp layout.
    private var mediaLayoutScaleY = 1f
    private var lastClickTime = 0L
    private var noticeTransitionX = 0f
    private var noticeTransitionProgress = 1f
    private var outgoingNotice: NoticeItem? = null
    private var noticeDetailExpanded = false
    private var noticeDetailProgress = 0f
    private var noticeDetailAnimator: ValueAnimator? = null
    private var noticePageAnimator: ValueAnimator? = null
    private var noticePageProgress = 1f
    private var noticePageDirection = 1f
    private var noticeDetailOffset = 0
    private var noticeDetailKey: String? = null
    private var noticeTransitionAnimator: ValueAnimator? = null
    private var downX = 0f
    private var downY = 0f
    private var cachedTheme: GlassTheme? = null

    private val backgroundPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.BLACK
        style = Paint.Style.FILL
    }
    private val outerRimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(2.6f)
    }
    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(1f)
    }
    private val innerRimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(24, 255, 255, 255)
        style = Paint.Style.STROKE
        strokeWidth = dp(0.65f)
    }
    private val innerCapsuleRect = RectF()
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = dp(12f)
        typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
    }
    private val secondaryPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(190, 195, 205)
        textSize = dp(10f)
    }
    private val accentPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.FILL
    }
    private val controlPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(42, 255, 255, 255)
        style = Paint.Style.FILL
    }
    private val dividerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(55, 255, 255, 255)
        strokeWidth = dp(1f)
    }

    private val capsuleRect = RectF()
    private val prevMediaRect = RectF()
    private val playMediaRect = RectF()
    private val nextMediaRect = RectF()
    private val otpRect = RectF()
    private val prevNoticeRect = RectF()
    private val nextNoticeRect = RectF()
    private val firstActionRect = RectF()
    private val secondActionRect = RectF()
    private val undoRect = RectF()
    private val timerToggleRect = RectF()
    private val timerResetRect = RectF()
    private val mediaProgressRect = RectF()
    private val mediaProgressHitRect = RectF()
    private val albumArtRect = RectF()
    private val appIconRect = RectF()
    private val noticeDetailRect = RectF()
    private val albumArtClip = Path()
    private val albumArtPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

    private var observedAlbumArt: android.graphics.Bitmap? = null
    private var previousAlbumArt: android.graphics.Bitmap? = null
    private var albumArtTransitionProgress = 1f
    private var albumArtTransitionAnimator: ValueAnimator? = null
    private var observedMediaTextIdentity = "${MediaBridge.title}|${MediaBridge.artist}|${MediaBridge.durationMs}"
    private var previousMediaTitle: String? = null
    private var previousMediaArtist: String? = null

    private enum class TouchTarget {
        NONE, CAPSULE, OPEN_NOTICE_APP, NOTICE_DETAIL, MEDIA_PREV, MEDIA_PLAY, MEDIA_NEXT, MEDIA_SEEK, OTP_COPY, NOTICE_PREV, NOTICE_NEXT, ACTION_ONE, ACTION_TWO, UNDO_DISMISS, TIMER_TOGGLE, TIMER_RESET
    }

    private var pressedTarget = TouchTarget.NONE
    private var isSeekingMedia = false
    private var seekPreviewPositionMs = 0L
    private var seekStartPositionMs = 0L
    private var seekControllerIdentity: Any? = null
    private var seekTrackIdentity = ""
    private var hasDispatchedMediaSeek = false
    private val mediaSeekThrottle = MediaSeekThrottle()
    private var transitionIncomingKey: String? = null
    private var liveActivityTransitionProgress = 1f
    private var liveActivityTransitionAnimator: ValueAnimator? = null
    private var lastLiveActivityIdentity: String? = null
    private var liveActivityStageProgress = 1f
    private var liveActivityStageAnimator: ValueAnimator? = null
    private var lastLiveActivityStageIdentity: String? = null
    private var liveActivityStageGeneration = 0L
    private var secondaryLiveActivityTransitionProgress = 1f
    private var secondaryLiveActivityTransitionAnimator: ValueAnimator? = null
    private var lastSecondaryLiveActivityIdentity: String? = null
    private var secondaryLiveActivityTransitionGeneration = 0L
    private var secondaryLiveActivityStageProgress = 1f
    private var secondaryLiveActivityStageAnimator: ValueAnimator? = null
    private var lastSecondaryLiveActivityStageIdentity: String? = null
    private var secondaryLiveActivityStageGeneration = 0L
    private var lastSecondaryLiveActivitySnapshot: LiveActivityStore.Snapshot? = null
    private var outgoingSecondaryLiveActivity: LiveActivityPresentation? = null
    private var secondaryLiveActivityExitProgress = 1f
    private var secondaryLiveActivityExitAnimator: ValueAnimator? = null
    private var secondaryLiveActivityExitGeneration = 0L
    private var specialMotionProgress = 1f
    private var specialMotionAnimator: ValueAnimator? = null
    private var lastSpecialIdentity: String? = null
    private var specialMotionGeneration = 0L
    private var liveActivityTransitionGeneration = 0L
    private var lastCollapsedNoticeKey: String? = null
    private var notificationIconProgress = 1f
    private var notificationIconAnimator: ValueAnimator? = null
    private var notificationIconGeneration = 0L
    private var notificationAnimationKind = NotificationAnimationKind.GENERIC
    private val notificationRipplePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.STROKE
        strokeWidth = dp(1.4f)
    }
    private var lastBatteryPluggedIn: Boolean? = null
    private var batteryTransitionProgress = 1f
    private var batteryTransition: BatteryTransitionPolicy.Transition? = null
    private var batteryTransitionAnimator: ValueAnimator? = null
    private var batteryTransitionGeneration = 0L

    private val stateUpdateListener: () -> Unit = {
        if (!isPaused) {
            syncAudioVisualizer()
            syncBatteryConnectionTransition()
            syncBatteryAnimation()
            syncAlbumArtTransition()
            syncNotificationIconAnimation()
            syncLiveActivityTransition()
            syncLiveActivityStageTransition()
            syncSecondaryLiveActivityTransitions()
            syncSpecialAnimation()
            syncCallPulseAnimation()
            syncOtpPulseAnimation()
            if (isSeekingMedia && !isSeekSessionCurrent()) {
                // The media session or track changed mid-gesture. Do not send the
                // old drag target (or its rollback) to the newly active session.
                resetMediaSeekGesture()
            }
            val currentNotice = NotificationStore.queueSnapshot().current

            // Detail mode belongs to one notification only. Close it when that
            // item is replaced/removed, becomes an OTP, or a timer takes priority.
            if (noticeDetailExpanded &&
                (TimerStore.state != TimerStore.State.IDLE ||
                    currentNotice == null ||
                    currentNotice.otpCode != null ||
                    currentNotice.key != noticeDetailKey)) {
                exitNoticeDetail()
            }

            // A burst of incoming notifications can evict the selected item while
            // its transition is running. Never keep animating toward a stale key.
            val expectedKey = transitionIncomingKey
            if (expectedKey != null && noticeTransitionAnimator?.isRunning == true &&
                currentNotice?.key != expectedKey) {
                val staleAnimator = noticeTransitionAnimator
                noticeTransitionAnimator = null
                staleAnimator?.cancel()
                outgoingNotice = null
                transitionIncomingKey = null
                noticeTransitionProgress = 1f
                noticeTransitionX = 0f
            }
            scheduleAnimationLoop()
            invalidate()
        }
    }
    private val callStateListener: () -> Unit = {
        if (!isPaused) {
            syncSpecialAnimation()
            syncCallPulseAnimation()
            val currentCallState = CallStateStore.state
            if (lastCallState == CallStateStore.State.IDLE &&
                currentCallState != CallStateStore.State.IDLE) {
                callExpansionUserOverride = false
                autoExpandedForCall = false
            }
            when (currentCallState) {
                CallStateStore.State.RINGING, CallStateStore.State.OFFHOOK -> {
                    if (!expanded && !callExpansionUserOverride) {
                        setExpandedState(true)
                        autoExpandedForCall = true
                    }
                }
                CallStateStore.State.ENDED -> {
                    if (autoExpandedForCall && !callExpansionUserOverride) {
                        setExpandedState(false)
                    }
                    autoExpandedForCall = false
                }
                CallStateStore.State.IDLE -> {
                    if (autoExpandedForCall && !callExpansionUserOverride) {
                        setExpandedState(false)
                    }
                    autoExpandedForCall = false
                    callExpansionUserOverride = false
                }
            }
            lastCallState = currentCallState
            scheduleAnimationLoop()
            invalidate()
        }
    }

    private val animRunnable = object : Runnable {
        override fun run() {
            if (isPaused || !isAttachedToWindow) return
            val theme = GlassTheme.getCurrent(context)
            // Refresh playback progress at ~60 FPS while expanded. Keep the
            // animated theme's visual phase tied to its original 80 ms cadence.
            val powerSaveMode = (context.getSystemService(Context.POWER_SERVICE) as? PowerManager)
                ?.isPowerSaveMode == true
            val batteryAnimating = IslandActivityScheduler.primaryActivity() == IslandActivityScheduler.Activity.BATTERY &&
                BatteryVisualState.from(BatteryStatusStore.snapshot()) == BatteryVisualState.CHARGING
            val intervalMs = when {
                expanded && MediaBridge.isPlaying -> if (powerSaveMode) 33L else 16L
                MediaBridge.isPlaying -> if (powerSaveMode) 120L else 66L
                expanded && CallStateStore.state == CallStateStore.State.OFFHOOK -> 1000L
                batteryAnimating -> if (powerSaveMode) 240L else 80L
                theme.isAnimated -> if (powerSaveMode) 240L else 80L
                else -> return
            }
            if (theme.isAnimated || batteryAnimating) {
                phase = (phase + 0.045f * (intervalMs / 80f)) % (Math.PI.toFloat() * 2f)
            }
            invalidate()
            handler.postDelayed(this, intervalMs)
        }
    }

    private fun syncAudioVisualizer() {
        if (isPaused || !isAttachedToWindow || !MediaBridge.isPlaying) {
            mediaVisualizer.stop()
        } else {
            mediaVisualizer.startIfAllowed()
        }
    }

    private fun scheduleAnimationLoop() {
        handler.removeCallbacks(animRunnable)
        if (isPaused || !isAttachedToWindow) return
        val theme = GlassTheme.getCurrent(context)
        val batteryAnimating = IslandActivityScheduler.primaryActivity() == IslandActivityScheduler.Activity.BATTERY &&
            BatteryVisualState.from(BatteryStatusStore.snapshot()) == BatteryVisualState.CHARGING
        if (theme.isAnimated || MediaBridge.isPlaying || batteryAnimating ||
            (expanded && CallStateStore.state == CallStateStore.State.OFFHOOK)) {
            handler.post(animRunnable)
        }
    }

    init {
        contentDescription = "DynamicGlass 灵动岛，点击展开或收起"
        isClickable = true
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        NotificationStore.addListener(stateUpdateListener)
        MediaBridge.addListener(stateUpdateListener)
        BatteryStatusStore.addListener(stateUpdateListener)
        TimerStore.addListener(stateUpdateListener)
        CallStateStore.addListener(callStateListener)
        LiveActivityStore.addListener(stateUpdateListener)
        syncAudioVisualizer()
        lastBatteryPluggedIn = BatteryStatusStore.snapshot()?.pluggedIn
        syncBatteryAnimation()
        callStateListener()
        syncNotificationIconAnimation()
        syncSpecialAnimation()
        syncLiveActivityTransition()
        syncLiveActivityStageTransition()
        syncSecondaryLiveActivityTransitions()
        syncCallPulseAnimation()
        syncOtpPulseAnimation()
        startExpansionSpringIfNeeded()
        scheduleAnimationLoop()
    }

    override fun onDetachedFromWindow() {
        NotificationStore.removeListener(stateUpdateListener)
        MediaBridge.removeListener(stateUpdateListener)
        BatteryStatusStore.removeListener(stateUpdateListener)
        TimerStore.removeListener(stateUpdateListener)
        CallStateStore.removeListener(callStateListener)
        LiveActivityStore.removeListener(stateUpdateListener)
        handler.removeCallbacks(animRunnable)
        mediaVisualizer.stop()
        animationController.stopAll()
        val detachedTransition = noticeTransitionAnimator
        noticeTransitionAnimator = null
        detachedTransition?.cancel()
        outgoingNotice = null
        transitionIncomingKey = null
        noticeTransitionProgress = 1f
        handler.removeCallbacks(expansionSpringRunnable)
        expansionFrameTimeMs = 0L
        noticeDetailAnimator?.cancel()
        noticeDetailAnimator = null
        noticePageAnimator?.cancel()
        noticePageAnimator = null
        albumArtTransitionAnimator?.cancel()
        notificationIconGeneration++
        notificationIconAnimator?.cancel()
        notificationIconAnimator = null
        notificationIconProgress = 1f
        lastCollapsedNoticeKey = null
        liveActivityTransitionGeneration++
        liveActivityTransitionAnimator?.cancel()
        liveActivityTransitionAnimator = null
        liveActivityStageGeneration++
        liveActivityStageAnimator?.cancel()
        liveActivityStageAnimator = null
        secondaryLiveActivityTransitionGeneration++
        secondaryLiveActivityTransitionAnimator?.cancel()
        secondaryLiveActivityTransitionAnimator = null
        secondaryLiveActivityTransitionProgress = 1f
        lastSecondaryLiveActivityIdentity = null
        secondaryLiveActivityStageGeneration++
        secondaryLiveActivityStageAnimator?.cancel()
        secondaryLiveActivityStageAnimator = null
        secondaryLiveActivityStageProgress = 1f
        lastSecondaryLiveActivityStageIdentity = null
        secondaryLiveActivityExitGeneration++
        secondaryLiveActivityExitAnimator?.cancel()
        secondaryLiveActivityExitAnimator = null
        secondaryLiveActivityExitProgress = 1f
        outgoingSecondaryLiveActivity = null
        lastSecondaryLiveActivitySnapshot = null
        specialMotionGeneration++
        specialMotionAnimator?.cancel()
        specialMotionAnimator = null
        batteryTransitionGeneration++
        batteryTransitionAnimator?.cancel()
        batteryTransitionAnimator = null
        batteryTransition = null
        albumArtTransitionAnimator = null
        previousAlbumArt = null
        observedAlbumArt = MediaBridge.albumArt
        observedMediaTextIdentity = mediaTextIdentity()
        previousMediaTitle = null
        previousMediaArtist = null
        albumArtTransitionProgress = 1f
        super.onDetachedFromWindow()
    }

    fun pauseAnimation() {
        isPaused = true
        mediaVisualizer.stop()
        animationController.stopAll()
        handler.removeCallbacks(animRunnable)
        notificationIconGeneration++
        notificationIconAnimator?.cancel()
        notificationIconAnimator = null
        notificationIconProgress = 1f
        lastCollapsedNoticeKey = null
        specialMotionGeneration++
        specialMotionAnimator?.cancel()
        specialMotionAnimator = null
        batteryTransitionGeneration++
        batteryTransitionAnimator?.cancel()
        batteryTransitionAnimator = null
        batteryTransition = null
        batteryTransitionProgress = 1f
        lastSpecialIdentity = null
        liveActivityTransitionGeneration++
        liveActivityTransitionAnimator?.cancel()
        liveActivityTransitionAnimator = null
        liveActivityStageGeneration++
        liveActivityStageAnimator?.cancel()
        liveActivityStageAnimator = null
        secondaryLiveActivityTransitionGeneration++
        secondaryLiveActivityTransitionAnimator?.cancel()
        secondaryLiveActivityTransitionAnimator = null
        secondaryLiveActivityTransitionProgress = 1f
        secondaryLiveActivityStageGeneration++
        secondaryLiveActivityStageAnimator?.cancel()
        secondaryLiveActivityStageAnimator = null
        secondaryLiveActivityStageProgress = 1f
        lastSecondaryLiveActivityIdentity = null
        lastSecondaryLiveActivityStageIdentity = null
        secondaryLiveActivityExitGeneration++
        secondaryLiveActivityExitAnimator?.cancel()
        secondaryLiveActivityExitAnimator = null
        secondaryLiveActivityExitProgress = 1f
        outgoingSecondaryLiveActivity = null
        lastSecondaryLiveActivitySnapshot = null
    }

    fun resumeAnimation() {
        if (!isPaused) return
        isPaused = false
        syncAudioVisualizer()
        syncNotificationIconAnimation()
        syncBatteryAnimation()
        syncSpecialAnimation()
        syncLiveActivityTransition()
        syncLiveActivityStageTransition()
        syncSecondaryLiveActivityTransitions()
        syncCallPulseAnimation()
        syncOtpPulseAnimation()
        startExpansionSpringIfNeeded()
        scheduleAnimationLoop()
        callStateListener()
        invalidate()
    }

    fun refreshConfig() {
        cachedTheme = null
        syncAudioVisualizer()
        scheduleAnimationLoop()
        requestLayout()
        invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val prefs = context.getSharedPreferences(GlassTheme.PREFS_NAME, Context.MODE_PRIVATE)
        val displayWidthPx = resources.displayMetrics.widthPixels
        val constrainedWidthPx = when (MeasureSpec.getMode(widthMeasureSpec)) {
            MeasureSpec.EXACTLY, MeasureSpec.AT_MOST ->
                minOf(displayWidthPx, MeasureSpec.getSize(widthMeasureSpec))
            else -> displayWidthPx
        }
        // Foldable cover-screen and split-window bounds can be narrower than the
        // display metrics snapshot. Respect the actual parent constraint as well.
        val screenWidthDp = (constrainedWidthPx / density).toInt()
        val maxWidthDp = (screenWidthDp - 24).coerceAtLeast(120)
        val baseWidthDp = prefs.getInt("width_dp", 132).coerceIn(120, maxWidthDp)
        // Interpolate both axes so the compact capsule physically morphs into
        // the wider island instead of jumping to its expanded bounds.
        val compactWidthDp = baseWidthDp.coerceAtMost(maxWidthDp).toFloat()
        // Give the expanded island enough horizontal room for album metadata and
        // three media controls while still respecting the physical screen bounds.
        val mediaShowcase = MediaBridge.hasActiveSession &&
            IslandActivityScheduler.usesMediaShowcase(IslandActivityScheduler.primaryActivity())
        val expandedWidthDp = if (mediaShowcase) maxWidthDp.coerceAtMost(320).toFloat() else (baseWidthDp + 132).coerceAtMost((screenWidthDp - 16).coerceAtLeast(120)).toFloat()
        val compactHeightDp = 38f
        val heightMode = MeasureSpec.getMode(heightMeasureSpec)
        val availableHeightDp = if (heightMode == MeasureSpec.UNSPECIFIED) {
            Float.POSITIVE_INFINITY
        } else {
            MeasureSpec.getSize(heightMeasureSpec) / density
        }
        // Keep a small safety margin for rounded display edges and inset changes.
        // The content and its hit targets use this same scale below.
        mediaLayoutScaleY = if (mediaShowcase && availableHeightDp.isFinite()) {
            ((availableHeightDp - 6f).coerceAtLeast(compactHeightDp) / 238f).coerceIn(0.5f, 1f)
        } else {
            1f
        }
        val hasSecondaryLiveActivity =
            IslandActivityScheduler.primaryActivity() == IslandActivityScheduler.Activity.LIVE_ACTIVITY &&
                IslandActivityScheduler.liveActivitySlots().secondary != null
        val expandedHeightDp = if (mediaShowcase) 238f * mediaLayoutScaleY
            else LiveActivitySlotLayoutPolicy.expandedHeightDp(
                hasSecondaryActivity = hasSecondaryLiveActivity,
                noticeDetailProgress = noticeDetailProgress
            )
        val progress = expansionProgress.coerceIn(0f, 1f)
        val measuredWidthDp = compactWidthDp + (expandedWidthDp - compactWidthDp) * progress
        val measuredHeightDp = compactHeightDp + (expandedHeightDp - compactHeightDp) * progress
        val measuredHeightPx = resolveSize(dpInt(measuredHeightDp.toInt()), heightMeasureSpec)
        setMeasuredDimension(dpInt(measuredWidthDp.toInt()), measuredHeightPx)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        capsuleRect.set(dp(1f), dp(1f), w - dp(1f), h - dp(1f))
        updateControlRects(w.toFloat())
    }

    /**
     * Shared trailing-space calculation for notification text and its controls.
     * Keep this in sync with the actual action/undo/navigation hit targets.
     */
    private fun liveActivityOwnsNoticePreview(notice: NoticeItem?): Boolean =
        TimerStore.state == TimerStore.State.IDLE &&
            notice?.otpCode == null &&
            LiveActivityStore.snapshot() != null

    private fun notificationControlsWidth(notice: NoticeItem?, count: Int): Float = when {
        NotificationStore.hasUndo() -> dp(70f)
        liveActivityOwnsNoticePreview(notice) && count > 1 -> dp(82f)
        liveActivityOwnsNoticePreview(notice) -> dp(8f)
        (notice?.actions?.size ?: 0) > 1 -> dp(116f)
        notice?.actions?.isNotEmpty() == true -> dp(62f)
        count > 1 -> dp(82f)
        else -> dp(8f)
    }

    private fun updateControlRects(w: Float) {
        val buttonSize = dp(28f)
        val top = dp(7f)
        nextMediaRect.set(w - dp(10f) - buttonSize, top, w - dp(10f), top + buttonSize)
        playMediaRect.set(nextMediaRect.left - dp(5f) - buttonSize, top,
            nextMediaRect.left - dp(5f), top + buttonSize)
        prevMediaRect.set(playMediaRect.left - dp(5f) - buttonSize, top,
            playMediaRect.left - dp(5f), top + buttonSize)

        otpRect.set(dp(14f), dp(48f), dp(132f), dp(72f))
        val noticeButtonSize = dp(22f)
        val detailProgress = noticeDetailProgress.coerceIn(0f, 1f)
        val noticeTop = dp(48f + 30f * detailProgress)
        nextNoticeRect.set(w - dp(12f) - noticeButtonSize, noticeTop,
            w - dp(12f), noticeTop + noticeButtonSize)
        prevNoticeRect.set(nextNoticeRect.left - dp(4f) - noticeButtonSize, noticeTop,
            nextNoticeRect.left - dp(4f), noticeTop + noticeButtonSize)
        val actionWidth = dp(50f)
        val actionGap = dp(5f)
        val detailNotice = NotificationStore.getCurrent()
        val detailActions = if (NotificationStore.hasUndo() || TimerStore.state != TimerStore.State.IDLE) {
            emptyList()
        } else {
            detailNotice?.actions.orEmpty()
        }
        secondActionRect.set(w - dp(12f) - actionWidth, noticeTop,
            w - dp(12f), noticeTop + noticeButtonSize)
        if (detailActions.size <= 1) {
            // A single action is right-aligned; do not leave an unused button slot.
            firstActionRect.set(secondActionRect)
        } else {
            firstActionRect.set(secondActionRect.left - actionGap - actionWidth, noticeTop,
                secondActionRect.left - actionGap, noticeTop + noticeButtonSize)
        }
        undoRect.set(w - dp(66f), noticeTop, w - dp(12f), noticeTop + noticeButtonSize)
        timerToggleRect.set(w - dp(68f), noticeTop, w - dp(12f), noticeTop + noticeButtonSize)
        timerResetRect.set(w - dp(126f), noticeTop, w - dp(74f), noticeTop + noticeButtonSize)
        val iconTop = dp(54f + 24f * detailProgress)
        appIconRect.set(dp(14f), iconTop, dp(28f), iconTop + dp(14f))
        val detailControlsWidth = notificationControlsWidth(detailNotice, NotificationStore.getCount())
        val detailTextRight = (w - detailControlsWidth - dp(8f)).coerceAtLeast(dp(36f))
        noticeDetailRect.set(dp(34f), dp(47f), detailTextRight, dp(73f + 49f * detailProgress))
        val mediaShowcase = expansionProgress > 0.5f && MediaBridge.hasActiveSession &&
            IslandActivityScheduler.usesMediaShowcase(IslandActivityScheduler.primaryActivity())
        if (mediaShowcase) {
            val scaleY = mediaLayoutScaleY
            val controlY = dp(184f) * scaleY
            val controlSize = dp(38f) * scaleY
            val center = w / 2f
            playMediaRect.set(center - controlSize / 2f, controlY, center + controlSize / 2f, controlY + controlSize)
            prevMediaRect.set(center - dp(82f), controlY + dp(3f) * scaleY,
                center - dp(44f), controlY + dp(35f) * scaleY)
            nextMediaRect.set(center + dp(44f), controlY + dp(3f) * scaleY,
                center + dp(82f), controlY + dp(35f) * scaleY)
            mediaProgressRect.set(dp(28f), dp(143f) * scaleY, w - dp(28f), dp(145f) * scaleY)
            mediaProgressHitRect.set(mediaProgressRect.left, dp(134f) * scaleY,
                mediaProgressRect.right, dp(153f) * scaleY)
            albumArtRect.set(dp(12f), dp(12f) * scaleY, dp(42f), dp(42f) * scaleY)
        } else {
            albumArtRect.set(dp(12f), dp(7f), dp(42f), dp(37f))
            mediaProgressRect.set(dp(50f), dp(39f), (w - dp(112f)).coerceAtLeast(dp(55f)), dp(41f))
            mediaProgressHitRect.set(mediaProgressRect.left, dp(33f), mediaProgressRect.right, dp(44f))
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val mediaShowcase = MediaBridge.hasActiveSession &&
            IslandActivityScheduler.usesMediaShowcase(IslandActivityScheduler.primaryActivity())
        // Interpolate the media surface's corner radius with the spring instead of
        // switching abruptly at 50% expansion. Other layouts remain fully pill-shaped.
        val radius = if (mediaShowcase) dp(19f + 15f * expansionProgress.coerceIn(0f, 1f)) else height / 2f
        // Use Path clipping for broad Android Canvas compatibility. The same
        // rounded geometry is shared by both content layers during animation.
        val capsuleClipPath = Path().apply {
            addRoundRect(capsuleRect, radius, radius, Path.Direction.CW)
        }

        // Flat Dynamic Island finish: opaque pure-black surface with no glass
        // tint, gradient, reflective rim, glow, or decorative border.
        backgroundPaint.color = Color.BLACK
        canvas.drawRoundRect(capsuleRect, radius, radius, backgroundPaint)

        // Keep theme accent colors for media progress and controls only.
        accentPaint.color = GlassTheme.getCurrent(context).accentColor
        // Ease content opacity independently from the capsule's size animation.
        // This keeps labels and controls from appearing abruptly during morphing.
        val rawProgress = expansionProgress.coerceIn(0f, 1f)
        val contentProgress = rawProgress * rawProgress * (3f - 2f * rawProgress)
        val collapsedAlpha = (255f * (1f - contentProgress)).toInt().coerceIn(0, 255)
        val expandedAlpha = (255f * contentProgress).toInt().coerceIn(0, 255)

        // Clip both visual states to the same animated rounded capsule silhouette.
        if (collapsedAlpha > 0) {
            val save = canvas.saveLayerAlpha(capsuleRect, collapsedAlpha)
            canvas.clipPath(capsuleClipPath)
            drawCollapsed(canvas)
            canvas.restoreToCount(save)
        }
        if (expandedAlpha > 0) {
            val activity = IslandActivityScheduler.primaryActivity()
            val animateExpandedContent = IslandActivityTransitionPolicy.usesExpandedContentEntrance(
                activity, CallStateStore.state.name
            )
            val transitionProgress = if (animateExpandedContent) {
                specialMotionProgress.coerceIn(0f, 1f)
            } else {
                1f
            }
            val layerAlpha = (expandedAlpha * transitionProgress).toInt().coerceIn(0, 255)
            val save = canvas.saveLayerAlpha(capsuleRect, layerAlpha)
            canvas.clipPath(capsuleClipPath)
            if (animateExpandedContent && transitionProgress < 1f) {
                canvas.translate(0f, dp((1f - transitionProgress) * 6f))
            }
            drawExpanded(canvas)
            canvas.restoreToCount(save)
        }
    }

    private fun drawCollapsed(canvas: Canvas) {
        val notice = NotificationStore.getCurrent()
        val hasMedia = MediaBridge.hasActiveSession
        val battery = BatteryStatusStore.snapshot()
        val liveActivity = LiveActivityStore.snapshot()
        val livePresentation = LiveActivityFormatter.format(liveActivity)
        val label = when (IslandActivityScheduler.primaryActivity()) {
            IslandActivityScheduler.Activity.CALL -> CallStateStore.displayLabel()
            IslandActivityScheduler.Activity.TIMER -> "计时 " + TimerStore.formattedRemaining()
            IslandActivityScheduler.Activity.PLAYING_MEDIA,
            IslandActivityScheduler.Activity.PAUSED_MEDIA -> if (MediaBridge.title.isNotBlank()) truncate(MediaBridge.title, 18) else "媒体播放"
            IslandActivityScheduler.Activity.OTP -> "验证码 · ${notice?.otpCode.orEmpty()}"
            IslandActivityScheduler.Activity.LIVE_ACTIVITY -> livePresentation?.compactLabel?.let { truncate(it, 30) } ?: "实时活动"
            IslandActivityScheduler.Activity.NOTIFICATION -> notice?.title?.takeIf { it.isNotBlank() }?.let { truncate(it, 18) } ?: "新通知"
            IslandActivityScheduler.Activity.BATTERY -> when {
                battery?.fullyCharged == true -> "已充满 · 100%"
                battery?.charging == true -> "充电中 · ${battery.levelPercent}%"
                battery?.pluggedIn == true -> "充电保护 · ${battery.levelPercent}%"
                else -> "电量 ${battery?.levelPercent ?: 0}%"
            }
            IslandActivityScheduler.Activity.IDLE -> "DynamicGlass"
        }

        // A small live indicator replaces the old centered product-name label.
        val centerY = height / 2f
        val primaryActivity = IslandActivityScheduler.primaryActivity()
        if (primaryActivity == IslandActivityScheduler.Activity.NOTIFICATION && notice?.appIcon != null) {
            drawCollapsedNotificationIcon(canvas, notice.appIcon!!, centerY)
        } else if (primaryActivity == IslandActivityScheduler.Activity.PLAYING_MEDIA) {
            for (i in 0..3) {
                val barHeight = dp(5f + ((i + 1) * 2f * (0.5f + 0.5f * sin(phase + i).toDouble())).toFloat())
                val x = dp(15f + i * 4f)
                canvas.drawRoundRect(x, centerY - barHeight / 2f, x + dp(2.5f),
                    centerY + barHeight / 2f, dp(2f), dp(2f), accentPaint)
            }
        } else {
            drawSpecialIndicator(canvas, primaryActivity, centerY)
        }

        textPaint.textSize = dp(11.5f)
        val baseline = centerY - (textPaint.ascent() + textPaint.descent()) / 2f
        // Flip5's selfie camera occupies the center of the top cutout. Keep a
        // physical text-free corridor there and render the compact label in
        // two independently fitted segments on either side.
        val cameraGapHalf = dp(17f)
        val leftTextX = dp(34f)
        val leftTextWidth = (width / 2f - cameraGapHalf - leftTextX).coerceAtLeast(0f)
        val rightTextX = width / 2f + cameraGapHalf
        val rightTextWidth = (width - dp(14f) - rightTextX).coerceAtLeast(0f)
        val (leftLabel, rightLabel) = splitTextAroundCamera(label, leftTextWidth, rightTextWidth, textPaint)
        val isLiveActivity = primaryActivity == IslandActivityScheduler.Activity.LIVE_ACTIVITY
        val isRingingCall = primaryActivity == IslandActivityScheduler.Activity.CALL &&
            CallStateStore.state == CallStateStore.State.RINGING
        // Every category change gets a compact entrance transition. Ringing calls
        // keep their continuous pulse, while live activities retain their own
        // payload-aware transition so ETA/text updates do not restart it.
        val entryProgress = when {
            isRingingCall -> 1f
            isLiveActivity -> liveActivityTransitionProgress
            else -> specialMotionProgress
        }.coerceIn(0f, 1f)
        val originalTextAlpha = textPaint.alpha
        textPaint.alpha = (255f * entryProgress).toInt().coerceIn(0, 255)
        val liveSave = if (entryProgress < 1f) canvas.save() else -1
        if (entryProgress < 1f) canvas.translate(0f, dp((1f - entryProgress) * 5f))
        if (leftLabel.isNotEmpty()) canvas.drawText(leftLabel, leftTextX, baseline, textPaint)
        if (rightLabel.isNotEmpty()) canvas.drawText(rightLabel, rightTextX, baseline, textPaint)
        if (entryProgress < 1f) canvas.restoreToCount(liveSave)
        textPaint.alpha = originalTextAlpha

        // No decorative status dot: app/activity indicators must be meaningful icons.
    }


    private fun drawCollapsedNotificationIcon(canvas: Canvas, bitmap: android.graphics.Bitmap, centerY: Float) {
        if (bitmap.isRecycled) return
        val progress = notificationIconProgress.coerceIn(0f, 1f)
        val centerX = dp(21f)
        // Play the packaged family-specific vector once on notification entry,
        // then return to the real app icon for the rest of the notification lifetime.
        if (progress < 1f && animationController.drawNotification(
                canvas, notificationAnimationKind, centerX, centerY, dp(18f).toInt()
            )) return
        val eased = (progress * progress * (3f - 2f * progress)).coerceIn(0f, 1f)
        val iconOffsetX = if (notificationAnimationKind == NotificationAnimationKind.RIDE) -dp(12f) * (1f - eased) else 0f
        val iconOffsetY = when (notificationAnimationKind) {
            NotificationAnimationKind.DELIVERY -> -dp(4f) * sin(progress * Math.PI).toFloat()
            NotificationAnimationKind.NAVIGATION -> -dp(3f) * (1f - eased)
            else -> 0f
        }
        val scale = when (notificationAnimationKind) {
            NotificationAnimationKind.DELIVERY -> (0.68f + 0.32f * eased +
                0.10f * sin(progress * Math.PI * 2.0).toFloat() * (1f - eased)).coerceIn(0.68f, 1.08f)
            else -> (0.72f + 0.28f * eased).coerceIn(0.72f, 1f)
        }
        // Different notification families get distinct, short local-only motion.
        if (progress < 1f) {
            val previousAlpha = notificationRipplePaint.alpha
            val previousStroke = notificationRipplePaint.strokeWidth
            notificationRipplePaint.strokeWidth = dp(1.4f)
            val radius = when (notificationAnimationKind) {
                NotificationAnimationKind.NAVIGATION -> dp(5f + 15f * eased)
                NotificationAnimationKind.DELIVERY -> dp(7f + 10f * eased)
                else -> dp(8f + 13f * eased)
            }
            notificationRipplePaint.alpha = ((1f - eased) * 190f).toInt().coerceIn(0, 190)
            canvas.drawCircle(centerX, centerY, radius, notificationRipplePaint)
            if (notificationAnimationKind == NotificationAnimationKind.MESSAGE) {
                notificationRipplePaint.alpha = ((1f - eased) * 105f).toInt().coerceIn(0, 105)
                canvas.drawCircle(centerX, centerY, dp(5f + 10f * eased), notificationRipplePaint)
            }
            notificationRipplePaint.alpha = previousAlpha
            notificationRipplePaint.strokeWidth = previousStroke
        }
        val size = dp(17f) * scale
        val rect = RectF(centerX + iconOffsetX - size / 2f, centerY + iconOffsetY - size / 2f,
            centerX + iconOffsetX + size / 2f, centerY + iconOffsetY + size / 2f)
        val previousAlpha = albumArtPaint.alpha
        albumArtPaint.alpha = (255f * eased).toInt().coerceIn(0, 255)
        canvas.drawBitmap(bitmap, null, rect, albumArtPaint)
        albumArtPaint.alpha = previousAlpha
    }

    /** Animate only when the primary notice identity or its resolved type changes. */
    private fun syncNotificationIconAnimation() {
        val notice = NotificationStore.queueSnapshot().current
        val isPrimaryNotice = IslandActivityScheduler.primaryActivity() == IslandActivityScheduler.Activity.NOTIFICATION
        val key = if (isPrimaryNotice) notice?.key else null
        val kind = if (key != null && notice != null) {
            NotificationAnimationPolicy.resolve(notice.packageName, notice.notificationCategory)
        } else NotificationAnimationKind.GENERIC
        val identity = key?.let { it + "|" + kind.name }
        notificationAnimationKind = kind
        animationController.syncNotification(
            kind = kind,
            active = key != null && !expanded,
            attached = isAttachedToWindow,
            paused = isPaused
        )
        if (identity == lastCollapsedNoticeKey) return
        lastCollapsedNoticeKey = identity
        notificationIconAnimator?.cancel()
        val generation = ++notificationIconGeneration
        if (key == null || !isAttachedToWindow || isPaused) {
            notificationIconProgress = 1f
            notificationIconAnimator = null
            invalidate()
            return
        }
        notificationIconProgress = 0f
        notificationIconAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = when (kind) {
                NotificationAnimationKind.MESSAGE -> 520L
                NotificationAnimationKind.DELIVERY -> 420L
                NotificationAnimationKind.RIDE -> 380L
                NotificationAnimationKind.NAVIGATION -> 900L
                NotificationAnimationKind.GENERIC -> 420L
            }
            interpolator = when (kind) {
                NotificationAnimationKind.DELIVERY -> OvershootInterpolator(1.55f)
                NotificationAnimationKind.RIDE -> DecelerateInterpolator(1.8f)
                else -> DecelerateInterpolator()
            }
            addUpdateListener {
                if (generation != notificationIconGeneration) return@addUpdateListener
                notificationIconProgress = (it.animatedValue as Float).coerceIn(0f, 1f)
                invalidate()
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    if (generation != notificationIconGeneration) return
                    notificationIconProgress = 1f
                    if (notificationIconAnimator === animation) {
                        notificationIconAnimator = null
                    }
                    invalidate()
                }
            })
            start()
        }
    }

    private fun syncLiveActivityTransition() {
        val snapshot = LiveActivityStore.snapshot()
        val identity = LiveActivityFormatter.animationIdentity(snapshot)
        if (identity == lastLiveActivityIdentity) return
        lastLiveActivityIdentity = identity
        liveActivityTransitionAnimator?.cancel()
        val generation = ++liveActivityTransitionGeneration
        liveActivityTransitionProgress = if (identity == null) 1f else 0f
        if (identity == null) {
            liveActivityTransitionAnimator = null
            invalidate()
            return
        }
        liveActivityTransitionAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 260L
            interpolator = DecelerateInterpolator()
            addUpdateListener {
                if (generation != liveActivityTransitionGeneration) return@addUpdateListener
                liveActivityTransitionProgress = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    /** Animate meaningful delivery/ride/navigation stage changes without
     * replaying the activity's main entrance animation for every ETA update. */
    private fun syncLiveActivityStageTransition() {
        val presentation = LiveActivityFormatter.format(LiveActivityStore.snapshot())
        val identity = presentation?.let { it.category + "|" + it.stage }
        if (identity == lastLiveActivityStageIdentity) return
        lastLiveActivityStageIdentity = identity
        liveActivityStageAnimator?.cancel()
        val generation = ++liveActivityStageGeneration
        if (identity == null || !isAttachedToWindow || isPaused) {
            liveActivityStageProgress = 1f
            liveActivityStageAnimator = null
            invalidate()
            return
        }
        liveActivityStageProgress = 0f
        liveActivityStageAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 300L
            interpolator = DecelerateInterpolator()
            addUpdateListener {
                if (generation != liveActivityStageGeneration) return@addUpdateListener
                liveActivityStageProgress = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }
    /**
     * Secondary activity owns its own entrance and stage animations. Updates to
     * the primary provider cannot restart either animation in this slot.
     */
    /**
     * Secondary activity has independent enter, stage-change and exit lifecycles.
     * Keep its previous presentation briefly so removal/replacement can fade out.
     */
    private fun syncSecondaryLiveActivityTransitions() {
        val snapshot = IslandActivityScheduler.liveActivitySlots().secondary
        val identity = LiveActivitySlotTransitionPolicy.identity(snapshot)
        val previousSnapshot = lastSecondaryLiveActivitySnapshot
        val activityChanged = identity.activity != lastSecondaryLiveActivityIdentity
        val stageChanged = identity.stage != lastSecondaryLiveActivityStageIdentity

        if (LiveActivitySlotTransitionPolicy.shouldAnimateExit(previousSnapshot, snapshot)) {
            val previousPresentation = LiveActivityFormatter.format(previousSnapshot)
            if (previousPresentation != null) {
                secondaryLiveActivityExitAnimator?.cancel()
                outgoingSecondaryLiveActivity = previousPresentation
                secondaryLiveActivityExitProgress = 0f
                val generation = ++secondaryLiveActivityExitGeneration
                if (!isAttachedToWindow || isPaused) {
                    secondaryLiveActivityExitProgress = 1f
                    outgoingSecondaryLiveActivity = null
                    secondaryLiveActivityExitAnimator = null
                } else {
                    secondaryLiveActivityExitAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
                        duration = 220L
                        interpolator = DecelerateInterpolator()
                        addUpdateListener {
                            if (generation != secondaryLiveActivityExitGeneration) return@addUpdateListener
                            secondaryLiveActivityExitProgress = it.animatedValue as Float
                            invalidate()
                        }
                        addListener(object : AnimatorListenerAdapter() {
                            override fun onAnimationEnd(animation: Animator) {
                                if (generation == secondaryLiveActivityExitGeneration) {
                                    secondaryLiveActivityExitProgress = 1f
                                    outgoingSecondaryLiveActivity = null
                                    secondaryLiveActivityExitAnimator = null
                                    invalidate()
                                }
                            }
                            override fun onAnimationCancel(animation: Animator) {
                                if (generation == secondaryLiveActivityExitGeneration) {
                                    secondaryLiveActivityExitAnimator = null
                                }
                            }
                        })
                        start()
                    }
                }
            }
        }

        if (activityChanged) {
            lastSecondaryLiveActivityIdentity = identity.activity
            secondaryLiveActivityTransitionAnimator?.cancel()
            val generation = ++secondaryLiveActivityTransitionGeneration
            if (identity.activity == null || !isAttachedToWindow || isPaused) {
                secondaryLiveActivityTransitionProgress = 1f
                secondaryLiveActivityTransitionAnimator = null
            } else {
                secondaryLiveActivityTransitionProgress = 0f
                secondaryLiveActivityTransitionAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
                    duration = 260L
                    interpolator = DecelerateInterpolator()
                    addUpdateListener {
                        if (generation != secondaryLiveActivityTransitionGeneration) return@addUpdateListener
                        secondaryLiveActivityTransitionProgress = it.animatedValue as Float
                        invalidate()
                    }
                    addListener(object : AnimatorListenerAdapter() {
                        override fun onAnimationEnd(animation: Animator) {
                            if (generation == secondaryLiveActivityTransitionGeneration) {
                                secondaryLiveActivityTransitionProgress = 1f
                                secondaryLiveActivityTransitionAnimator = null
                                invalidate()
                            }
                        }
                        override fun onAnimationCancel(animation: Animator) {
                            if (generation == secondaryLiveActivityTransitionGeneration) {
                                secondaryLiveActivityTransitionAnimator = null
                            }
                        }
                    })
                    start()
                }
            }
        }

        if (stageChanged) {
            lastSecondaryLiveActivityStageIdentity = identity.stage
            secondaryLiveActivityStageAnimator?.cancel()
            val generation = ++secondaryLiveActivityStageGeneration
            if (identity.stage == null || !isAttachedToWindow || isPaused) {
                secondaryLiveActivityStageProgress = 1f
                secondaryLiveActivityStageAnimator = null
            } else {
                secondaryLiveActivityStageProgress = 0f
                secondaryLiveActivityStageAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
                    duration = 300L
                    interpolator = DecelerateInterpolator()
                    addUpdateListener {
                        if (generation != secondaryLiveActivityStageGeneration) return@addUpdateListener
                        secondaryLiveActivityStageProgress = it.animatedValue as Float
                        invalidate()
                    }
                    addListener(object : AnimatorListenerAdapter() {
                        override fun onAnimationEnd(animation: Animator) {
                            if (generation == secondaryLiveActivityStageGeneration) {
                                secondaryLiveActivityStageProgress = 1f
                                secondaryLiveActivityStageAnimator = null
                                invalidate()
                            }
                        }
                        override fun onAnimationCancel(animation: Animator) {
                            if (generation == secondaryLiveActivityStageGeneration) {
                                secondaryLiveActivityStageAnimator = null
                            }
                        }
                    })
                    start()
                }
            }
        }
        lastSecondaryLiveActivitySnapshot = snapshot
    }

    private fun syncBatteryConnectionTransition() {
        val pluggedIn = BatteryStatusStore.snapshot()?.pluggedIn ?: return
        val previous = lastBatteryPluggedIn
        lastBatteryPluggedIn = pluggedIn
        val transition = BatteryTransitionPolicy.transition(previous, pluggedIn) ?: return
        if (IslandActivityScheduler.primaryActivity() != IslandActivityScheduler.Activity.BATTERY) return

        batteryTransitionAnimator?.cancel()
        batteryTransition = transition
        batteryTransitionProgress = 0f
        val generation = ++batteryTransitionGeneration
        batteryTransitionAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 420L
            interpolator = DecelerateInterpolator()
            addUpdateListener { animator ->
                if (generation != batteryTransitionGeneration) return@addUpdateListener
                batteryTransitionProgress = animator.animatedValue as Float
                invalidate()
            }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: android.animation.Animator) {
                    if (generation == batteryTransitionGeneration) {
                        batteryTransitionProgress = 1f
                        batteryTransition = null
                        batteryTransitionAnimator = null
                        invalidate()
                    }
                }
                override fun onAnimationCancel(animation: android.animation.Animator) {
                    if (generation == batteryTransitionGeneration) batteryTransitionAnimator = null
                }
            })
            start()
        }
    }

    private fun syncSpecialAnimation() {
        val activity = IslandActivityScheduler.primaryActivity()
        val notice = NotificationStore.getCurrent()
        val battery = BatteryStatusStore.snapshot()
        // Entry animation is tied to the visible activity category, not to
        // rapidly changing payload text (ETA, track title, notification body).
        // This prevents a live activity or media title refresh from restarting
        // the capsule entrance animation on every update.
        val identity = IslandActivityTransitionPolicy.identity(
            activity = activity,
            callState = CallStateStore.state.name,
            batteryState = BatteryVisualState.from(battery).name
        )
        if (identity == lastSpecialIdentity) return
        lastSpecialIdentity = identity
        specialMotionAnimator?.cancel()
        specialMotionAnimator = null
        val generation = ++specialMotionGeneration
        specialMotionProgress = 0f
        if (!isAttachedToWindow || isPaused) {
            specialMotionProgress = 1f
            invalidate()
            return
        }
        specialMotionAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = if (activity == IslandActivityScheduler.Activity.CALL &&
                CallStateStore.state == CallStateStore.State.RINGING) 820L else 320L
            interpolator = DecelerateInterpolator()
            if (activity == IslandActivityScheduler.Activity.CALL &&
                CallStateStore.state == CallStateStore.State.RINGING) {
                repeatCount = ValueAnimator.INFINITE
                repeatMode = ValueAnimator.REVERSE
            }
            addUpdateListener { animator ->
                if (generation != specialMotionGeneration) return@addUpdateListener
                specialMotionProgress = animator.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    private fun drawVectorIndicator(canvas: Canvas, resourceId: Int, centerX: Float, centerY: Float, sizeDp: Float = 16f) {
        val drawable = context.getDrawable(resourceId)?.mutate() ?: return
        val size = dp(sizeDp)
        drawable.setTint(Color.WHITE)
        drawable.setBounds(
            (centerX - size / 2f).toInt(),
            (centerY - size / 2f).toInt(),
            (centerX + size / 2f).toInt(),
            (centerY + size / 2f).toInt()
        )
        drawable.draw(canvas)
    }

    private fun drawMediaActivityIndicator(canvas: Canvas, centerX: Float, centerY: Float, animated: Boolean) {
        if (!animated) {
            drawVectorIndicator(canvas, R.drawable.dg_ic_media, centerX, centerY, 16f)
            return
        }
        // Use captured playback FFT when explicitly enabled; otherwise retain the offline wave.
        // Both modes share the existing playback invalidation loop.
        val wavePhase = android.os.SystemClock.uptimeMillis() / 210.0
        val capturedBars = mediaVisualizer.snapshot()
        val barCount = 7
        val barWidth = dp(2.1f)
        val gap = dp(1.45f)
        val paint = accentPaint
        val previousColor = paint.color
        val previousAlpha = paint.alpha
        val totalWidth = barCount * barWidth + (barCount - 1) * gap
        repeat(barCount) { index ->
            val waveA = kotlin.math.abs(kotlin.math.sin(wavePhase + index * 0.72))
            val waveB = kotlin.math.abs(kotlin.math.sin(wavePhase * 0.57 + index * 1.13))
            val capturedIndex = (index * MediaFftReducer.BAR_COUNT / barCount).coerceIn(0, MediaFftReducer.BAR_COUNT - 1)
            val amplitude = capturedBars?.getOrNull(capturedIndex) ?: (waveA * 0.68 + waveB * 0.32).toFloat()
            val height = dp(3.5f + 11.5f * amplitude)
            val left = centerX - totalWidth / 2f + index * (barWidth + gap)
            val hue = (190f + index * 25f + (wavePhase * 18f).toFloat()) % 360f
            paint.color = Color.HSVToColor(245, floatArrayOf(hue, 0.72f, 1f))
            canvas.drawRoundRect(
                left, centerY - height / 2f, left + barWidth, centerY + height / 2f,
                barWidth / 2f, barWidth / 2f, paint
            )
        }
        paint.color = previousColor
        paint.alpha = previousAlpha
        // The attached animation loop already invalidates expanded playback;
        // avoid scheduling a second independent frame stream here.
    }


    /**
     * Navigation uses a turn cue rather than a fake percentage: the accessibility
     * snapshot does not provide a trustworthy route-completion fraction.
     */
    private fun drawNavigationDirectionIndicator(canvas: Canvas, centerX: Float, centerY: Float, stage: String) {
        val angle = when {
            stage.contains("左") -> -90f
            stage.contains("右") -> 90f
            stage.contains("掉头") -> 180f
            else -> 0f
        }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.STROKE
            strokeWidth = dp(2.1f)
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        val path = Path().apply {
            moveTo(0f, dp(5f))
            lineTo(0f, -dp(5f))
            moveTo(-dp(4f), -dp(1f))
            lineTo(0f, -dp(5f))
            lineTo(dp(4f), -dp(1f))
        }
        val save = canvas.save()
        canvas.rotate(angle, centerX, centerY)
        canvas.drawPath(path.apply {
            transform(android.graphics.Matrix().apply { setTranslate(centerX, centerY) })
        }, paint)
        canvas.restoreToCount(save)
    }

    /**
     * Delivery and ride progress is a sequence of recognized status milestones,
     * not elapsed-time progress. Navigation deliberately has no fabricated bar.
     */
    private fun drawLiveActivityMilestones(
        canvas: Canvas,
        category: String,
        stage: String,
        left: Float,
        top: Float,
        availableWidth: Float
    ) {
        val currentStep = LiveActivityProgressPolicy.step(category, stage) ?: return
        val segments = LiveActivityProgressPolicy.segmentCount(category) ?: return
        if (availableWidth <= 0f || segments <= 0) return
        val gap = dp(4f)
        val segmentWidth = (availableWidth - gap * (segments - 1)) / segments
        val height = dp(3f)
        val inactive = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            alpha = 48
            style = Paint.Style.FILL
        }
        val active = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.FILL
        }
        for (index in 0 until segments) {
            val x = left + index * (segmentWidth + gap)
            canvas.drawRoundRect(x, top, x + segmentWidth, top + height, height / 2f, height / 2f,
                if (index < currentStep) active else inactive)
        }
    }

    private fun syncBatteryAnimation() {
        val chargingActivity = IslandActivityScheduler.primaryActivity() == IslandActivityScheduler.Activity.BATTERY &&
            BatteryVisualState.from(BatteryStatusStore.snapshot()) == BatteryVisualState.CHARGING
        animationController.syncBattery(chargingActivity, isAttachedToWindow, isPaused)
    }

    private fun syncCallPulseAnimation() {
        animationController.sync(
            callRinging = CallStateStore.state == CallStateStore.State.RINGING,
            otpActive = IslandActivityScheduler.primaryActivity() == IslandActivityScheduler.Activity.OTP,
            attached = isAttachedToWindow,
            paused = isPaused
        )
    }

    private fun syncOtpPulseAnimation() {
        syncCallPulseAnimation()
    }

    private fun drawSpecialIndicator(canvas: Canvas, activity: IslandActivityScheduler.Activity, centerY: Float) {
        val x = dp(21f)
        val progress = specialMotionProgress.coerceIn(0f, 1f)
        val scale = when (activity) {
            IslandActivityScheduler.Activity.OTP -> 0.78f + 0.22f * progress
            IslandActivityScheduler.Activity.BATTERY -> 0.92f + 0.08f * progress
            IslandActivityScheduler.Activity.CALL -> 1f
            else -> 0.88f + 0.12f * progress
        }
        val save = canvas.save()
        canvas.scale(scale, scale, x, centerY)
        when (activity) {
            IslandActivityScheduler.Activity.CALL -> {
                if (CallStateStore.state == CallStateStore.State.RINGING) {
                    val previousAlpha = accentPaint.alpha
                    accentPaint.alpha = ((1f - progress) * 150f).toInt().coerceIn(0, 150)
                    canvas.drawCircle(x, centerY, dp(5f + 7f * progress), accentPaint)
                    accentPaint.alpha = previousAlpha
                    if (!animationController.drawCall(canvas, x, centerY, dp(16f).toInt())) {
                        drawVectorIndicator(canvas, R.drawable.dg_ic_call, x, centerY, 16f)
                    }
                } else {
                    drawVectorIndicator(canvas, R.drawable.dg_ic_call, x, centerY, 16f)
                }
            }
            IslandActivityScheduler.Activity.BATTERY -> {
                batteryTransition?.let { transition ->
                    val progress = batteryTransitionProgress.coerceIn(0f, 1f)
                    val radius = when (transition) {
                        BatteryTransitionPolicy.Transition.PLUGGED_IN -> dp(7f + 17f * progress)
                        BatteryTransitionPolicy.Transition.UNPLUGGED -> dp(7f + 17f * (1f - progress))
                    }
                    val previousAlpha = accentPaint.alpha
                    val previousStyle = accentPaint.style
                    val previousStroke = accentPaint.strokeWidth
                    accentPaint.style = Paint.Style.STROKE
                    accentPaint.strokeWidth = dp(2f)
                    accentPaint.alpha = ((1f - progress) * 210f).toInt().coerceIn(0, 210)
                    canvas.drawCircle(x, centerY, radius, accentPaint)
                    accentPaint.alpha = previousAlpha
                    accentPaint.style = previousStyle
                    accentPaint.strokeWidth = previousStroke
                }
                when (BatteryVisualState.from(BatteryStatusStore.snapshot())) {
                    BatteryVisualState.CHARGING -> {
                        // A lightweight halo runs only while this battery activity is visible.
                        val pulse = 0.5f + 0.5f * sin(phase * 1.8f)
                        val previousAlpha = accentPaint.alpha
                        accentPaint.alpha = (65f + 125f * pulse).toInt().coerceIn(0, 190)
                        canvas.drawCircle(x, centerY, dp(8f + pulse * 3f), accentPaint)
                        accentPaint.alpha = previousAlpha
                        if (!animationController.drawBattery(canvas, x, centerY, dp(18f).toInt())) {
                            drawVectorIndicator(canvas, R.drawable.dg_ic_bolt, x, centerY, 16f)
                        }
                    }
                    BatteryVisualState.PROTECTED -> {
                        drawVectorIndicator(canvas, R.drawable.dg_ic_battery, x, centerY, 16f)
                        val pausePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            color = Color.WHITE
                            strokeWidth = dp(1.8f)
                            strokeCap = Paint.Cap.ROUND
                        }
                        canvas.drawLine(x - dp(2f), centerY - dp(3f), x - dp(2f), centerY + dp(3f), pausePaint)
                        canvas.drawLine(x + dp(2f), centerY - dp(3f), x + dp(2f), centerY + dp(3f), pausePaint)
                    }
                    BatteryVisualState.FULL -> {
                        drawVectorIndicator(canvas, R.drawable.dg_ic_battery, x, centerY, 16f)
                        val checkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            color = Color.WHITE
                            style = Paint.Style.STROKE
                            strokeWidth = dp(1.8f)
                            strokeCap = Paint.Cap.ROUND
                            strokeJoin = Paint.Join.ROUND
                        }
                        val check = Path().apply {
                            moveTo(x - dp(4f), centerY)
                            lineTo(x - dp(1f), centerY + dp(3f))
                            lineTo(x + dp(5f), centerY - dp(4f))
                        }
                        canvas.drawPath(check, checkPaint)
                    }
                    BatteryVisualState.PLUGGED_IN,
                    BatteryVisualState.UNPLUGGED,
                    BatteryVisualState.UNKNOWN ->
                        drawVectorIndicator(canvas, R.drawable.dg_ic_battery, x, centerY, 16f)
                }
            }
            IslandActivityScheduler.Activity.OTP -> {
                if (!animationController.drawOtp(canvas, x, centerY, dp(16f).toInt())) {
                    drawVectorIndicator(canvas, R.drawable.dg_ic_otp_shield, x, centerY, 16f)
                }
            }
            IslandActivityScheduler.Activity.PLAYING_MEDIA -> {
                drawMediaActivityIndicator(canvas, x, centerY, animated = true)
            }
            IslandActivityScheduler.Activity.PAUSED_MEDIA -> {
                drawMediaActivityIndicator(canvas, x, centerY, animated = false)
            }
            IslandActivityScheduler.Activity.LIVE_ACTIVITY -> {
                val presentation = LiveActivityFormatter.format(LiveActivityStore.snapshot())
                when {
                    presentation?.category?.contains("导航") == true ->
                        drawNavigationDirectionIndicator(canvas, x, centerY, presentation.stage)
                    presentation?.category?.contains("打车") == true ->
                        drawVectorIndicator(canvas, R.drawable.dg_ic_ride_motion, x, centerY, 16f)
                    else -> drawVectorIndicator(canvas, R.drawable.dg_ic_delivery, x, centerY, 16f)
                }
            }
            else -> canvas.drawCircle(x, centerY, dp(4f), accentPaint)
        }
        canvas.restoreToCount(save)
    }

    /**
     * Start a transition only when the actual bitmap reference changes.
     * Playback-position callbacks therefore cannot restart the animation.
     */
    private fun mediaTextIdentity(): String =
        "${MediaBridge.title}|${MediaBridge.artist}|${MediaBridge.durationMs}"

    private fun syncAlbumArtTransition() {
        val next = MediaBridge.albumArt
        val nextTextIdentity = mediaTextIdentity()
        val artworkChanged = next !== observedAlbumArt
        val textChanged = nextTextIdentity != observedMediaTextIdentity
        if (!artworkChanged && !textChanged) return

        if (textChanged) {
            previousMediaTitle = MediaBridge.title.takeIf { it.isNotBlank() }
            previousMediaArtist = MediaBridge.artist
            observedMediaTextIdentity = nextTextIdentity
        }
        val old = observedAlbumArt
        observedAlbumArt = next
        previousAlbumArt = if (artworkChanged) old?.takeUnless { it.isRecycled } else {
            observedAlbumArt?.takeUnless { it.isRecycled }
        }
        albumArtTransitionAnimator?.cancel()
        albumArtTransitionAnimator = null

        if (!isAttachedToWindow || isPaused) {
            previousAlbumArt = null
            previousMediaTitle = null
            previousMediaArtist = null
            albumArtTransitionProgress = 1f
            return
        }

        albumArtTransitionProgress = 0f
        albumArtTransitionAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 210L
            interpolator = DecelerateInterpolator()
            addUpdateListener { animator ->
                albumArtTransitionProgress = animator.animatedValue as Float
                invalidate()
            }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: android.animation.Animator) {
                    if (albumArtTransitionAnimator === this@apply) {
                        previousAlbumArt = null
                        previousMediaTitle = null
                        previousMediaArtist = null
                        albumArtTransitionAnimator = null
                        albumArtTransitionProgress = 1f
                        invalidate()
                    }
                }

                override fun onAnimationCancel(animation: android.animation.Animator) {
                    if (albumArtTransitionAnimator === this@apply) {
                        albumArtTransitionAnimator = null
                    }
                }
            })
            start()
        }
    }

    private fun drawAlbumArtTransition(canvas: Canvas) {
        albumArtClip.reset()
        albumArtClip.addRoundRect(albumArtRect, dp(7f), dp(7f), Path.Direction.CW)
        val save = canvas.save()
        canvas.clipPath(albumArtClip)

        val progress = albumArtTransitionProgress.coerceIn(0f, 1f)
        val oldArt = previousAlbumArt?.takeUnless { it.isRecycled }
        val newArt = observedAlbumArt?.takeUnless { it.isRecycled }

        // Keep a stable placeholder underneath the crossfade, including when
        // the next track has no artwork.
        controlPaint.alpha = if (newArt == null) (100 * progress).toInt() else 100
        canvas.drawRoundRect(albumArtRect, dp(7f), dp(7f), controlPaint)
        if (newArt == null) {
            textPaint.textSize = dp(16f)
            textPaint.alpha = if (oldArt == null) 255 else (255 * progress).toInt()
            val glyph = "♫"
            canvas.drawText(glyph,
                albumArtRect.centerX() - textPaint.measureText(glyph) / 2f,
                albumArtRect.centerY() - (textPaint.ascent() + textPaint.descent()) / 2f,
                textPaint)
            textPaint.alpha = 255
        }

        if (oldArt != null && progress < 1f) {
            albumArtPaint.alpha = (255f * (1f - progress)).toInt().coerceIn(0, 255)
            canvas.drawBitmap(oldArt, null, albumArtRect, albumArtPaint)
        }
        if (newArt != null) {
            albumArtPaint.alpha = (255f * progress).toInt().coerceIn(0, 255)
            canvas.drawBitmap(newArt, null, albumArtRect, albumArtPaint)
        }
        albumArtPaint.alpha = 255
        canvas.restoreToCount(save)
    }

    /**
     * Multicolor playback spectrum. Optional FFT data is used only after explicit
     * opt-in; otherwise the deterministic offline fallback shares the existing frame loop.
     */
    private fun drawExpandedMediaVisualizer(canvas: Canvas) {
        val barCount = 13
        val barWidth = dp(2.2f)
        val gap = dp(2.0f)
        val totalWidth = barCount * barWidth + (barCount - 1) * gap
        val centerX = width / 2f
        val centerY = dp(130f)
        val phase = SystemClock.uptimeMillis() / 185.0
        val paint = accentPaint
        val previousColor = paint.color
        val previousAlpha = paint.alpha
        val capturedBars = mediaVisualizer.snapshot()
        repeat(barCount) { index ->
            val envelope = kotlin.math.abs(kotlin.math.sin(phase + index * 0.58))
            val overtone = kotlin.math.abs(kotlin.math.sin(phase * 0.63 + index * 1.07))
            val amplitude = capturedBars?.getOrNull(index) ?: if (MediaBridge.isPlaying) {
                (envelope * 0.7 + overtone * 0.3).toFloat()
            } else 0.12f
            val barHeight = dp(2.5f + 10f * amplitude)
            val left = centerX - totalWidth / 2f + index * (barWidth + gap)
            val hue = (190f + index * 13f + (phase * 12f).toFloat()) % 360f
            paint.color = Color.HSVToColor(235, floatArrayOf(hue, 0.78f, 1f))
            paint.alpha = if (MediaBridge.isPlaying) 235 else 105
            canvas.drawRoundRect(
                left, centerY - barHeight / 2f, left + barWidth, centerY + barHeight / 2f,
                barWidth / 2f, barWidth / 2f, paint
            )
        }
        paint.color = previousColor
        paint.alpha = previousAlpha
    }

    /**
     * Full-width offline media surface, using the active MediaSession artwork.
     * Metadata, seek track and transport controls form a dedicated player layout.
     */
    private fun drawExpandedMediaShowcase(canvas: Canvas) {
        val art = MediaBridge.albumArt?.takeUnless { it.isRecycled }
        if (art != null) {
            canvas.drawBitmap(art, null, capsuleRect, albumArtPaint)
        } else {
            controlPaint.color = Color.rgb(22, 24, 29)
            controlPaint.alpha = 255
            canvas.drawRoundRect(capsuleRect, dp(34f), dp(34f), controlPaint)
        }
        controlPaint.color = Color.BLACK
        controlPaint.alpha = 174
        canvas.drawRoundRect(capsuleRect, dp(34f), dp(34f), controlPaint)
        controlPaint.alpha = 255
        controlPaint.color = Color.WHITE

        val title = if (MediaBridge.title.isNotBlank()) truncate(MediaBridge.title, 42) else "正在播放"
        val artist = MediaBridge.artist.ifBlank { if (MediaBridge.isPlaying) "正在播放" else "已暂停" }
        val contentSave = canvas.save()
        canvas.scale(1f, mediaLayoutScaleY, 0f, 0f)
        textPaint.textSize = dp(17f)
        textPaint.textAlign = Paint.Align.CENTER
        canvas.drawText(fitText(title, width - dp(44f), textPaint), width / 2f, dp(91f), textPaint)
        secondaryPaint.textSize = dp(12f)
        secondaryPaint.textAlign = Paint.Align.CENTER
        canvas.drawText(fitText(truncate(artist, 48), width - dp(48f), secondaryPaint), width / 2f, dp(112f), secondaryPaint)
        drawExpandedMediaVisualizer(canvas)
        // The metadata and visualizer use the scaled canvas. Media hit rectangles
        // are already scaled in updateControlRects(), so draw the seek track and
        // transport controls after restoring the canvas to avoid double scaling.
        canvas.restoreToCount(contentSave)
        textPaint.textAlign = Paint.Align.LEFT
        secondaryPaint.textAlign = Paint.Align.LEFT

        val position = if (isSeekingMedia) seekPreviewPositionMs else MediaBridge.getCurrentPositionMs()
        val duration = MediaBridge.durationMs.coerceAtLeast(0L)
        val fraction = if (duration > 0L) (position.toFloat() / duration.toFloat()).coerceIn(0f, 1f) else 0f
        val track = RectF(mediaProgressRect).apply { inset(0f, -dp(2f)) }
        controlPaint.alpha = 120
        canvas.drawRoundRect(track, dp(3f), dp(3f), controlPaint)
        if (fraction > 0f) {
            val filled = RectF(track.left, track.top, track.left + track.width() * fraction, track.bottom)
            canvas.drawRoundRect(filled, dp(3f), dp(3f), accentPaint)
        }
        secondaryPaint.textSize = dp(10f)
        canvas.drawText(formatMediaTime(position), track.left, dp(164f) * mediaLayoutScaleY, secondaryPaint)
        val total = formatMediaTime(duration)
        canvas.drawText(total, track.right - secondaryPaint.measureText(total), dp(164f) * mediaLayoutScaleY, secondaryPaint)

        drawControl(canvas, prevMediaRect, "◀", MediaBridge.canSkipPrev)
        drawControl(canvas, playMediaRect, if (MediaBridge.isPlaying) "Ⅱ" else "▶",
            if (MediaBridge.isPlaying) MediaBridge.canPause else MediaBridge.canPlay)
        drawControl(canvas, nextMediaRect, "▶", MediaBridge.canSkipNext)
    }

    private fun drawSecondaryLiveActivityRow(
        canvas: Canvas,
        presentation: LiveActivityPresentation,
        alpha: Float,
        stageProgress: Float
    ) {
        if (alpha <= 0f) return
        val secondarySave = canvas.save()
        canvas.translate(0f, dp((1f - alpha) * 6f))
        val previousSecondaryAlpha = secondaryPaint.alpha
        val previousDividerAlpha = dividerPaint.alpha
        secondaryPaint.alpha = (previousSecondaryAlpha * alpha).toInt().coerceIn(0, 255)
        dividerPaint.alpha = (previousDividerAlpha * alpha).toInt().coerceIn(0, 255)
        canvas.drawLine(dp(14f), dp(120f), width - dp(14f), dp(120f), dividerPaint)
        secondaryPaint.textSize = dp(9.5f)
        val stageSave = canvas.save()
        canvas.translate(0f, dp((1f - stageProgress) * 4f))
        secondaryPaint.alpha = (previousSecondaryAlpha * alpha * stageProgress).toInt().coerceIn(0, 255)
        canvas.drawText(
            fitText("${presentation.category} · ${presentation.stage}", width - dp(32f), secondaryPaint),
            dp(16f), dp(135f), secondaryPaint
        )
        canvas.restoreToCount(stageSave)
        secondaryPaint.alpha = (previousSecondaryAlpha * alpha).toInt().coerceIn(0, 255)
        secondaryPaint.textSize = dp(8.5f)
        canvas.drawText(
            fitText(presentation.detail, width - dp(32f), secondaryPaint),
            dp(16f), dp(148f), secondaryPaint
        )
        secondaryPaint.alpha = previousSecondaryAlpha
        dividerPaint.alpha = previousDividerAlpha
        canvas.restoreToCount(secondarySave)
    }

    private fun drawExpanded(canvas: Canvas) {
        // Resolve the visible activity once. A background media session must not
        // bypass a higher-priority call, timer, OTP or live activity.
        val primaryActivity = IslandActivityScheduler.primaryActivity()
        val callDominant = primaryActivity == IslandActivityScheduler.Activity.CALL
        if (IslandActivityScheduler.usesMediaShowcase(primaryActivity)) {
            drawExpandedMediaShowcase(canvas)
            return
        }
        val currentNotice = NotificationStore.queueSnapshot().current
        val batterySnapshot = BatteryStatusStore.snapshot()
        val liveSlots = IslandActivityScheduler.liveActivitySlots()
        val liveSnapshot = liveSlots.primary ?: LiveActivityStore.snapshot()
        val livePresentation = LiveActivityFormatter.format(liveSnapshot)
        val secondaryLivePresentation = LiveActivityFormatter.format(liveSlots.secondary)
        val mediaTitle = if (callDominant) {
            CallStateStore.displayLabel()
        } else when (primaryActivity) {
            IslandActivityScheduler.Activity.TIMER -> when (TimerStore.state) {
                TimerStore.State.RUNNING -> "倒计时  ${TimerStore.formattedRemaining()}"
                TimerStore.State.PAUSED -> "计时已暂停"
                TimerStore.State.FINISHED -> "计时结束"
                TimerStore.State.IDLE -> "计时器"
            }
            IslandActivityScheduler.Activity.OTP -> "验证码通知"
            IslandActivityScheduler.Activity.LIVE_ACTIVITY ->
                livePresentation?.category?.takeIf { it.isNotBlank() } ?: "实时活动"
            IslandActivityScheduler.Activity.PLAYING_MEDIA,
            IslandActivityScheduler.Activity.PAUSED_MEDIA ->
                MediaBridge.title.takeIf { it.isNotBlank() }?.let { truncate(it, 22) } ?: "媒体播放"
            IslandActivityScheduler.Activity.NOTIFICATION ->
                currentNotice?.title?.takeIf { it.isNotBlank() }?.let { truncate(it, 22) }
                    ?: currentNotice?.appName?.let { truncate(it, 22) } ?: "新通知"
            IslandActivityScheduler.Activity.BATTERY ->
                if (batterySnapshot?.charging == true) "正在充电" else "电量状态"
            IslandActivityScheduler.Activity.IDLE -> "DynamicGlass"
            IslandActivityScheduler.Activity.CALL -> CallStateStore.displayLabel()
        }
        val artist = if (callDominant) {
            when (CallStateStore.state) {
                CallStateStore.State.RINGING -> "等待接听 · 请使用系统来电界面"
                CallStateStore.State.OFFHOOK -> "通话时长  ${CallStateStore.durationLabel()}"
                CallStateStore.State.ENDED, CallStateStore.State.IDLE -> "通话已结束"
            }
        } else when (primaryActivity) {
            IslandActivityScheduler.Activity.TIMER -> when (TimerStore.state) {
                TimerStore.State.RUNNING -> "正在倒计时"
                TimerStore.State.PAUSED -> "点击下方按钮继续"
                TimerStore.State.FINISHED -> "点击关闭计时"
                TimerStore.State.IDLE -> "计时器待机"
            }
            IslandActivityScheduler.Activity.OTP -> "验证码已收到 · 在下方复制"
            IslandActivityScheduler.Activity.LIVE_ACTIVITY ->
                livePresentation?.stage?.takeIf { it.isNotBlank() }
                    ?: livePresentation?.detail?.takeIf { it.isNotBlank() } ?: "活动正在更新"
            IslandActivityScheduler.Activity.PLAYING_MEDIA,
            IslandActivityScheduler.Activity.PAUSED_MEDIA ->
                MediaBridge.artist.takeIf { it.isNotBlank() }?.let { truncate(it, 25) }
                    ?: if (MediaBridge.isPlaying) "正在播放" else "已暂停"
            IslandActivityScheduler.Activity.NOTIFICATION ->
                currentNotice?.text?.takeIf { it.isNotBlank() }?.let { truncate(it, 48) }
                    ?: currentNotice?.appName?.let { "${it} · 通知详情见下方" } ?: "暂无通知内容"
            IslandActivityScheduler.Activity.BATTERY ->
                batterySnapshot?.detailLabel() ?: "电池状态"
            IslandActivityScheduler.Activity.IDLE -> "点击胶囊可收起"
            IslandActivityScheduler.Activity.CALL -> ""
        }

        // Calls own the primary row; media controls are suppressed until the call ends.
        if (callDominant) {
            controlPaint.alpha = 100
            canvas.drawRoundRect(albumArtRect, dp(7f), dp(7f), controlPaint)
            textPaint.textSize = dp(16f)
            val callGlyph = if (CallStateStore.state == CallStateStore.State.RINGING) "☎" else "●"
            canvas.drawText(callGlyph, albumArtRect.centerX() - textPaint.measureText(callGlyph) / 2f,
                albumArtRect.centerY() - (textPaint.ascent() + textPaint.descent()) / 2f, textPaint)
            if (CallStateStore.state == CallStateStore.State.OFFHOOK) {
                val duration = CallStateStore.durationLabel()
                secondaryPaint.textSize = dp(9.5f)
                canvas.drawText(duration, albumArtRect.centerX() - secondaryPaint.measureText(duration) / 2f,
                    albumArtRect.bottom + dp(14f), secondaryPaint)
            }
        } else {
            drawAlbumArtTransition(canvas)
        }
        textPaint.textSize = dp(11.5f)
        val mediaTextWidth = (prevMediaRect.left - dp(60f)).coerceAtLeast(dp(20f))
        val titleBaseline = dp(20f)
        // Reserve the top-center camera aperture while drawing the metadata row.
        // Lower controls/progress and the left-side artwork remain unaffected.
        val cameraSafeSave = canvas.save()
        canvas.clipOutRect(
            width / 2f - dp(17f), 0f,
            width / 2f + dp(17f), dp(28f)
        )
        val textProgress = albumArtTransitionProgress.coerceIn(0f, 1f)
        val oldTitle = previousMediaTitle
        if (!callDominant && oldTitle != null && textProgress < 1f) {
            textPaint.alpha = (255f * (1f - textProgress)).toInt().coerceIn(0, 255)
            canvas.drawText(fitText(truncate(oldTitle, 22), mediaTextWidth, textPaint), dp(50f), titleBaseline, textPaint)
            textPaint.alpha = (255f * textProgress).toInt().coerceIn(0, 255)
            canvas.drawText(fitText(mediaTitle, mediaTextWidth, textPaint), dp(50f), titleBaseline, textPaint)
            textPaint.alpha = 255
        } else {
            canvas.drawText(fitText(mediaTitle, mediaTextWidth, textPaint), dp(50f), titleBaseline, textPaint)
        }
        secondaryPaint.textSize = dp(9.5f)
        val secondaryMediaText = if (isSeekingMedia && MediaBridge.durationMs > 0L) {
            "${formatMediaTime(seekPreviewPositionMs)} / ${formatMediaTime(MediaBridge.durationMs)}"
        } else {
            artist
        }
        val oldArtist = previousMediaArtist
        if (!callDominant && !isSeekingMedia && oldArtist != null && textProgress < 1f) {
            secondaryPaint.alpha = (255f * (1f - textProgress)).toInt().coerceIn(0, 255)
            canvas.drawText(fitText(truncate(oldArtist, 25), mediaTextWidth, secondaryPaint),
                dp(50f), dp(32f), secondaryPaint)
            secondaryPaint.alpha = (255f * textProgress).toInt().coerceIn(0, 255)
            canvas.drawText(fitText(secondaryMediaText, mediaTextWidth, secondaryPaint),
                dp(50f), dp(32f), secondaryPaint)
            secondaryPaint.alpha = 255
        } else {
            canvas.drawText(fitText(secondaryMediaText, mediaTextWidth, secondaryPaint),
                dp(50f), dp(32f), secondaryPaint)
        }

        canvas.restoreToCount(cameraSafeSave)

        if (!callDominant) {
            val displayedPosition = if (isSeekingMedia) seekPreviewPositionMs else MediaBridge.getCurrentPositionMs()
            val progress = if (MediaBridge.durationMs > 0L) {
                (displayedPosition.toFloat() / MediaBridge.durationMs.toFloat()).coerceIn(0f, 1f)
            } else 0f
            val progressCenterY = mediaProgressRect.centerY()
            val trackHalfHeight = dp(if (isSeekingMedia) 1.5f else 1f)
            val trackRect = RectF(
                mediaProgressRect.left,
                progressCenterY - trackHalfHeight,
                mediaProgressRect.right,
                progressCenterY + trackHalfHeight
            )
            controlPaint.alpha = if (isSeekingMedia) 112 else 72
            canvas.drawRoundRect(trackRect, trackHalfHeight, trackHalfHeight, controlPaint)
            if (progress > 0f && mediaProgressRect.width() > 0f) {
                val progressRight = mediaProgressRect.left + mediaProgressRect.width() * progress
                canvas.drawRoundRect(
                    mediaProgressRect.left, progressCenterY - trackHalfHeight,
                    progressRight, progressCenterY + trackHalfHeight,
                    trackHalfHeight, trackHalfHeight, accentPaint
                )
            }
            if (isSeekingMedia && mediaProgressRect.width() > 0f) {
                // Fill and thumb share the exact preview fraction, so the thumb
                // never trails behind the finger during a drag.
                val thumbX = mediaProgressRect.left + mediaProgressRect.width() * progress
                accentPaint.color = Color.WHITE
                canvas.drawCircle(thumbX, progressCenterY, dp(4f), accentPaint)
                accentPaint.color = GlassTheme.getCurrent(context).accentColor
                canvas.drawCircle(thumbX, progressCenterY, dp(2f), accentPaint)
            }
            drawControl(canvas, prevMediaRect, "‹", MediaBridge.canSkipPrev)
            drawControl(canvas, playMediaRect, if (MediaBridge.isPlaying) "Ⅱ" else "▶",
                if (MediaBridge.isPlaying) MediaBridge.canPause else MediaBridge.canPlay)
            drawControl(canvas, nextMediaRect, "›", MediaBridge.canSkipNext)
        }

        canvas.drawLine(dp(12f), dp(43f), width - dp(12f), dp(43f), dividerPaint)

        drawOutgoingNoticeSnapshot(canvas)
        val noticeCanvasSave = canvas.saveLayerAlpha(
            0f, dp(43f), width.toFloat(), height.toFloat(),
            (noticeTransitionProgress * 255f).toInt().coerceIn(0, 255)
        )
        canvas.translate(noticeTransitionX, 0f)
        // Bottom row: one notification preview, not a separate rectangular card.
        // Read the selected item, total count and app-group position atomically.
        val queue = NotificationStore.queueSnapshot()
        val notice = queue.current
        val count = queue.totalCount
        val battery = BatteryStatusStore.snapshot()
        val liveActivity = LiveActivityStore.snapshot()
        if (TimerStore.state != TimerStore.State.IDLE) {
            val timerState = TimerStore.state
            val timerLabel = when (timerState) {
                TimerStore.State.RUNNING -> "倒计时  " + TimerStore.formattedRemaining()
                TimerStore.State.PAUSED -> "已暂停  " + TimerStore.formattedRemaining()
                TimerStore.State.FINISHED -> "计时结束"
                TimerStore.State.IDLE -> ""
            }
            secondaryPaint.textSize = dp(11f)
            canvas.drawText(fitText(timerLabel, (timerResetRect.left - dp(20f)).coerceAtLeast(0f), secondaryPaint),
                dp(14f), dp(64f), secondaryPaint)
            drawAction(canvas, timerResetRect, "结束")
            drawAction(canvas, timerToggleRect, if (timerState == TimerStore.State.RUNNING) "暂停" else if (timerState == TimerStore.State.PAUSED) "继续" else "关闭")
        } else if (notice?.otpCode != null) {
            val otpProgress = specialMotionProgress.coerceIn(0f, 1f)
            val otpSave = canvas.save()
            canvas.translate(0f, dp((1f - otpProgress) * 4f))
            canvas.scale(0.94f + 0.06f * otpProgress, 0.94f + 0.06f * otpProgress,
                otpRect.centerX(), otpRect.centerY())
            val oldControlAlpha = controlPaint.alpha
            val oldTextAlpha = textPaint.alpha
            val oldSecondaryAlpha = secondaryPaint.alpha
            controlPaint.alpha = (62f * otpProgress).toInt().coerceIn(0, 62)
            textPaint.alpha = (255f * otpProgress).toInt().coerceIn(0, 255)
            secondaryPaint.alpha = textPaint.alpha
            canvas.drawRoundRect(otpRect, dp(12f), dp(12f), controlPaint)
            textPaint.textSize = dp(12f)
            canvas.drawText(notice.otpCode, otpRect.left + dp(10f),
                otpRect.centerY() - (textPaint.ascent() + textPaint.descent()) / 2f, textPaint)
            secondaryPaint.textSize = dp(9f)
            canvas.drawText("复制", otpRect.right - dp(31f),
                otpRect.centerY() - (secondaryPaint.ascent() + secondaryPaint.descent()) / 2f, secondaryPaint)
            controlPaint.alpha = oldControlAlpha
            textPaint.alpha = oldTextAlpha
            secondaryPaint.alpha = oldSecondaryAlpha
            canvas.restoreToCount(otpSave)
        } else if (livePresentation != null) {
            val activitySave = canvas.save()
            val progress = liveActivityTransitionProgress.coerceIn(0f, 1f)
            canvas.translate(0f, dp((1f - progress) * 5f))
            val oldAlpha = textPaint.alpha
            val oldSecondaryAlpha = secondaryPaint.alpha
            textPaint.alpha = (255f * progress).toInt().coerceIn(0, 255)
            secondaryPaint.alpha = textPaint.alpha
            secondaryPaint.textSize = dp(9f)
            val contentLeft = dp(46f)
            val contentWidth = (width - dp(60f)).coerceAtLeast(0f)
            canvas.drawText(fitText("${livePresentation.category} · 实时活动", contentWidth, secondaryPaint), contentLeft, dp(61f), secondaryPaint)

            // Give each supported activity a recognizable visual anchor. The glyph
            // changes with the parsed activity type; it never implies an unknown state.
            val glyphCenterX = dp(25f)
            val glyphCenterY = dp(84f)
            val stageProgress = liveActivityStageProgress.coerceIn(0f, 1f)
            val glyphSave = canvas.save()
            val glyphScale = 0.88f + 0.12f * stageProgress
            canvas.scale(glyphScale, glyphScale, glyphCenterX, glyphCenterY)
            val glyphAlpha = (255f * stageProgress).toInt().coerceIn(0, 255)
            val oldGlyphAlpha = albumArtPaint.alpha
            albumArtPaint.alpha = glyphAlpha
            when {
                livePresentation.category.contains("导航") ->
                    drawNavigationDirectionIndicator(canvas, glyphCenterX, glyphCenterY, livePresentation.stage)
                livePresentation.category.contains("打车") ->
                    drawVectorIndicator(canvas, R.drawable.dg_ic_ride_motion, glyphCenterX, glyphCenterY, 19f)
                livePresentation.category.contains("外卖") ->
                    drawVectorIndicator(canvas, R.drawable.dg_ic_delivery, glyphCenterX, glyphCenterY, 19f)
            }
            albumArtPaint.alpha = oldGlyphAlpha
            canvas.restoreToCount(glyphSave)

            val stageSave = canvas.save()
            canvas.translate(0f, dp((1f - stageProgress) * 7f))
            val stageAlpha = (255f * stageProgress).toInt().coerceIn(0, 255)
            textPaint.alpha = stageAlpha
            textPaint.textSize = dp(12f)
            canvas.drawText(fitText(livePresentation.stage, contentWidth, textPaint), contentLeft, dp(80f), textPaint)
            canvas.restoreToCount(stageSave)
            secondaryPaint.textSize = dp(9.5f)
            canvas.drawText(fitText(livePresentation.detail, contentWidth, secondaryPaint), contentLeft, dp(98f), secondaryPaint)
            drawLiveActivityMilestones(canvas, livePresentation.category, livePresentation.stage, contentLeft, dp(111f), contentWidth)

            // Draw the outgoing row first, then fade a replacement into its slot.
            outgoingSecondaryLiveActivity?.let { outgoing ->
                drawSecondaryLiveActivityRow(
                    canvas, outgoing,
                    alpha = (1f - secondaryLiveActivityExitProgress).coerceIn(0f, 1f),
                    stageProgress = 1f
                )
            }
            secondaryLivePresentation?.let { secondary ->
                drawSecondaryLiveActivityRow(
                    canvas, secondary,
                    alpha = secondaryLiveActivityTransitionProgress.coerceIn(0f, 1f),
                    stageProgress = secondaryLiveActivityStageProgress.coerceIn(0f, 1f)
                )
            }
            textPaint.alpha = oldAlpha
            secondaryPaint.alpha = oldSecondaryAlpha
            canvas.restoreToCount(activitySave)
        } else {
            val detailProgress = if (notice != null && TimerStore.state == TimerStore.State.IDLE) noticeDetailProgress.coerceIn(0f, 1f) else 0f
            val groupPosition = queue.groupPosition to queue.groupSize
            val noticeLabel = if (notice == null) {
                liveActivity?.let { "${it.category} · ${it.text}" }
                    ?: battery?.detailLabel()
                    ?: if (NotificationStore.isPermissionGranted) "暂无通知" else "请开启通知读取权限"
            } else {
                "${truncate(notice.appName, 7)} ${groupPosition.first}/${groupPosition.second} · ${truncate(notice.title.ifBlank { notice.text }, 20)}"
            }
            secondaryPaint.textSize = dp(10f)
            if (notice != null) {
                val icon = notice.appIcon
                if (icon != null && !icon.isRecycled) {
                    canvas.drawBitmap(icon, null, appIconRect, albumArtPaint)
                } else {
                    controlPaint.alpha = 72
                    canvas.drawRoundRect(appIconRect, dp(4f), dp(4f), controlPaint)
                    textPaint.textSize = dp(8f)
                    val initial = notice.appName.take(1).ifBlank { "·" }
                    canvas.drawText(initial, appIconRect.centerX() - textPaint.measureText(initial) / 2f,
                        appIconRect.centerY() - (textPaint.ascent() + textPaint.descent()) / 2f, textPaint)
                }
            }
            val controlsWidth = notificationControlsWidth(notice, count)
            val textStart = if (notice != null) dp(36f) else dp(14f)
            val textWidth = (width - textStart - controlsWidth - dp(8f)).coerceAtLeast(0f)
            val compactSave = canvas.saveLayerAlpha(
                0f, dp(43f), width.toFloat(), height.toFloat(),
                ((1f - detailProgress) * 255f).toInt().coerceIn(0, 255)
            )
            val noticeText = fitText(noticeLabel, textWidth, secondaryPaint)
            canvas.drawText(noticeText, textStart, dp(65f), secondaryPaint)
            canvas.restoreToCount(compactSave)

            if (notice != null && detailProgress > 0f && notice.key == noticeDetailKey) {
                val detailSave = canvas.saveLayerAlpha(
                    0f, dp(43f), width.toFloat(), height.toFloat(),
                    (detailProgress * 255f).toInt().coerceIn(0, 255)
                )
                secondaryPaint.textSize = dp(9f)
                canvas.drawText(fitText("${notice.appName} · ${notice.formattedTime()}", textWidth, secondaryPaint), textStart, dp(61f), secondaryPaint)
                textPaint.textSize = dp(10.5f)
                canvas.drawText(fitText(notice.title.ifBlank { "通知" }, textWidth, textPaint), textStart, dp(80f), textPaint)
                secondaryPaint.textSize = dp(9.5f)
                val bodyLines = wrapText(notice.text.ifBlank { "无正文内容" }, textWidth, secondaryPaint)
                val maxOffset = (bodyLines.size - 2).coerceAtLeast(0)
                noticeDetailOffset = noticeDetailOffset.coerceIn(0, maxOffset)
                val visibleLines = bodyLines.drop(noticeDetailOffset).take(2)
                val pageSave = canvas.save()
                val pageProgress = noticePageProgress.coerceIn(0f, 1f)
                val pageAlpha = (pageProgress * 255f).toInt().coerceIn(0, 255)
                val pageShift = (1f - pageProgress) * noticePageDirection * dp(7f)
                canvas.translate(0f, pageShift)
                val pageLayer = canvas.saveLayerAlpha(
                    0f, dp(88f), width.toFloat(), dp(124f), pageAlpha
                )
                visibleLines.forEachIndexed { index, line ->
                    canvas.drawText(line, textStart, dp(97f + index * 13f), secondaryPaint)
                }
                if (bodyLines.size > 2) {
                    secondaryPaint.textSize = dp(8f)
                    val page = "${noticeDetailOffset + 1}-${(noticeDetailOffset + visibleLines.size).coerceAtMost(bodyLines.size)}/${bodyLines.size} · 上下滑动"
                    canvas.drawText(fitText(page, textWidth, secondaryPaint), textStart, dp(120f), secondaryPaint)
                }
                canvas.restoreToCount(pageLayer)
                canvas.restoreToCount(pageSave)
                canvas.restoreToCount(detailSave)
            }
        }

        if (NotificationStore.hasUndo() && TimerStore.state == TimerStore.State.IDLE) {
            controlPaint.alpha = 88
            canvas.drawRoundRect(undoRect, dp(11f), dp(11f), controlPaint)
            secondaryPaint.textSize = dp(9f)
            val undoLabel = "撤销隐藏"
            canvas.drawText(undoLabel, undoRect.centerX() - secondaryPaint.measureText(undoLabel) / 2f,
                undoRect.centerY() - (secondaryPaint.ascent() + secondaryPaint.descent()) / 2f, secondaryPaint)
        }

        // Undo temporarily owns the trailing control area to avoid overlapping action/page buttons.
        val actions = if (NotificationStore.hasUndo() || TimerStore.state != TimerStore.State.IDLE ||
            liveActivityOwnsNoticePreview(notice)) emptyList() else notice?.actions.orEmpty()
        if (actions.isNotEmpty()) {
            drawAction(canvas, firstActionRect, actions.getOrNull(0)?.label)
            drawAction(canvas, secondActionRect, actions.getOrNull(1)?.label)
        } else if (count > 1 && !NotificationStore.hasUndo() && TimerStore.state == TimerStore.State.IDLE) {
            drawControl(canvas, prevNoticeRect, "‹", true)
            drawControl(canvas, nextNoticeRect, "›", true)
            textPaint.textSize = dp(8f)
            textPaint.color = Color.LTGRAY
            val page = "${NotificationStore.currentIndex + 1}/$count"
            canvas.drawText(page, prevNoticeRect.left - dp(22f), dp(63f), textPaint)
            textPaint.color = Color.WHITE
        }
        canvas.restoreToCount(noticeCanvasSave)
    }

    private fun startExpansionSpringIfNeeded() {
        if (isPaused || !isAttachedToWindow || expansionSpring.isAtRest) return
        handler.removeCallbacks(expansionSpringRunnable)
        expansionFrameTimeMs = 0L
        handler.post(expansionSpringRunnable)
    }

    override fun performClick(): Boolean {
        super.performClick()
        Log.d("DynamicGlassTouch", "performClick expanded=$expanded size=${width}x$height attached=$isAttachedToWindow")
        if (CallStateStore.state == CallStateStore.State.RINGING ||
            CallStateStore.state == CallStateStore.State.OFFHOOK) {
            // A manual choice during a call must not be overridden by the next
            // telephony callback or by the call-end transition.
            callExpansionUserOverride = true
            autoExpandedForCall = false
        }
        setExpandedState(!expanded)
        return true
    }

    private fun setExpandedState(targetExpanded: Boolean) {
        val target = if (targetExpanded) 1f else 0f
        if (expanded == targetExpanded && expansionSpring.target == target &&
            expansionSpring.isAtRest) return
        expanded = targetExpanded
        syncNotificationIconAnimation()
        // Request the new WRAP_CONTENT window bounds immediately; the spring
        // then animates the measured capsule from its current progress.
        requestLayout()
        invalidate()
        scheduleAnimationLoop()
        expansionSpring.animateTo(target)
        startExpansionSpringIfNeeded()
    }

    private fun animateNoticeChange(forward: Boolean) {
        // Detach the previous animator before cancelling it. Its end/cancel
        // callbacks must never reset the state of the transition that follows.
        val previousAnimator = noticeTransitionAnimator
        noticeTransitionAnimator = null
        previousAnimator?.cancel()
        outgoingNotice = null
        transitionIncomingKey = null
        noticeTransitionProgress = 1f
        noticeTransitionX = 0f

        val (outgoing, incoming) = NotificationStore.moveSelection(forward)
        exitNoticeDetail()
        if (outgoing?.key == incoming?.key) {
            invalidate()
            return
        }

        outgoingNotice = outgoing
        transitionIncomingKey = incoming?.key
        val direction = if (forward) 1f else -1f
        noticeTransitionProgress = 0f
        noticeTransitionX = direction * dp(18f)
        noticeTransitionAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 220L
            interpolator = DecelerateInterpolator()
            addUpdateListener { animator ->
                if (noticeTransitionAnimator === this@apply) {
                    noticeTransitionProgress = animator.animatedValue as Float
                    noticeTransitionX = direction * dp(18f) * (1f - noticeTransitionProgress)
                    invalidate()
                }
            }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: android.animation.Animator) {
                    if (noticeTransitionAnimator === this@apply) {
                        noticeTransitionAnimator = null
                        outgoingNotice = null
                        transitionIncomingKey = null
                        noticeTransitionProgress = 1f
                        noticeTransitionX = 0f
                        invalidate()
                    }
                }

                override fun onAnimationCancel(animation: android.animation.Animator) {
                    if (noticeTransitionAnimator === this@apply) {
                        noticeTransitionAnimator = null
                    }
                }
            })
            start()
        }
    }

    /** Draws a lightweight outgoing snapshot while the newly selected notice enters. */
    private fun drawOutgoingNoticeSnapshot(canvas: Canvas) {
        val old = outgoingNotice ?: return
        val progress = noticeTransitionProgress.coerceIn(0f, 1f)
        if (progress >= 1f) return
        val direction = if (noticeTransitionX >= 0f) 1f else -1f
        val save = canvas.save()
        canvas.translate(-direction * dp(18f) * progress, 0f)
        val alpha = ((1f - progress) * 255f).toInt().coerceIn(0, 255)
        val previousTextColor = textPaint.color
        val previousSecondaryColor = secondaryPaint.color
        val previousControlColor = controlPaint.color
        textPaint.color = withAlpha(previousTextColor, alpha)
        secondaryPaint.color = withAlpha(previousSecondaryColor, alpha)
        controlPaint.color = withAlpha(previousControlColor, alpha)
        val iconRect = RectF(dp(14f), dp(54f), dp(30f), dp(70f))
        val oldIcon = old.appIcon
        if (oldIcon != null && !oldIcon.isRecycled) {
            albumArtPaint.alpha = alpha
            canvas.drawBitmap(oldIcon, null, iconRect, albumArtPaint)
            albumArtPaint.alpha = 255
        } else {
            controlPaint.alpha = alpha
            canvas.drawRoundRect(iconRect, dp(4f), dp(4f), controlPaint)
            textPaint.textSize = dp(8f)
            val initial = old.appName.take(1).ifBlank { "·" }
            canvas.drawText(initial, iconRect.centerX() - textPaint.measureText(initial) / 2f,
                iconRect.centerY() - (textPaint.ascent() + textPaint.descent()) / 2f, textPaint)
        }
        secondaryPaint.textSize = dp(10f)
        val label = "${truncate(old.appName, 7)} · ${truncate(old.title.ifBlank { old.text }, 24)}"
        canvas.drawText(fitText(label, (width - dp(48f)).coerceAtLeast(0f), secondaryPaint),
            dp(36f), dp(65f), secondaryPaint)
        textPaint.color = previousTextColor
        secondaryPaint.color = previousSecondaryColor
        controlPaint.color = previousControlColor
        canvas.restoreToCount(save)
    }

    private fun drawAction(canvas: Canvas, rect: RectF, label: String?) {
        if (label.isNullOrBlank()) return
        controlPaint.alpha = 72
        canvas.drawRoundRect(rect, rect.height() / 2f, rect.height() / 2f, controlPaint)
        textPaint.textSize = dp(9f)
        val shown = fitText(label, rect.width() - dp(8f), textPaint)
        canvas.drawText(shown, rect.centerX() - textPaint.measureText(shown) / 2f,
            rect.centerY() - (textPaint.ascent() + textPaint.descent()) / 2f, textPaint)
    }

    private fun drawControl(canvas: Canvas, rect: RectF, label: String, enabled: Boolean) {
        val target = when {
            rect === prevMediaRect -> TouchTarget.MEDIA_PREV
            rect === playMediaRect -> TouchTarget.MEDIA_PLAY
            rect === nextMediaRect -> TouchTarget.MEDIA_NEXT
            else -> TouchTarget.NONE
        }
        val pressed = enabled && pressedTarget == target
        val save = canvas.save()
        if (pressed) {
            canvas.scale(0.88f, 0.88f, rect.centerX(), rect.centerY())
        }
        controlPaint.alpha = when {
            !enabled -> 22
            pressed -> 112
            else -> 52
        }
        canvas.drawRoundRect(rect, rect.height() / 2f, rect.height() / 2f, controlPaint)
        if (pressed) {
            val previousColor = dividerPaint.color
            val previousStrokeWidth = dividerPaint.strokeWidth
            dividerPaint.color = Color.argb(105, 255, 255, 255)
            dividerPaint.strokeWidth = dp(0.8f)
            canvas.drawRoundRect(rect, rect.height() / 2f, rect.height() / 2f, dividerPaint)
            dividerPaint.color = previousColor
            dividerPaint.strokeWidth = previousStrokeWidth
        }
        val paint = if (enabled) textPaint else secondaryPaint
        paint.textSize = dp(if (pressed) 13f else 12f)
        val x = rect.centerX() - paint.measureText(label) / 2f
        val y = rect.centerY() - (paint.ascent() + paint.descent()) / 2f
        canvas.drawText(label, x, y, paint)
        canvas.restoreToCount(save)
    }

    private fun hitTest(x: Float, y: Float): TouchTarget {
        if (!expanded) return TouchTarget.CAPSULE
        return when {
            !IslandActivityScheduler.isCallDominant() && prevMediaRect.contains(x, y) -> TouchTarget.MEDIA_PREV
            !IslandActivityScheduler.isCallDominant() && playMediaRect.contains(x, y) -> TouchTarget.MEDIA_PLAY
            !IslandActivityScheduler.isCallDominant() && nextMediaRect.contains(x, y) -> TouchTarget.MEDIA_NEXT
            !IslandActivityScheduler.isCallDominant() && mediaProgressHitRect.contains(x, y) && MediaBridge.canSeek && MediaBridge.durationMs > 0L -> TouchTarget.MEDIA_SEEK
            TimerStore.state != TimerStore.State.IDLE && timerResetRect.contains(x, y) -> TouchTarget.TIMER_RESET
            TimerStore.state != TimerStore.State.IDLE && timerToggleRect.contains(x, y) -> TouchTarget.TIMER_TOGGLE
            otpRect.contains(x, y) && NotificationStore.getCurrent()?.otpCode != null -> TouchTarget.OTP_COPY
            undoRect.contains(x, y) && NotificationStore.hasUndo() -> TouchTarget.UNDO_DISMISS
            appIconRect.contains(x, y) && NotificationStore.getCurrent() != null -> TouchTarget.OPEN_NOTICE_APP
            noticeDetailRect.contains(x, y) && NotificationStore.getCurrent() != null && TimerStore.state == TimerStore.State.IDLE && NotificationStore.getCurrent()?.otpCode == null -> TouchTarget.NOTICE_DETAIL
            prevNoticeRect.contains(x, y) && !NotificationStore.hasUndo() && NotificationStore.getCount() > 1 &&
                (liveActivityOwnsNoticePreview(NotificationStore.getCurrent()) ||
                    NotificationStore.getCurrent()?.actions.isNullOrEmpty()) -> TouchTarget.NOTICE_PREV
            nextNoticeRect.contains(x, y) && !NotificationStore.hasUndo() && NotificationStore.getCount() > 1 &&
                (liveActivityOwnsNoticePreview(NotificationStore.getCurrent()) ||
                    NotificationStore.getCurrent()?.actions.isNullOrEmpty()) -> TouchTarget.NOTICE_NEXT
            firstActionRect.contains(x, y) && !NotificationStore.hasUndo() && NotificationStore.getCurrent()?.actions?.isNotEmpty() == true -> TouchTarget.ACTION_ONE
            secondActionRect.contains(x, y) && !NotificationStore.hasUndo() && (NotificationStore.getCurrent()?.actions?.size ?: 0) > 1 -> TouchTarget.ACTION_TWO
            capsuleRect.contains(x, y) -> TouchTarget.CAPSULE
            else -> TouchTarget.NONE
        }
    }

    private fun currentMediaTrackIdentity(): String =
        "${MediaBridge.title}|${MediaBridge.artist}|${MediaBridge.durationMs}"

    private fun isSeekSessionCurrent(): Boolean =
        seekControllerIdentity === MediaBridge.controller &&
            seekTrackIdentity == currentMediaTrackIdentity()

    private fun resetMediaSeekGesture() {
        isSeekingMedia = false
        hasDispatchedMediaSeek = false
        seekControllerIdentity = null
        seekTrackIdentity = ""
        mediaSeekThrottle.reset()
        pressedTarget = TouchTarget.NONE
        invalidate()
    }

    private fun updateMediaSeekPreview(x: Float, dispatch: Boolean) {
        val duration = MediaBridge.durationMs
        val span = mediaProgressRect.width()
        if (duration <= 0L || span <= 0f) return
        val fraction = ((x - mediaProgressRect.left) / span).coerceIn(0f, 1f)
        seekPreviewPositionMs = (duration.toDouble() * fraction.toDouble()).toLong()
        invalidate()
        if (dispatch && isSeekSessionCurrent() &&
            MediaBridge.controller != null && MediaBridge.canSeek) {
            val now = SystemClock.elapsedRealtime()
            if (mediaSeekThrottle.shouldDispatch(now)) {
                MediaBridge.seekToPosition(seekPreviewPositionMs)
                hasDispatchedMediaSeek = true
            }
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_OUTSIDE -> {
                // FLAG_WATCH_OUTSIDE_TOUCH delivers only the initial outside down.
                // The event is observed without taking the gesture away from the app/system UI below.
                if (expanded) {
                    Log.d("DynamicGlassTouch", "OUTSIDE collapse expanded island")
                    if (noticeDetailExpanded) exitNoticeDetail()
                    setExpandedState(false)
                }
                return true
            }
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
                pressedTarget = hitTest(event.x, event.y)
                Log.d("DynamicGlassTouch", "DOWN x=${event.x} y=${event.y} target=$pressedTarget expanded=$expanded size=${width}x$height")
                invalidate()
                if (pressedTarget == TouchTarget.MEDIA_SEEK) {
                    isSeekingMedia = true
                    seekStartPositionMs = MediaBridge.getCurrentPositionMs()
                    seekControllerIdentity = MediaBridge.controller
                    seekTrackIdentity = currentMediaTrackIdentity()
                    hasDispatchedMediaSeek = false
                    mediaSeekThrottle.reset()
                    updateMediaSeekPreview(event.x, dispatch = false)
                }
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (isSeekingMedia) {
                    updateMediaSeekPreview(event.x, dispatch = true)
                    return true
                }
            }
            MotionEvent.ACTION_CANCEL -> {
                if (isSeekingMedia) {
                    // A canceled gesture must not leave an intermediate remote seek applied.
                    if (hasDispatchedMediaSeek && isSeekSessionCurrent()) {
                        MediaBridge.seekToPosition(seekStartPositionMs)
                    }
                    resetMediaSeekGesture()
                }
                pressedTarget = TouchTarget.NONE
                invalidate()
                return true
            }
            MotionEvent.ACTION_UP -> {
                if (isSeekingMedia) {
                    updateMediaSeekPreview(event.x, dispatch = false)
                    if (isSeekSessionCurrent()) {
                        MediaBridge.seekToPosition(seekPreviewPositionMs)
                        performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                    }
                    resetMediaSeekGesture()
                    return true
                }
                val target = pressedTarget
                pressedTarget = TouchTarget.NONE
                Log.d("DynamicGlassTouch", "UP x=${event.x} y=${event.y} downTarget=$target upTarget=${hitTest(event.x, event.y)} expanded=$expanded size=${width}x$height")
                invalidate()
                val dx = event.x - downX
                val dy = event.y - downY

                // In detail mode, vertical gestures page through long notification bodies
                // instead of triggering the island's hide-preview gesture.
                if (expanded && noticeDetailExpanded && noticeDetailRect.contains(downX, downY) &&
                    abs(dy) > dp(18f) && abs(dy) > abs(dx)) {
                    val notice = NotificationStore.getCurrent()
                    if (notice != null) {
                        secondaryPaint.textSize = dp(9.5f)
                        val available = noticeBodyTextWidth()
                        val lines = wrapText(notice.text.ifBlank { "无正文内容" }, available, secondaryPaint)
                        val maxOffset = (lines.size - 2).coerceAtLeast(0)
                        val previousOffset = noticeDetailOffset
                        val pageStep = 2
                        val nextOffset = (previousOffset + if (dy < 0f) pageStep else -pageStep)
                            .coerceIn(0, maxOffset)
                        if (nextOffset != previousOffset) {
                            noticeDetailOffset = nextOffset
                            animateNoticePage(if (dy < 0f) 1f else -1f)
                            performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                        }
                    }
                    return true
                }

                // Swipe up hides only the current island preview; the OS notification remains.
                if (expanded && -dy > dp(34f) && -dy > abs(dx) &&
                    NotificationStore.getCurrent() != null) {
                    NotificationStore.dismissCurrent()
                    performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                    Toast.makeText(context, "已从灵动岛隐藏通知，可点击撤销", Toast.LENGTH_SHORT).show()
                    return true
                }
                // Swipe down restores the most recently hidden preview.
                if (expanded && dy > dp(34f) && dy > abs(dx) && NotificationStore.hasUndo()) {
                    NotificationStore.undoDismiss()
                    performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                    return true
                }

                // Horizontal swipes cycle notifications while expanded.
                if (expanded && abs(dx) > dp(34f) && abs(dx) > abs(dy) &&
                    NotificationStore.getCount() > 1) {
                    animateNoticeChange(dx < 0)
                    performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                    return true
                }

                // Do not let a tap land on controls while the selected notice is
                // visually between two items. Horizontal swipes above remain interruptible.
                if (noticeTransitionAnimator?.isRunning == true) return true
                if (target == TouchTarget.NONE || target != hitTest(event.x, event.y)) return true
                val now = SystemClock.elapsedRealtime()
                if (now - lastClickTime < 140L) return true
                lastClickTime = now

                when (target) {
                    TouchTarget.CAPSULE -> {
                        performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                        performClick()
                    }
                    TouchTarget.MEDIA_PREV -> {
                        performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                        MediaBridge.skipToPrevious()
                    }
                    TouchTarget.MEDIA_PLAY -> {
                        performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                        MediaBridge.togglePlayback()
                    }
                    TouchTarget.MEDIA_NEXT -> {
                        performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                        MediaBridge.skipToNext()
                    }
                    TouchTarget.MEDIA_SEEK -> Unit // Seek is dispatched by the drag gesture handler.
                    TouchTarget.OTP_COPY -> {
                        val code = NotificationStore.getCurrent()?.otpCode
                        if (!code.isNullOrBlank()) {
                            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            clipboard?.setPrimaryClip(ClipData.newPlainText("验证码", code))
                            Toast.makeText(context, "验证码已复制", Toast.LENGTH_SHORT).show()
                        }
                    }
                    TouchTarget.OPEN_NOTICE_APP -> openCurrentNoticeApp()
                    TouchTarget.NOTICE_DETAIL -> {
                        if (noticeDetailExpanded) {
                            exitNoticeDetail()
                        } else {
                            val currentNotice = NotificationStore.getCurrent()
                            if (currentNotice != null && currentNotice.otpCode == null &&
                                TimerStore.state == TimerStore.State.IDLE) {
                                noticeDetailExpanded = true
                                noticeDetailKey = currentNotice.key
                                noticeDetailOffset = 0
                                animateNoticeDetail(1f)
                            }
                        }
                        performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                    }
                    TouchTarget.NOTICE_PREV -> animateNoticeChange(false)
                    TouchTarget.NOTICE_NEXT -> animateNoticeChange(true)
                    TouchTarget.ACTION_ONE -> executeNoticeAction(0)
                    TouchTarget.ACTION_TWO -> executeNoticeAction(1)
                    TouchTarget.UNDO_DISMISS -> NotificationStore.undoDismiss()
                    TouchTarget.TIMER_TOGGLE -> {
                        if (TimerStore.state == TimerStore.State.FINISHED) TimerStore.reset() else TimerStore.toggle()
                        performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                    }
                    TouchTarget.TIMER_RESET -> {
                        TimerStore.reset()
                        performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                    }
                    TouchTarget.NONE -> Unit
                }
                invalidate()
                return true
            }
        }
        return true
    }

    private fun openCurrentNoticeApp() {
        val notice = NotificationStore.getCurrent() ?: return
        try {
            notice.contentIntent?.let { PendingIntentDispatch.send(context, it) }
            if (notice.contentIntent != null) {
                performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                return
            }
        } catch (_: Exception) {
            // The notification may expire while it remains visible in the island.
        }

        try {
            val launchIntent = context.packageManager.getLaunchIntentForPackage(notice.packageName)
            if (launchIntent == null) {
                Toast.makeText(context, "无法打开此应用", Toast.LENGTH_SHORT).show()
                return
            }
            launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
            // A direct startActivity() from an overlay service can be blocked by
            // Android's background-activity-start rules even though the tap is user initiated.
            // Route the fallback through the same explicitly opted-in PendingIntent path.
            val fallback = PendingIntentDispatch.createActivityPendingIntent(
                context,
                launchIntent,
                notice.key.hashCode(),
                notice.key
            )
            PendingIntentDispatch.send(context, fallback)
            performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
        } catch (_: Exception) {
            Toast.makeText(context, "无法打开此应用", Toast.LENGTH_SHORT).show()
        }
    }

    private fun executeNoticeAction(index: Int) {
        val action = NotificationStore.getCurrent()?.actions?.getOrNull(index) ?: return
        if (action.requiresReply && action.remoteInputs.isNotEmpty()) {
            showInlineReply(action)
            return
        }
        try {
            PendingIntentDispatch.send(context, action.pendingIntent)
            performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
        } catch (_: Exception) {
            Toast.makeText(context, "通知操作已失效，请重新通知", Toast.LENGTH_SHORT).show()
        }
    }

    private fun showInlineReply(action: NoticeAction) {
        val remoteInput = action.remoteInputs.firstOrNull() ?: return
        val choices = remoteInput.choices
        if (!remoteInput.allowFreeFormInput && !choices.isNullOrEmpty()) {
            AlertDialog.Builder(context)
                .setTitle("选择回复")
                .setItems(choices) { _, which -> sendRemoteReply(action, remoteInput, choices[which]) }
                .setNegativeButton("取消", null)
                .create()
                .also { dialog ->
                    dialog.window?.setType(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY)
                    dialog.show()
                }
            return
        }

        val input = EditText(context).apply {
            hint = remoteInput.label?.toString()?.ifBlank { "输入回复内容" } ?: "输入回复内容"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            setSingleLine(false)
            maxLines = 4
        }
        val dialog = AlertDialog.Builder(context)
            .setTitle("回复通知")
            .setView(input)
            .setNegativeButton("取消", null)
            .setPositiveButton("发送", null)
            .create()
        dialog.window?.setType(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY)
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val value = input.text?.toString()?.trim().orEmpty()
                if (value.isNotEmpty()) {
                    sendRemoteReply(action, remoteInput, value)
                    dialog.dismiss()
                } else {
                    input.error = "请输入回复内容"
                }
            }
        }
        dialog.show()
    }

    private fun sendRemoteReply(action: NoticeAction, remoteInput: RemoteInput, value: CharSequence) {
        try {
            val fillInIntent = Intent()
            val results = Bundle().apply {
                putCharSequence(remoteInput.resultKey, value)
            }
            RemoteInput.addResultsToIntent(arrayOf(remoteInput), fillInIntent, results)
            PendingIntentDispatch.send(context, action.pendingIntent, fillInIntent)
            performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
            Toast.makeText(context, "回复请求已提交", Toast.LENGTH_SHORT).show()
        } catch (_: Exception) {
            Toast.makeText(context, "回复发送失败，通知可能已失效", Toast.LENGTH_SHORT).show()
        }
    }

    private fun exitNoticeDetail() {
        if (!noticeDetailExpanded && noticeDetailOffset == 0 && noticeDetailKey == null &&
            noticeDetailProgress <= 0f && noticeDetailAnimator?.isRunning != true) return
        noticeDetailExpanded = false
        noticeDetailOffset = 0
        noticePageAnimator?.cancel()
        noticePageAnimator = null
        noticePageProgress = 1f
        // Keep the closing detail bound to its original key until the collapse
        // animation ends. A newly selected notification must not inherit it.
        animateNoticeDetail(0f)
    }

    private fun animateNoticePage(direction: Float) {
        noticePageAnimator?.cancel()
        noticePageDirection = direction
        noticePageProgress = 0f
        noticePageAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 150L
            interpolator = DecelerateInterpolator()
            addUpdateListener { animator ->
                noticePageProgress = animator.animatedValue as Float
                invalidate()
            }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: android.animation.Animator) {
                    if (noticePageAnimator === this@apply) {
                        noticePageProgress = 1f
                        noticePageAnimator = null
                        invalidate()
                    }
                }

                override fun onAnimationCancel(animation: android.animation.Animator) {
                    if (noticePageAnimator === this@apply) {
                        noticePageAnimator = null
                    }
                }
            })
            start()
        }
    }

    private fun animateNoticeDetail(target: Float) {
        noticeDetailAnimator?.cancel()
        val destination = target.coerceIn(0f, 1f)
        if (abs(noticeDetailProgress - destination) < 0.001f) {
            noticeDetailProgress = destination
            if (destination == 0f && !noticeDetailExpanded) {
                noticeDetailKey = null
            }
            noticeDetailAnimator = null
            requestLayout()
            invalidate()
            return
        }
        noticeDetailAnimator = ValueAnimator.ofFloat(noticeDetailProgress, destination).apply {
            duration = 220L
            interpolator = DecelerateInterpolator()
            addUpdateListener { animator ->
                noticeDetailProgress = animator.animatedValue as Float
                requestLayout()
                invalidate()
            }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: android.animation.Animator) {
                    if (noticeDetailAnimator === this@apply) {
                        if (destination == 0f && !noticeDetailExpanded) {
                            noticeDetailKey = null
                        }
                        noticeDetailAnimator = null
                        invalidate()
                    }
                }

                override fun onAnimationCancel(animation: android.animation.Animator) {
                    if (noticeDetailAnimator === this@apply) {
                        noticeDetailAnimator = null
                    }
                }
            })
            start()
        }
    }

    private fun noticeBodyTextWidth(): Float {
        val notice = NotificationStore.getCurrent()
        val controlsWidth = notificationControlsWidth(notice, NotificationStore.getCount())
        return (width - dp(36f) - controlsWidth - dp(8f)).coerceAtLeast(dp(24f))
    }

    private fun wrapText(value: String, maxWidth: Float, paint: Paint): List<String> {
        if (value.isEmpty()) return listOf("")
        if (maxWidth <= 0f) return listOf("")

        // Iterate by Unicode character boundaries rather than UTF-16 Char values.
        // This prevents emoji and supplementary characters from being split in half.
        // Explicit newlines are retained as paragraph boundaries.
        val normalized = value.replace("\r\n", "\n").replace('\r', '\n')
        val iterator = BreakIterator.getCharacterInstance(Locale.getDefault()).apply {
            setText(normalized)
        }
        val lines = mutableListOf<String>()
        val line = StringBuilder()
        var start = iterator.first()
        var end = iterator.next()

        while (end != BreakIterator.DONE) {
            val unit = normalized.substring(start, end)
            if (unit == "\n") {
                lines.add(line.toString())
                line.setLength(0)
            } else {
                val candidate = line.toString() + unit
                if (line.isNotEmpty() && paint.measureText(candidate) > maxWidth) {
                    lines.add(line.toString())
                    line.setLength(0)
                }
                line.append(unit)
            }
            start = end
            end = iterator.next()
        }

        if (line.isNotEmpty() || lines.isEmpty() || normalized.endsWith("\n")) {
            lines.add(line.toString())
        }
        return lines
    }

    private fun splitTextAroundCamera(
        value: String,
        leftWidth: Float,
        rightWidth: Float,
        paint: Paint
    ): Pair<String, String> {
        if (value.isEmpty()) return "" to ""
        val iterator = BreakIterator.getCharacterInstance(Locale.getDefault()).apply {
            setText(value)
        }
        var boundary = iterator.first()
        var split = boundary
        while (true) {
            val next = iterator.next()
            if (next == BreakIterator.DONE) break
            if (paint.measureText(value.substring(0, next)) > leftWidth) break
            split = next
            boundary = next
        }
        val left = value.substring(0, split)
        val remainder = value.substring(split)
        val right = fitText(remainder, rightWidth, paint)
        return left to right
    }

    private fun fitText(value: String, maxWidth: Float, paint: Paint): String {
        if (maxWidth <= 0f) return ""
        if (paint.measureText(value) <= maxWidth) return value
        var result = value
        while (result.isNotEmpty() && paint.measureText("$result…") > maxWidth) {
            result = result.dropLast(1)
        }
        return if (result.isEmpty()) "" else "$result…"
    }

    private fun formatMediaTime(positionMs: Long): String {
        val totalSeconds = positionMs.coerceAtLeast(0L) / 1_000L
        val seconds = totalSeconds % 60L
        val minutes = (totalSeconds / 60L) % 60L
        val hours = totalSeconds / 3_600L
        return if (hours > 0L) {
            String.format(Locale.ROOT, "%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.ROOT, "%d:%02d", totalSeconds / 60L, seconds)
        }
    }

    private fun truncate(value: String, maxLength: Int): String =
        if (value.length > maxLength) value.take(maxLength) + "…" else value

    private fun withAlpha(color: Int, alpha: Int): Int =
        (color and 0x00FFFFFF) or (alpha.coerceIn(0, 255) shl 24)

    private fun dp(value: Float): Float = value * density
    private fun dpInt(value: Int): Int = (value * density).toInt()
}
