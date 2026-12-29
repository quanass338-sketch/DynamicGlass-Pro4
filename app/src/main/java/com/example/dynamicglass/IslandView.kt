package com.example.dynamicglass

import android.animation.ValueAnimator
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.app.ActivityOptions
import android.app.AlertDialog
import android.app.PendingIntent
import android.app.RemoteInput
import android.content.ClipData
import android.content.ClipboardManager
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.Toast
import android.widget.ArrayAdapter
import android.widget.AutoCompleteTextView
import android.widget.LinearLayout
import android.widget.Spinner
import android.widget.TextView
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

    private var expanded = false
    private var expansionProgress = 0f
    private var expansionAnimator: ValueAnimator? = null
    private var capsulePressAnimator: ValueAnimator? = null
    private var capsulePressScale = 1f
    private var autoExpandedForCall = false
    private var phase = 0f
    private var isPaused = false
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
    private var inlineReplyDialog: AlertDialog? = null
    private var inlineReplyNoticeKey: String? = null
    private var inlineReplyNoticeTimestamp: Long? = null
    private var inlineReplyActionIndex: Int? = null
    private var inlineReplyPendingIntent: android.app.PendingIntent? = null
    private var inlineReplyInputContract: List<NotificationReplyInputDescriptor>? = null
    private var noticeTransitionAnimator: ValueAnimator? = null
    private var downX = 0f
    private var downY = 0f
    private val notificationShadeGesture = NotificationShadeGesture()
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
    private val capsuleClipPath = Path()
    private val prevMediaRect = RectF()
    private val playMediaRect = RectF()
    private val nextMediaRect = RectF()
    private val otpRect = RectF()
    private val prevNoticeRect = RectF()
    private val nextNoticeRect = RectF()
    private val currentNoticeCardRect = RectF()
    private val groupFilterRect = RectF()
    private val groupPickerRowRects = List(5) { RectF() }
    private var groupPickerPackages: List<String?> = emptyList()
    private var groupPickerOpen = false
    private var groupPickerPage = 0
    private val nextNoticeCardRect = RectF()
    private val firstActionRect = RectF()
    private val secondActionRect = RectF()
    private val undoRect = RectF()
    private val timerToggleRect = RectF()
    private val timerResetRect = RectF()
    private val mediaProgressRect = RectF()
    private val mediaProgressHitRect = RectF()
    private val albumArtRect = RectF()
    private val appIconRect = RectF()
    private val appLaunchRect = RectF()
    private val noticeDetailRect = RectF()
    private val albumArtClip = Path()
    private val albumArtPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val navigationActivityGlyph by lazy { context.getDrawable(R.drawable.ic_activity_navigation) }
    private val deliveryActivityGlyph by lazy { context.getDrawable(R.drawable.ic_activity_delivery) }
    private val rideActivityGlyph by lazy { context.getDrawable(R.drawable.ic_activity_ride) }

    private var observedAlbumArt: android.graphics.Bitmap? = null
    private var previousAlbumArt: android.graphics.Bitmap? = null
    private var albumArtTransitionProgress = 1f
    private var albumArtTransitionAnimator: ValueAnimator? = null
    private var observedMediaTextIdentity = mediaTextIdentity()
    private var observedMediaTitle = MediaBridge.title
    private var observedMediaArtist = MediaBridge.artist
    private var observedPlaybackState = MediaBridge.isPlaying
    private var outgoingPlaybackGlyph: String? = null
    private var playbackTransitionProgress = 1f
    private var playbackTransitionAnimator: ValueAnimator? = null
    private var previousMediaTitle: String? = null
    private var previousMediaArtist: String? = null

    private enum class TouchTarget {
        NONE, CAPSULE, OPEN_NOTICE_APP, GROUP_FILTER, GROUP_PICKER_ROW, NOTICE_DETAIL, MEDIA_PREV, MEDIA_PLAY, MEDIA_NEXT, MEDIA_SEEK, OTP_COPY, NOTICE_PREV, NOTICE_NEXT, CURRENT_NOTICE_CARD, NEXT_NOTICE_CARD, ACTION_ONE, ACTION_TWO, UNDO_DISMISS, TIMER_TOGGLE, TIMER_RESET
    }

    private var pressedTarget = TouchTarget.NONE
    private var pressedNoticeKey: String? = null
    private var pressedNoticeTimestamp: Long? = null
    private var pressedNoticeActionIndex: Int? = null
    private var pressedNoticeActionIntent: PendingIntent? = null
    private var isSeekingMedia = false
    private var seekPreviewPositionMs = 0L
    private var seekStartPositionMs = 0L
    private var seekControllerIdentity: Any? = null
    private var seekTrackIdentity = ""
    private var hasDispatchedMediaSeek = false
    private val mediaSeekThrottle = MediaSeekThrottle()
    private var transitionIncomingKey: String? = null
    private var observedPrimaryActivity = IslandActivityScheduler.primaryActivity()
    private var observedNoticeSnapshot: NoticeItem? = NotificationStore.getCurrent()
    private var outgoingActivityLabel: String? = null
    private var activityTransitionProgress = 1f
    private var activityTransitionAnimator: ValueAnimator? = null
    private var selectedLiveActivityKey: String? = null
    private var liveActivityPageAnimator: ValueAnimator? = null
    private var liveActivityTransitionProgress = 1f
    private var liveActivityTransitionOffset = 0f
    private var observedSelectedLiveActivity: LiveActivityStore.Snapshot? = null
    private var outgoingLiveActivityHeadline: String? = null
    private var outgoingLiveActivityDetail: String? = null
    private var liveActivityContentProgress = 1f
    private var liveActivityContentAnimator: ValueAnimator? = null
    private var liveActivityStageAnimator: ValueAnimator? = null
    private var liveActivityStageProgress = 1f

    private fun closeGroupPickerWhenNotificationIsNotPrimary() {
        if (groupPickerOpen &&
            IslandActivityScheduler.primaryActivity() != IslandActivityScheduler.Activity.NOTIFICATION) {
            groupPickerOpen = false
            groupPickerPage = 0
            requestLayout()
        }
    }

    private val stateUpdateListener: () -> Unit = {
        if (!isPaused) {
            // Read one consistent notification snapshot for this UI update.
            // It is also used to invalidate any reply dialog tied to an older item.
            val currentNotice = NotificationStore.getCurrent()
            closeGroupPickerWhenNotificationIsNotPrimary()
            syncAlbumArtTransition()
            syncPlaybackStateTransition()
            syncPrimaryActivityTransition()
            syncLiveActivitySelection()
            if (isSeekingMedia && !isSeekSessionCurrent()) {
                // The media session or track changed mid-gesture. Do not send the
                // old drag target (or its rollback) to the newly active session.
                resetMediaSeekGesture()
            }
            dismissInlineReplyDialogIfStale()
            val previousNotice = observedNoticeSnapshot
            if (currentNotice?.key != previousNotice?.key) {
                observedNoticeSnapshot = currentNotice
                if (currentNotice != null) animateNotificationArrival(previousNotice, currentNotice)
            }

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
            closeGroupPickerWhenNotificationIsNotPrimary()
            when (CallStateStore.state) {
                CallStateStore.State.RINGING, CallStateStore.State.OFFHOOK -> {
                    if (!expanded) {
                        setExpandedState(true)
                        autoExpandedForCall = true
                    }
                }
                CallStateStore.State.IDLE -> {
                    if (autoExpandedForCall) {
                        setExpandedState(false)
                        autoExpandedForCall = false
                    }
                }
            }
            invalidate()
        }
    }

    private fun hasAnimatedLiveActivity(): Boolean {
        // Only animate an active, stage-aware activity currently rendered as
        // the primary panel. Completed/unknown states remain static to save power.
        if (IslandActivityScheduler.primaryActivity() != IslandActivityScheduler.Activity.LIVE_ACTIVITY) {
            return false
        }
        val activity = LiveActivityStore.snapshot() ?: return false
        val stage = LiveActivityStagePolicy.classify(
            activity.category, activity.headline, activity.detail, activity.status
        )
        return LiveActivityStagePolicy.shouldAnimate(stage)
    }

    private val animRunnable = object : Runnable {
        override fun run() {
            if (isPaused || !isAttachedToWindow) return
            val theme = GlassTheme.getCurrent(context)
            val animatedActivity = hasAnimatedLiveActivity()
            // Keep event-driven text updates separate from the modest animation
            // loop required by delivery, ride-hailing and navigation glyphs.
            val intervalMs = when {
                expanded && MediaBridge.isPlaying -> 120L
                MediaBridge.hasActiveSession && MediaBridge.isPlaying -> 500L
                expanded && animatedActivity -> 180L
                animatedActivity -> 420L
                theme.isAnimated -> 120L
                BatteryStatusStore.snapshot()?.charging == true -> 220L
                else -> return
            }
            if (theme.isAnimated || animatedActivity || BatteryStatusStore.snapshot()?.charging == true) {
                phase = (phase + 0.045f * (intervalMs / 80f)) % (Math.PI.toFloat() * 2f)
            }
            invalidate()
            handler.postDelayed(this, intervalMs)
        }
    }

    private fun scheduleAnimationLoop() {
        handler.removeCallbacks(animRunnable)
        if (isPaused || !isAttachedToWindow) return
        val theme = GlassTheme.getCurrent(context)
        if (theme.isAnimated || hasAnimatedLiveActivity() ||
            (MediaBridge.hasActiveSession && MediaBridge.isPlaying) ||
            BatteryStatusStore.snapshot()?.charging == true) {
            handler.post(animRunnable)
        }
    }

    init {
        contentDescription = "DynamicGlass 灵动岛，点击展开或收起"
        isClickable = true
        isFocusable = false
        isFocusableInTouchMode = false
    }

    // Route taps through the standard View click contract as well as the
    // custom gesture handler. This improves compatibility with OEM overlay
    // dispatch and keeps accessibility click semantics consistent.
    override fun performClick(): Boolean {
        super.performClick()
        performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
        setExpandedState(!expanded)
        return true
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        NotificationStore.addListener(stateUpdateListener)
        MediaBridge.addListener(stateUpdateListener)
        BatteryStatusStore.addListener(stateUpdateListener)
        LiveActivityStore.addListener(stateUpdateListener)
        TimerStore.addListener(stateUpdateListener)
        CallStateStore.addListener(callStateListener)
        syncLiveActivitySelection()
        syncPrimaryActivityTransition()
        scheduleAnimationLoop()
    }

    override fun onDetachedFromWindow() {
        dismissInlineReplyDialog()
        NotificationStore.removeListener(stateUpdateListener)
        MediaBridge.removeListener(stateUpdateListener)
        BatteryStatusStore.removeListener(stateUpdateListener)
        LiveActivityStore.removeListener(stateUpdateListener)
        TimerStore.removeListener(stateUpdateListener)
        CallStateStore.removeListener(callStateListener)
        handler.removeCallbacks(animRunnable)
        val detachedTransition = noticeTransitionAnimator
        noticeTransitionAnimator = null
        detachedTransition?.cancel()
        outgoingNotice = null
        transitionIncomingKey = null
        noticeTransitionProgress = 1f
        expansionAnimator?.cancel()
        expansionAnimator = null
        noticeDetailAnimator?.cancel()
        noticeDetailAnimator = null
        noticePageAnimator?.cancel()
        noticePageAnimator = null
        albumArtTransitionAnimator?.cancel()
        albumArtTransitionAnimator = null
        playbackTransitionAnimator?.cancel()
        playbackTransitionAnimator = null
        outgoingPlaybackGlyph = null
        playbackTransitionProgress = 1f
        activityTransitionAnimator?.cancel()
        activityTransitionAnimator = null
        liveActivityPageAnimator?.cancel()
        liveActivityPageAnimator = null
        liveActivityContentAnimator?.cancel()
        liveActivityContentAnimator = null
        liveActivityStageAnimator?.cancel()
        liveActivityStageAnimator = null
        liveActivityStageProgress = 1f
        outgoingLiveActivityHeadline = null
        outgoingLiveActivityDetail = null
        liveActivityContentProgress = 1f
        liveActivityTransitionProgress = 1f
        liveActivityTransitionOffset = 0f
        outgoingActivityLabel = null
        activityTransitionProgress = 1f
        capsulePressAnimator?.cancel()
        capsulePressAnimator = null
        capsulePressScale = 1f
        previousAlbumArt = null
        observedAlbumArt = MediaBridge.albumArt
        observedMediaTextIdentity = mediaTextIdentity()
        observedMediaTitle = MediaBridge.title
        observedMediaArtist = MediaBridge.artist
        previousMediaTitle = null
        previousMediaArtist = null
        albumArtTransitionProgress = 1f
        super.onDetachedFromWindow()
    }

    fun pauseAnimation() {
        isPaused = true
        handler.removeCallbacks(animRunnable)
    }

    fun resumeAnimation() {
        if (!isPaused) return
        isPaused = false
        // Notification updates can arrive while rendering is paused. Revalidate
        // any open reply dialog before it becomes interactive again.
        dismissInlineReplyDialogIfStale()
        syncPlaybackStateTransition()
        syncLiveActivitySelection()
        syncPrimaryActivityTransition()
        val currentNotice = NotificationStore.queueSnapshot().current
        val previousNotice = observedNoticeSnapshot
        if (currentNotice?.key != previousNotice?.key) {
            observedNoticeSnapshot = currentNotice
            if (currentNotice != null) animateNotificationArrival(previousNotice, currentNotice)
        }
        scheduleAnimationLoop()
        callStateListener()
        invalidate()
    }

    fun refreshConfig() {
        cachedTheme = null
        retimeRunningNotificationTransition()
        scheduleAnimationLoop()
        requestLayout()
        invalidate()
    }

    /**
     * Apply a changed notification-arrival speed without restarting the
     * transition from zero or leaving the old duration in effect.
     */
    private fun retimeRunningNotificationTransition() {
        val currentAnimator = noticeTransitionAnimator ?: return
        if (!currentAnimator.isRunning || transitionIncomingKey == null) return

        val progress = noticeTransitionProgress.coerceIn(0f, 1f)
        if (progress >= 1f) return

        // Detach before cancelling so the old listener cannot clear the new animator.
        noticeTransitionAnimator = null
        currentAnimator.cancel()

        val speed = context.getSharedPreferences(GlassTheme.PREFS_NAME, Context.MODE_PRIVATE)
            .getInt("notification_animation_speed_percent", 100).coerceIn(60, 160)
        val fullDuration = 260L * 100L / speed
        val remainingDuration = (fullDuration * (1f - progress)).toLong().coerceAtLeast(80L)

        noticeTransitionAnimator = ValueAnimator.ofFloat(progress, 1f).apply {
            duration = remainingDuration
            interpolator = DecelerateInterpolator()
            addUpdateListener { animator ->
                if (noticeTransitionAnimator === this@apply) {
                    noticeTransitionProgress = animator.animatedValue as Float
                    noticeTransitionX = dp(18f) * (1f - noticeTransitionProgress)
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
                    if (noticeTransitionAnimator === this@apply) noticeTransitionAnimator = null
                }
            })
            start()
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val prefs = context.getSharedPreferences(GlassTheme.PREFS_NAME, Context.MODE_PRIVATE)
        val screenWidthDp = (resources.displayMetrics.widthPixels / density).toInt()
        val maxWidthDp = (screenWidthDp - 24).coerceAtLeast(120)
        val baseWidthDp = prefs.getInt("width_dp", 132).coerceIn(120, maxWidthDp)
        // Interpolate both axes so the compact capsule physically morphs into
        // the wider island instead of jumping to its expanded bounds.
        val compactWidthDp = baseWidthDp.coerceAtMost(maxWidthDp).toFloat()
        val liveActivityActive = IslandActivityScheduler.primaryActivity() == IslandActivityScheduler.Activity.LIVE_ACTIVITY
        val isMediaExpanded = MediaBridge.hasActiveSession && !IslandActivityScheduler.isCallDominant()
        val configuredMediaWidth = prefs.getInt("media_expanded_width_dp", 248)
        val mediaMaxWidth = (screenWidthDp - 32).coerceIn(220, 290)
        val configuredPopupWidth = prefs.getInt("popup_width_dp", 296)
            .coerceIn(220, (screenWidthDp - 24).coerceAtLeast(220))
        val expandedWidthDp = when {
            isMediaExpanded -> configuredMediaWidth.coerceIn(220, mediaMaxWidth).toFloat()
            liveActivityActive -> configuredPopupWidth.toFloat()
            else -> configuredPopupWidth.toFloat()
        }
        val compactHeightDp = prefs.getInt("capsule_height_dp", 38).coerceIn(32, 52).toFloat()
        val expandedHeightDp = when {
            isMediaExpanded -> prefs.getInt("media_expanded_height_dp", 238).coerceIn(180, 260).toFloat()
            liveActivityActive -> if (LiveActivityStore.snapshots().size > 1) 180f else prefs.getInt("popup_height_dp", 132).coerceIn(110, 220).toFloat()
            groupPickerOpen -> 220f
            else -> prefs.getInt("popup_height_dp", 132).coerceIn(82, 220).toFloat() +
                42f * noticeDetailProgress.coerceIn(0f, 1f)
        }
        val progress = expansionProgress.coerceIn(0f, 1f)
        val measuredWidthDp = compactWidthDp + (expandedWidthDp - compactWidthDp) * progress
        val measuredHeightDp = compactHeightDp + (expandedHeightDp - compactHeightDp) * progress
        setMeasuredDimension(dpInt(measuredWidthDp.toInt()), dpInt(measuredHeightDp.toInt()))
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
    private fun notificationControlsWidth(notice: NoticeItem?, count: Int): Float = when {
        NotificationStore.hasUndo() -> dp(70f)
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
        currentNoticeCardRect.set(dp(12f), dp(80f), w / 2f - dp(4f), dp(124f))
        nextNoticeCardRect.set(w / 2f + dp(4f), dp(80f), w - dp(12f), dp(124f))
        timerToggleRect.set(w - dp(68f), noticeTop, w - dp(12f), noticeTop + noticeButtonSize)
        timerResetRect.set(w - dp(126f), noticeTop, w - dp(74f), noticeTop + noticeButtonSize)
        // Keep the app identity row aligned with its icon in both compact and
        // detail states. Its hit target must not overlap the notification body.
        val iconTop = dp(54f)
        appIconRect.set(dp(14f), iconTop, dp(28f), iconTop + dp(14f))
        val detailControlsWidth = notificationControlsWidth(detailNotice, NotificationStore.getCount())
        val detailTextRight = (w - detailControlsWidth - dp(8f)).coerceAtLeast(dp(36f))
        // Expand the launch target around the 14dp icon without overlapping the group control.
        appLaunchRect.set(dp(2f), dp(42f), dp(42f), dp(82f))
        groupFilterRect.set(dp(46f), dp(50f), detailTextRight, dp(70f))
        groupPickerRowRects.forEachIndexed { index, rect ->
            val top = dp(78f + index * 25f)
            rect.set(dp(12f), top, w - dp(12f), top + dp(22f))
        }
        noticeDetailRect.set(dp(34f), dp(72f), detailTextRight, dp(124f))
        val primaryActivity = IslandActivityScheduler.primaryActivity()
        val mediaShowcase = expansionProgress > 0.5f &&
            IslandTouchRoutingPolicy.usesMediaShowcase(primaryActivity)
        if (mediaShowcase) {
            val controlY = dp(184f)
            val controlSize = dp(38f)
            val center = w / 2f
            playMediaRect.set(center - controlSize / 2f, controlY, center + controlSize / 2f, controlY + controlSize)
            prevMediaRect.set(center - dp(82f), controlY + dp(3f), center - dp(44f), controlY + dp(35f))
            nextMediaRect.set(center + dp(44f), controlY + dp(3f), center + dp(82f), controlY + dp(35f))
            mediaProgressRect.set(dp(28f), dp(143f), w - dp(28f), dp(145f))
            mediaProgressHitRect.set(mediaProgressRect.left, dp(134f), mediaProgressRect.right, dp(153f))
            albumArtRect.set(dp(12f), dp(12f), dp(42f), dp(42f))
        } else {
            albumArtRect.set(dp(12f), dp(7f), dp(42f), dp(37f))
            mediaProgressRect.set(dp(50f), dp(39f), (w - dp(112f)).coerceAtLeast(dp(55f)), dp(41f))
            mediaProgressHitRect.set(mediaProgressRect.left, dp(33f), mediaProgressRect.right, dp(44f))
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val pressSave = canvas.save()
        canvas.scale(capsulePressScale, capsulePressScale, width / 2f, height / 2f)
        // Keep one continuous rounded silhouette through the whole morph.
        val configuredRadius = context.getSharedPreferences(GlassTheme.PREFS_NAME, Context.MODE_PRIVATE)
            .getInt("popup_radius_dp", 28).coerceIn(8, 40)
        val radius = minOf(height / 2f, dp(configuredRadius.toFloat()))
        capsuleClipPath.reset()
        capsuleClipPath.addRoundRect(capsuleRect, radius, radius, Path.Direction.CW)

        // Flat Dynamic Island finish: opaque pure-black surface with no glass
        // tint, gradient, reflective rim, glow, or decorative border.
        backgroundPaint.color = Color.BLACK
        canvas.drawPath(capsuleClipPath, backgroundPaint)

        // Keep theme accent colors for media progress and controls only.
        accentPaint.color = GlassTheme.getCurrent(context).accentColor
        // Ease content opacity independently from the capsule's size animation.
        // This keeps labels and controls from appearing abruptly during morphing.
        val rawProgress = expansionProgress.coerceIn(0f, 1f)
        // Let the silhouette begin morphing before expanded controls fade in.
        val contentT = ((rawProgress - 0.12f) / 0.88f).coerceIn(0f, 1f)
        val contentProgress = contentT * contentT * (3f - 2f * contentT)
        val collapsedAlpha = (255f * (1f - contentProgress)).toInt().coerceIn(0, 255)
        val expandedAlpha = (255f * contentProgress).toInt().coerceIn(0, 255)

        // Both visual states stay clipped to the same black capsule silhouette.
        if (collapsedAlpha > 0) {
            val save = canvas.saveLayerAlpha(capsuleRect, collapsedAlpha)
            canvas.clipPath(capsuleClipPath)
            drawCollapsed(canvas)
            canvas.restoreToCount(save)
        }
        if (expandedAlpha > 0) {
            val save = canvas.saveLayerAlpha(capsuleRect, expandedAlpha)
            canvas.clipPath(capsuleClipPath)
            drawExpanded(canvas)
            canvas.restoreToCount(save)
        }
        canvas.restoreToCount(pressSave)
    }

    private fun activityLabel(activity: IslandActivityScheduler.Activity): String {
        val notice = NotificationStore.getCurrent()
        val battery = BatteryStatusStore.snapshot()
        return when (activity) {
            IslandActivityScheduler.Activity.CALL -> CallStateStore.displayLabel()
            IslandActivityScheduler.Activity.TIMER -> "计时 " + TimerStore.formattedRemaining()
            IslandActivityScheduler.Activity.PLAYING_MEDIA,
            IslandActivityScheduler.Activity.PAUSED_MEDIA -> if (MediaBridge.title.isNotBlank()) truncate(MediaBridge.title, 18) else "媒体播放"
            IslandActivityScheduler.Activity.LIVE_ACTIVITY -> LiveActivityStore.snapshot()?.let {
                truncate(it.headline, 18)
            } ?: "实时活动"
            IslandActivityScheduler.Activity.OTP -> "验证码 · ${notice?.otpCode.orEmpty()}"
            IslandActivityScheduler.Activity.NOTIFICATION -> notice?.title?.takeIf { it.isNotBlank() }?.let { truncate(it, 18) } ?: "新通知"
            IslandActivityScheduler.Activity.BATTERY -> if (battery?.charging == true) "充电中 · ${battery.levelPercent}%" else "电量 ${battery?.levelPercent ?: 0}%"
            IslandActivityScheduler.Activity.IDLE -> "DynamicGlass"
        }
    }

    private fun syncPrimaryActivityTransition() {
        val nextActivity = IslandActivityScheduler.primaryActivity()
        if (nextActivity == observedPrimaryActivity) return
        val previousLabel = activityLabel(observedPrimaryActivity)
        observedPrimaryActivity = nextActivity

        // Live-activity page/content animations belong only to the live-activity
        // primary panel. Stop them as soon as another activity takes priority.
        if (!LiveActivityPanelTransitionPolicy.shouldAnimate(nextActivity)) {
            liveActivityPageAnimator?.cancel()
            liveActivityPageAnimator = null
            liveActivityContentAnimator?.cancel()
            liveActivityContentAnimator = null
            outgoingLiveActivityHeadline = null
            outgoingLiveActivityDetail = null
            liveActivityContentProgress = 1f
            liveActivityTransitionProgress = 1f
            liveActivityTransitionOffset = 0f
        }

        requestLayout()
        activityTransitionAnimator?.cancel()
        activityTransitionAnimator = null
        if (!isAttachedToWindow) {
            outgoingActivityLabel = null
            activityTransitionProgress = 1f
            return
        }
        outgoingActivityLabel = previousLabel
        activityTransitionProgress = 0f
        activityTransitionAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 240L
            interpolator = android.view.animation.PathInterpolator(0.2f, 0f, 0f, 1f)
            addUpdateListener { animator ->
                if (activityTransitionAnimator === this@apply) {
                    activityTransitionProgress = animator.animatedValue as Float
                    invalidate()
                }
            }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: android.animation.Animator) {
                    if (activityTransitionAnimator === this@apply) {
                        outgoingActivityLabel = null
                        activityTransitionProgress = 1f
                        activityTransitionAnimator = null
                        invalidate()
                    }
                }
                override fun onAnimationCancel(animation: android.animation.Animator) {
                    if (activityTransitionAnimator === this@apply) {
                        activityTransitionAnimator = null
                    }
                }
            })
            start()
        }
    }

    /**
     * Resolve the physical center camera aperture when the display exposes it.
     * Samsung hole-punch panels may report no DisplayCutout; retain a conservative
     * 24dp half-gap in that case so text never crosses the camera center.
     */
    private fun cameraSafeHalfWidth(): Float {
        val fallback = dp(24f)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return fallback
        val centerX = width / 2
        val cutout = rootWindowInsets?.displayCutout?.boundingRects
            ?.filter { kotlin.math.abs(it.centerX() - centerX) <= dp(72f) }
            ?.maxByOrNull { it.width() * it.height() }
        return maxOf(fallback, cutout?.width()?.div(2f)?.plus(dp(8f)) ?: fallback)
    }

    private fun drawCameraSafeText(
        canvas: Canvas,
        value: String,
        startX: Float,
        endX: Float,
        baseline: Float,
        paint: Paint,
        alpha: Int = 255
    ) {
        if (value.isBlank()) return
        val originalAlpha = paint.alpha
        val originalAlign = paint.textAlign
        paint.alpha = alpha.coerceIn(0, 255)
        paint.textAlign = Paint.Align.LEFT
        val gap = cameraSafeHalfWidth()
        val leftWidth = (width / 2f - gap - startX).coerceAtLeast(0f)
        val rightX = width / 2f + gap
        val rightWidth = (endX - rightX).coerceAtLeast(0f)
        val (left, right) = splitTextAroundCamera(value, leftWidth, rightWidth, paint)
        if (left.isNotEmpty()) canvas.drawText(left, startX, baseline, paint)
        if (right.isNotEmpty()) canvas.drawText(right, rightX, baseline, paint)
        paint.alpha = originalAlpha
        paint.textAlign = originalAlign
    }

    private fun drawCameraSafeActivityLabel(canvas: Canvas, label: String, baseline: Float, alpha: Int, offsetY: Float) {
        drawCameraSafeText(
            canvas, label, dp(34f), width - dp(14f), baseline + offsetY, textPaint, alpha
        )
    }

    private fun drawCollapsed(canvas: Canvas) {
        val activity = IslandActivityScheduler.primaryActivity()
        val label = activityLabel(activity)
        val hasMedia = MediaBridge.hasActiveSession
        val notice = NotificationStore.getCurrent()
        val centerY = height / 2f
        if (activity == IslandActivityScheduler.Activity.PLAYING_MEDIA ||
            activity == IslandActivityScheduler.Activity.LIVE_ACTIVITY) {
            for (i in 0..3) {
                val barHeight = dp(5f + ((i + 1) * 2f * (0.5f + 0.5f * sin(phase + i).toDouble())).toFloat())
                val x = dp(15f + i * 4f)
                canvas.drawRoundRect(x, centerY - barHeight / 2f, x + dp(2.5f),
                    centerY + barHeight / 2f, dp(2f), dp(2f), accentPaint)
            }
        } else if (activity == IslandActivityScheduler.Activity.PAUSED_MEDIA) {
            val pauseHeight = dp(12f)
            canvas.drawRoundRect(dp(16f), centerY - pauseHeight / 2f,
                dp(18.5f), centerY + pauseHeight / 2f, dp(1.2f), dp(1.2f), accentPaint)
            canvas.drawRoundRect(dp(21f), centerY - pauseHeight / 2f,
                dp(23.5f), centerY + pauseHeight / 2f, dp(1.2f), dp(1.2f), accentPaint)
        } else {
            val battery = BatteryStatusStore.snapshot()
            if (notice == null && battery?.charging == true) {
                // Original vector-style charging glyph: drawn locally, so no image
                // download or external animation asset is required at runtime.
                val pulse = 0.72f + 0.28f * sin(phase.toDouble()).toFloat()
                val bolt = Path().apply {
                    moveTo(dp(22f), centerY - dp(9f)); lineTo(dp(14f), centerY + dp(1f))
                    lineTo(dp(19f), centerY + dp(1f)); lineTo(dp(17f), centerY + dp(9f))
                    lineTo(dp(27f), centerY - dp(3f)); lineTo(dp(21f), centerY - dp(3f)); close()
                }
                accentPaint.alpha = (255f * pulse).toInt().coerceIn(0, 255)
                canvas.drawPath(bolt, accentPaint)
                accentPaint.alpha = 255
            }
        }

        textPaint.textSize = dp(11.5f)
        val baseline = centerY - (textPaint.ascent() + textPaint.descent()) / 2f
        val progress = activityTransitionProgress.coerceIn(0f, 1f)
        val runningTransition = outgoingActivityLabel != null && progress < 1f
        if (runningTransition) {
            drawCameraSafeActivityLabel(canvas, outgoingActivityLabel.orEmpty(), baseline,
                (255f * (1f - progress)).toInt(), -dp(5f) * progress)
            drawCameraSafeActivityLabel(canvas, label, baseline,
                (255f * progress).toInt(), dp(5f) * (1f - progress))
        } else {
            drawCameraSafeActivityLabel(canvas, label, baseline, 255, 0f)
        }

    }

    /**
     * Playback-state animation is keyed only to the MediaSession play/pause flag.
     * Position and metadata callbacks cannot restart this short transition.
     */
    private fun syncPlaybackStateTransition() {
        val nextPlaying = MediaBridge.isPlaying
        if (nextPlaying == observedPlaybackState) return
        val previousGlyph = if (observedPlaybackState) "Ⅱ" else "▶"
        observedPlaybackState = nextPlaying
        playbackTransitionAnimator?.cancel()
        playbackTransitionAnimator = null

        if (!isAttachedToWindow || isPaused) {
            outgoingPlaybackGlyph = null
            playbackTransitionProgress = 1f
            return
        }

        outgoingPlaybackGlyph = previousGlyph
        playbackTransitionProgress = 0f
        playbackTransitionAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 190L
            interpolator = DecelerateInterpolator()
            addUpdateListener { animator ->
                if (playbackTransitionAnimator === this@apply) {
                    playbackTransitionProgress = animator.animatedValue as Float
                    invalidate()
                }
            }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: android.animation.Animator) {
                    if (playbackTransitionAnimator === this@apply) {
                        outgoingPlaybackGlyph = null
                        playbackTransitionProgress = 1f
                        playbackTransitionAnimator = null
                        invalidate()
                    }
                }
                override fun onAnimationCancel(animation: android.animation.Animator) {
                    if (playbackTransitionAnimator === this@apply) {
                        playbackTransitionAnimator = null
                    }
                }
            })
            start()
        }
    }

    /**
     * Start a transition only when the actual bitmap reference changes.
     * Playback-position callbacks therefore cannot restart the animation.
     */
    private fun mediaTextIdentity(): String =
        "${MediaBridge.mediaId}|${MediaBridge.title}|${MediaBridge.artist}|${MediaBridge.durationMs}"

    private fun syncAlbumArtTransition() {
        val next = MediaBridge.albumArt
        val nextTextIdentity = mediaTextIdentity()
        val artworkChanged = next !== observedAlbumArt
        val textChanged = nextTextIdentity != observedMediaTextIdentity
        if (!artworkChanged && !textChanged) return

        if (textChanged) {
            // MediaBridge publishes the new metadata before notifying listeners.
            // Keep the last rendered values separately so the outgoing title and
            // artist really belong to the previous track, not the incoming one.
            previousMediaTitle = observedMediaTitle.takeIf { it.isNotBlank() }
            previousMediaArtist = observedMediaArtist
            observedMediaTitle = MediaBridge.title
            observedMediaArtist = MediaBridge.artist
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
                if (albumArtTransitionAnimator === this@apply) {
                    albumArtTransitionProgress = animator.animatedValue as Float
                    invalidate()
                }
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
                        previousAlbumArt = null
                        previousMediaTitle = null
                        previousMediaArtist = null
                        albumArtTransitionProgress = 1f
                        invalidate()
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
        textPaint.textSize = dp(17f)
        textPaint.textAlign = Paint.Align.CENTER
        canvas.drawText(fitText(title, width - dp(44f), textPaint), width / 2f, dp(91f), textPaint)
        secondaryPaint.textSize = dp(12f)
        secondaryPaint.textAlign = Paint.Align.CENTER
        canvas.drawText(fitText(truncate(artist, 48), width - dp(48f), secondaryPaint), width / 2f, dp(112f), secondaryPaint)

        // Offline animated music visualizer. It is driven by the local animation
        // phase and playback state; no microphone, network, or audio recording.
        if (MediaBridge.isPlaying) {
            val barCount =  thirtyTwoBars()
            val centerX = width / 2f
            val totalWidth = minOf(width - dp(72f), dp(176f))
            val barGap = dp(2f)
            val barWidth = ((totalWidth - barGap * (barCount - 1)) / barCount).coerceAtLeast(dp(1f))
            val startX = centerX - (barCount * barWidth + (barCount - 1) * barGap) / 2f
            val baseline = dp(137f)
            val oldAlpha = accentPaint.alpha
            for (index in 0 until barCount) {
                val wave = (sin(phase * 1.7f + index * 0.62f) * 0.5f + 0.5f)
                val envelope = (0.25f + wave * 0.75f)
                val barHeight = dp(3f) + dp(12f) * envelope
                val left = startX + index * (barWidth + barGap)
                val bar = RectF(left, baseline - barHeight, left + barWidth, baseline)
                accentPaint.alpha = (150 + wave * 105f).toInt().coerceIn(0, 255)
                canvas.drawRoundRect(bar, barWidth / 2f, barWidth / 2f, accentPaint)
            }
            accentPaint.alpha = oldAlpha
        } else {
            secondaryPaint.textSize = dp(10f)
            secondaryPaint.textAlign = Paint.Align.CENTER
            canvas.drawText("已暂停", width / 2f, dp(137f), secondaryPaint)
        }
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
        canvas.drawText(formatMediaTime(position), track.left, dp(164f), secondaryPaint)
        val total = formatMediaTime(duration)
        canvas.drawText(total, track.right - secondaryPaint.measureText(total), dp(164f), secondaryPaint)

        drawControl(canvas, prevMediaRect, "◀", MediaBridge.canSkipPrev)
        drawPlaybackControl(canvas,
            if (MediaBridge.isPlaying) MediaBridge.canPause else MediaBridge.canPlay)
        drawControl(canvas, nextMediaRect, "▶", MediaBridge.canSkipNext)
    }


    private fun drawLiveActivityStageAccent(
        canvas: Canvas,
        stage: LiveActivityStage,
        centerX: Float,
        centerY: Float
    ) {
        val bounds = RectF(
            centerX - dp(19f), centerY - dp(19f),
            centerX + dp(19f), centerY + dp(19f)
        )
        accentPaint.color = Color.WHITE
        accentPaint.style = Paint.Style.STROKE
        accentPaint.strokeWidth = dp(1.5f)
        when (stage) {
            LiveActivityStage.NAVIGATION_TURN -> {
                accentPaint.alpha = 210
                canvas.drawArc(bounds, -110f + phase * 28f, 105f, false, accentPaint)
            }
            LiveActivityStage.NAVIGATING -> {
                accentPaint.alpha = 145
                canvas.drawArc(bounds, -90f, 245f, false, accentPaint)
            }
            LiveActivityStage.DELIVERY_PREPARING,
            LiveActivityStage.RIDE_WAITING -> {
                val pulse = 0.5f + 0.5f * sin(phase.toDouble()).toFloat()
                accentPaint.alpha = (75f + pulse * 100f).toInt()
                canvas.drawCircle(centerX, centerY, dp(17f + pulse * 1.5f), accentPaint)
            }
            LiveActivityStage.DELIVERY_PICKUP,
            LiveActivityStage.DELIVERY_IN_TRANSIT,
            LiveActivityStage.RIDE_ASSIGNED,
            LiveActivityStage.RIDE_IN_TRIP -> {
                accentPaint.alpha = 190
                canvas.drawArc(bounds, phase * 34f, 135f, false, accentPaint)
                accentPaint.style = Paint.Style.FILL
                val angle = Math.toRadians((phase * 34f - 90f).toDouble())
                val dotX = centerX + dp(19f) * kotlin.math.cos(angle).toFloat()
                val dotY = centerY + dp(19f) * kotlin.math.sin(angle).toFloat()
                canvas.drawCircle(dotX, dotY, dp(2f), accentPaint)
            }
            LiveActivityStage.RIDE_DRIVER_ARRIVED -> {
                val pulse = 0.5f + 0.5f * sin(phase.toDouble()).toFloat()
                accentPaint.alpha = 180
                canvas.drawCircle(centerX, centerY, dp(16f + pulse), accentPaint)
                canvas.drawCircle(centerX, centerY, dp(19f), accentPaint)
            }
            LiveActivityStage.DELIVERY_COMPLETED,
            LiveActivityStage.DELIVERY_CANCELLED,
            LiveActivityStage.RIDE_COMPLETED,
            LiveActivityStage.RIDE_CANCELLED,
            LiveActivityStage.NAVIGATION_ARRIVED -> {
                accentPaint.alpha = 220
                canvas.drawCircle(centerX, centerY, dp(18f), accentPaint)
            }
            LiveActivityStage.UNKNOWN -> Unit
        }
        if (liveActivityStageProgress < 1f && stage != LiveActivityStage.UNKNOWN) {
            accentPaint.style = Paint.Style.STROKE
            accentPaint.strokeWidth = dp(2f)
            accentPaint.alpha = (150f * (1f - liveActivityStageProgress)).toInt().coerceIn(0, 150)
            val radius = dp(20f + 5f * liveActivityStageProgress)
            canvas.drawCircle(centerX, centerY, radius, accentPaint)
        }
        accentPaint.style = Paint.Style.FILL
        accentPaint.alpha = 255
    }

    private fun drawActivityGlyph(
        canvas: Canvas,
        drawable: android.graphics.drawable.Drawable?,
        centerX: Float,
        centerY: Float,
        sizeDp: Float,
        rotation: Float = 0f
    ) {
        if (drawable == null) return
        val halfSize = dp(sizeDp) / 2f
        val save = canvas.save()
        canvas.rotate(rotation, centerX, centerY)
        drawable.setBounds(
            (centerX - halfSize).toInt(),
            (centerY - halfSize).toInt(),
            (centerX + halfSize).toInt(),
            (centerY + halfSize).toInt()
        )
        drawable.draw(canvas)
        canvas.restoreToCount(save)
    }

    private fun liveActivityKey(activity: LiveActivityStore.Snapshot): String =
        "${activity.packageName}|${activity.category}"

    /**
     * Keep the selected page tied to a live queue key, not to a stale list index.
     * Queue updates arrive through LiveActivityStore's listener; doing this here
     * avoids starting animations from onDraw and preserves a still-valid selection
     * when priorities reorder the queue.
     */
    private fun syncLiveActivitySelection() {
        val activities = LiveActivityStore.snapshots()
        val keys = activities.map(::liveActivityKey)
        val resolvedKey = LiveActivitySelectionPolicy.resolve(selectedLiveActivityKey, keys)
        val current = resolvedKey?.let { key -> activities.firstOrNull { liveActivityKey(it) == key } }
        val shouldAnimate = LiveActivityPanelTransitionPolicy.shouldAnimate(
            IslandActivityScheduler.primaryActivity()
        )

        if (!shouldAnimate) {
            cancelLiveActivityStageTransition()
            // Keep the queue and selected key current while notifications, calls,
            // timers or media own the primary panel, but do not animate invisible UI.
            liveActivityPageAnimator?.cancel()
            liveActivityPageAnimator = null
            liveActivityContentAnimator?.cancel()
            liveActivityContentAnimator = null
            selectedLiveActivityKey = resolvedKey
            observedSelectedLiveActivity = current
            outgoingLiveActivityHeadline = null
            outgoingLiveActivityDetail = null
            liveActivityContentProgress = 1f
            liveActivityTransitionProgress = 1f
            liveActivityTransitionOffset = 0f
            return
        }

        if (resolvedKey == selectedLiveActivityKey) {
            syncLiveActivityContent(current)
            return
        }

        if (resolvedKey == null) {
            liveActivityPageAnimator?.cancel()
            liveActivityPageAnimator = null
            liveActivityContentAnimator?.cancel()
            liveActivityContentAnimator = null
            selectedLiveActivityKey = null
            observedSelectedLiveActivity = null
            outgoingLiveActivityHeadline = null
            outgoingLiveActivityDetail = null
            liveActivityContentProgress = 1f
            liveActivityTransitionProgress = 1f
            liveActivityTransitionOffset = 0f
            invalidate()
            return
        }

        val replacement = current ?: return
        if (selectedLiveActivityKey == null) {
            selectedLiveActivityKey = resolvedKey
            observedSelectedLiveActivity = replacement
            liveActivityPageAnimator?.cancel()
            liveActivityPageAnimator = null
            liveActivityTransitionProgress = 1f
            liveActivityTransitionOffset = 0f
            invalidate()
        } else {
            // The selected activity disappeared. Move to the highest-priority
            // remaining activity using the same short page-transition animation.
            animateLiveActivitySelection(replacement, 1)
        }
    }

    private fun cancelLiveActivityStageTransition() {
        liveActivityStageAnimator?.cancel()
        liveActivityStageAnimator = null
        liveActivityStageProgress = 1f
    }

    private fun syncLiveActivityContent(current: LiveActivityStore.Snapshot?) {
        if (current == null) return
        val previous = observedSelectedLiveActivity
        observedSelectedLiveActivity = current
        val previousStage = previous?.let {
            LiveActivityStagePolicy.classify(it.category, it.headline, it.detail, it.status)
        } ?: LiveActivityStage.UNKNOWN
        val currentStage = LiveActivityStagePolicy.classify(
            current.category, current.headline, current.detail, current.status
        )
        val sameActivity = previous?.let(::liveActivityKey) == liveActivityKey(current)
        if (LiveActivityStageTransitionPolicy.shouldAnimateForActivity(
                previous?.let(::liveActivityKey), liveActivityKey(current),
                IslandActivityScheduler.primaryActivity() == IslandActivityScheduler.Activity.LIVE_ACTIVITY,
                previousStage, currentStage
            )) {
            liveActivityStageAnimator?.cancel()
            liveActivityStageProgress = 0f
            liveActivityStageAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
                duration = 260L
                interpolator = DecelerateInterpolator()
                addUpdateListener { animator ->
                    if (liveActivityStageAnimator === this@apply) {
                        liveActivityStageProgress = animator.animatedValue as Float
                        invalidate()
                    }
                }
                addListener(object : android.animation.AnimatorListenerAdapter() {
                    override fun onAnimationEnd(animation: android.animation.Animator) {
                        if (liveActivityStageAnimator === this@apply) {
                            liveActivityStageAnimator = null
                            liveActivityStageProgress = 1f
                            invalidate()
                        }
                    }

                    override fun onAnimationCancel(animation: android.animation.Animator) {
                        if (liveActivityStageAnimator === this@apply) {
                            liveActivityStageAnimator = null
                        }
                    }
                })
                start()
            }
        } else if (!sameActivity || currentStage == LiveActivityStage.UNKNOWN) {
            cancelLiveActivityStageTransition()
        }
        if (!LiveActivityContentTransitionPolicy.shouldAnimate(previous, current)) return

        liveActivityContentAnimator?.cancel()
        outgoingLiveActivityHeadline = previous?.headline
        outgoingLiveActivityDetail = previous?.detail
        liveActivityContentProgress = 0f
        liveActivityContentAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 180L
            interpolator = DecelerateInterpolator()
            addUpdateListener { animator ->
                if (liveActivityContentAnimator === this@apply) {
                    liveActivityContentProgress = animator.animatedValue as Float
                    invalidate()
                }
            }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: android.animation.Animator) {
                    if (liveActivityContentAnimator === this@apply) {
                        liveActivityContentAnimator = null
                        outgoingLiveActivityHeadline = null
                        outgoingLiveActivityDetail = null
                        liveActivityContentProgress = 1f
                        invalidate()
                    }
                }

                override fun onAnimationCancel(animation: android.animation.Animator) {
                    if (liveActivityContentAnimator === this@apply) {
                        liveActivityContentAnimator = null
                    }
                }
            })
            start()
        }
    }

    private fun animateLiveActivitySelection(
        activity: LiveActivityStore.Snapshot,
        direction: Int
    ) {
        val nextKey = liveActivityKey(activity)
        if (nextKey == selectedLiveActivityKey) return
        cancelLiveActivityStageTransition()
        selectedLiveActivityKey = nextKey
        observedSelectedLiveActivity = activity
        liveActivityContentAnimator?.cancel()
        liveActivityContentAnimator = null
        outgoingLiveActivityHeadline = null
        outgoingLiveActivityDetail = null
        liveActivityContentProgress = 1f
        liveActivityPageAnimator?.cancel()
        liveActivityPageAnimator = null
        val entryDirection = if (direction >= 0) 1f else -1f
        liveActivityTransitionProgress = 0f
        liveActivityTransitionOffset = dp(22f) * entryDirection
        if (!isAttachedToWindow) {
            liveActivityTransitionProgress = 1f
            liveActivityTransitionOffset = 0f
            invalidate()
            return
        }
        liveActivityPageAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 210L
            interpolator = android.view.animation.PathInterpolator(0.2f, 0f, 0f, 1f)
            addUpdateListener { animator ->
                if (liveActivityPageAnimator === this@apply) {
                    liveActivityTransitionProgress = animator.animatedValue as Float
                    liveActivityTransitionOffset =
                        dp(22f) * entryDirection * (1f - liveActivityTransitionProgress)
                    invalidate()
                }
            }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: android.animation.Animator) {
                    if (liveActivityPageAnimator === this@apply) {
                        liveActivityTransitionProgress = 1f
                        liveActivityTransitionOffset = 0f
                        liveActivityPageAnimator = null
                        invalidate()
                    }
                }

                override fun onAnimationCancel(animation: android.animation.Animator) {
                    if (liveActivityPageAnimator === this@apply) {
                        liveActivityPageAnimator = null
                    }
                }
            })
            start()
        }
    }

    private fun drawExpandedLiveActivity(canvas: Canvas) {
        val activities = LiveActivityStore.snapshots()
        if (activities.isEmpty()) return
        val selectedIndex = activities.indexOfFirst {
            liveActivityKey(it) == selectedLiveActivityKey
        }.takeIf { it >= 0 } ?: 0
        val activity = activities[selectedIndex]
        controlPaint.color = Color.rgb(12, 13, 16)
        controlPaint.alpha = 255
        val panel = RectF(dp(12f), dp(10f), width - dp(12f), height - dp(10f))
        canvas.drawRoundRect(panel, dp(22f), dp(22f), controlPaint)
        val contentSave = canvas.saveLayerAlpha(
            panel,
            (180f + 75f * liveActivityTransitionProgress).toInt().coerceIn(0, 255)
        )
        canvas.translate(liveActivityTransitionOffset, 0f)

        // Stage classification uses only the activity text already observed locally.
        // Unknown and completed states intentionally stay visually quiet.
        val stage = LiveActivityStagePolicy.classify(
            activity.category, activity.headline, activity.detail, activity.status
        )
        val centerX = dp(31f)
        val centerY = dp(43f)
        when {
            activity.category.contains("导航") -> {
                val direction = when {
                    activity.headline.contains("左转") || activity.headline.contains("靠左") -> -90f
                    activity.headline.contains("右转") || activity.headline.contains("靠右") -> 90f
                    activity.headline.contains("掉头") -> 180f
                    else -> 0f
                }
                val pulse = 0.5f + 0.5f * sin(phase.toDouble()).toFloat()
                accentPaint.color = Color.WHITE
                accentPaint.style = Paint.Style.STROKE
                accentPaint.strokeWidth = dp(1.3f)
                accentPaint.alpha = (55 + pulse * 105).toInt().coerceIn(0, 160)
                canvas.drawCircle(centerX, centerY, dp(15f + pulse * 2.5f), accentPaint)
                accentPaint.style = Paint.Style.FILL
                accentPaint.alpha = 255
                drawActivityGlyph(canvas, navigationActivityGlyph, centerX, centerY, 24f, direction)
            }
            activity.category.contains("外卖") -> {
                val pulse = 0.55f + 0.45f * sin(phase.toDouble()).toFloat()
                accentPaint.color = Color.WHITE
                accentPaint.style = Paint.Style.STROKE
                accentPaint.strokeWidth = dp(1.4f)
                accentPaint.alpha = (90 + pulse * 100).toInt().coerceIn(0, 190)
                canvas.drawCircle(centerX, centerY, dp(15f + pulse * 2f), accentPaint)
                accentPaint.style = Paint.Style.FILL
                accentPaint.alpha = 255
                drawActivityGlyph(canvas, deliveryActivityGlyph, centerX, centerY, 23f)
            }
            activity.category.contains("打车") -> {
                val pulse = 0.5f + 0.5f * sin(phase.toDouble()).toFloat()
                accentPaint.color = Color.WHITE
                accentPaint.style = Paint.Style.STROKE
                accentPaint.strokeWidth = dp(1.2f)
                accentPaint.alpha = (70 + pulse * 90).toInt().coerceIn(0, 160)
                canvas.drawCircle(centerX, centerY, dp(15f + pulse), accentPaint)
                accentPaint.style = Paint.Style.FILL
                accentPaint.alpha = 255
                drawActivityGlyph(canvas, rideActivityGlyph, centerX, centerY, 24f)
            }
            else -> {
                accentPaint.color = Color.WHITE
                for (i in 0..3) {
                    val bar = dp(4f + 9f * (0.5f + 0.5f * sin(phase + i * 0.85f)))
                    canvas.drawRoundRect(
                        centerX - dp(9f) + dp(i * 6f), centerY - bar / 2f,
                        centerX - dp(6f) + dp(i * 6f), centerY + bar / 2f,
                        dp(2f), dp(2f), accentPaint
                    )
                }
            }
        }
        drawLiveActivityStageAccent(canvas, stage, centerX, centerY)

        textPaint.color = Color.rgb(190, 195, 205)
        textPaint.textSize = dp(9f)
        canvas.drawText(fitText(activity.category, width - dp(104f), textPaint), dp(58f), dp(40f), textPaint)
        textPaint.textAlign = Paint.Align.RIGHT
        textPaint.textSize = dp(9f)
        canvas.drawText("${selectedIndex + 1}/${activities.size}", width - dp(20f), dp(40f), textPaint)
        textPaint.textAlign = Paint.Align.LEFT

        textPaint.color = Color.WHITE
        textPaint.textSize = dp(15f)
        val contentProgress = liveActivityContentProgress.coerceIn(0f, 1f)
        val headline = fitText(activity.headline, width - dp(36f), textPaint)
        val outgoingHeadline = outgoingLiveActivityHeadline
        if (outgoingHeadline != null && contentProgress < 1f) {
            val alpha = textPaint.alpha
            textPaint.alpha = (255f * (1f - contentProgress)).toInt()
            canvas.drawText(
                fitText(outgoingHeadline, width - dp(36f), textPaint),
                dp(18f), dp(76f) - dp(4f * contentProgress), textPaint
            )
            textPaint.alpha = (255f * contentProgress).toInt()
            canvas.drawText(headline, dp(18f), dp(76f) + dp(4f * (1f - contentProgress)), textPaint)
            textPaint.alpha = alpha
        } else {
            canvas.drawText(headline, dp(18f), dp(76f), textPaint)
        }

        secondaryPaint.textSize = dp(10.5f)
        val detail = fitText(activity.detail, width - dp(36f), secondaryPaint)
        val outgoingDetail = outgoingLiveActivityDetail
        if (outgoingDetail != null && contentProgress < 1f) {
            val alpha = secondaryPaint.alpha
            secondaryPaint.alpha = (255f * (1f - contentProgress)).toInt()
            canvas.drawText(
                fitText(outgoingDetail, width - dp(36f), secondaryPaint),
                dp(18f), dp(98f) - dp(3f * contentProgress), secondaryPaint
            )
            secondaryPaint.alpha = (255f * contentProgress).toInt()
            canvas.drawText(detail, dp(18f), dp(98f) + dp(3f * (1f - contentProgress)), secondaryPaint)
            secondaryPaint.alpha = alpha
        } else {
            canvas.drawText(detail, dp(18f), dp(98f), secondaryPaint)
        }

        val status = activity.status.ifBlank { "进行中" }
        controlPaint.color = Color.rgb(48, 52, 60)
        controlPaint.alpha = 255
        val pillWidth = (secondaryPaint.measureText(status) + dp(22f)).coerceIn(dp(62f), width - dp(36f))
        val pill = RectF(dp(18f), dp(108f), dp(18f) + pillWidth, dp(126f))
        canvas.drawRoundRect(pill, dp(9f), dp(9f), controlPaint)
        secondaryPaint.color = Color.WHITE
        secondaryPaint.textSize = dp(9f)
        canvas.drawText(fitText(status, pill.width() - dp(12f), secondaryPaint), pill.left + dp(10f), dp(120f), secondaryPaint)
        secondaryPaint.color = Color.rgb(190, 195, 205)
        accentPaint.color = Color.WHITE
        accentPaint.alpha = 255

        // Keep the highest-priority activity prominent and show the next
        // queued activity in a compact second row instead of discarding it.
        val nextActivity = activities.getOrNull((selectedIndex + 1) % activities.size)
        if (activities.size > 1 && nextActivity != null) {
            val row = RectF(dp(14f), dp(138f), width - dp(14f), dp(170f))
            controlPaint.color = Color.rgb(35, 38, 45)
            controlPaint.alpha = 255
            canvas.drawRoundRect(row, dp(12f), dp(12f), controlPaint)
            textPaint.color = Color.rgb(190, 195, 205)
            textPaint.textSize = dp(9f)
            canvas.drawText(
                fitText(nextActivity.category, dp(64f), textPaint),
                dp(24f), dp(151f), textPaint
            )
            textPaint.color = Color.WHITE
            textPaint.textSize = dp(11f)
            canvas.drawText(
                fitText(nextActivity.headline, width - dp(48f), textPaint),
                dp(24f), dp(164f), textPaint
            )
        }
        canvas.restoreToCount(contentSave)
    }

    private fun drawExpanded(canvas: Canvas) {
        val primaryActivity = IslandActivityScheduler.primaryActivity()
        val callDominant = primaryActivity == IslandActivityScheduler.Activity.CALL
        val mediaActive = IslandTouchRoutingPolicy.usesMediaShowcase(primaryActivity)
        if (mediaActive) {
            drawExpandedMediaShowcase(canvas)
            return
        }
        if (primaryActivity == IslandActivityScheduler.Activity.LIVE_ACTIVITY) {
            drawExpandedLiveActivity(canvas)
            return
        }
        val mediaTitle = if (callDominant) CallStateStore.displayLabel() else if (mediaActive && MediaBridge.title.isNotBlank()) truncate(MediaBridge.title, 22) else "未在播放"
        val artist = if (callDominant) {
            if (CallStateStore.state == CallStateStore.State.RINGING) "系统来电状态" else "系统通话状态"
        } else if (mediaActive && MediaBridge.artist.isNotBlank()) {
            truncate(MediaBridge.artist, 25)
        } else if (mediaActive) {
            if (MediaBridge.isPlaying) "正在播放" else "已暂停"
        } else {
            "点击胶囊可收起"
        }

        // Calls own the primary row; media controls are suppressed until the call ends.
        if (callDominant) {
            controlPaint.alpha = 100
            canvas.drawRoundRect(albumArtRect, dp(7f), dp(7f), controlPaint)
            textPaint.textSize = dp(16f)
            val callGlyph = if (CallStateStore.state == CallStateStore.State.RINGING) "☎" else "●"
            canvas.drawText(callGlyph, albumArtRect.centerX() - textPaint.measureText(callGlyph) / 2f,
                albumArtRect.centerY() - (textPaint.ascent() + textPaint.descent()) / 2f, textPaint)
        } else {
            drawAlbumArtTransition(canvas)
        }
        textPaint.textSize = dp(11.5f)
        val mediaTextWidth = (prevMediaRect.left - dp(60f)).coerceAtLeast(dp(20f))
        val titleBaseline = dp(20f)
        // Split the metadata around the physical center-camera safe zone.
        // Clipping alone used to truncate text at the camera instead of
        // continuing it on the right-hand side.
        val textProgress = albumArtTransitionProgress.coerceIn(0f, 1f)
        val textEndX = width - dp(14f)
        val oldTitle = previousMediaTitle
        if (!callDominant && oldTitle != null && textProgress < 1f) {
            drawCameraSafeText(canvas, truncate(oldTitle, 22), dp(50f), textEndX,
                titleBaseline, textPaint, (255f * (1f - textProgress)).toInt())
            drawCameraSafeText(canvas, mediaTitle, dp(50f), textEndX,
                titleBaseline, textPaint, (255f * textProgress).toInt())
        } else {
            drawCameraSafeText(canvas, mediaTitle, dp(50f), textEndX, titleBaseline, textPaint)
        }
        secondaryPaint.textSize = dp(9.5f)
        val secondaryMediaText = if (isSeekingMedia && MediaBridge.durationMs > 0L) {
            "${formatMediaTime(seekPreviewPositionMs)} / ${formatMediaTime(MediaBridge.durationMs)}"
        } else {
            artist
        }
        val oldArtist = previousMediaArtist
        if (!callDominant && !isSeekingMedia && oldArtist != null && textProgress < 1f) {
            drawCameraSafeText(canvas, truncate(oldArtist, 25), dp(50f), textEndX,
                dp(32f), secondaryPaint, (255f * (1f - textProgress)).toInt())
            drawCameraSafeText(canvas, secondaryMediaText, dp(50f), textEndX,
                dp(32f), secondaryPaint, (255f * textProgress).toInt())
        } else {
            drawCameraSafeText(canvas, secondaryMediaText, dp(50f), textEndX,
                dp(32f), secondaryPaint)
        }

        // Media controls are rendered only by drawExpandedMediaShowcase().
        // Secondary media sessions must not leave active controls in timer,
        // OTP, call, or notification panels.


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
            controlPaint.alpha = 62
            canvas.drawRoundRect(otpRect, dp(12f), dp(12f), controlPaint)
            textPaint.textSize = dp(12f)
            canvas.drawText(notice.otpCode, otpRect.left + dp(10f),
                otpRect.centerY() - (textPaint.ascent() + textPaint.descent()) / 2f, textPaint)
            secondaryPaint.textSize = dp(9f)
            canvas.drawText("复制", otpRect.right - dp(31f),
                otpRect.centerY() - (secondaryPaint.ascent() + secondaryPaint.descent()) / 2f, secondaryPaint)
        } else {
            val detailProgress = if (notice != null && TimerStore.state == TimerStore.State.IDLE) noticeDetailProgress.coerceIn(0f, 1f) else 0f
            val groupPosition = queue.groupPosition to queue.groupSize
            val groups = NotificationStore.appGroups()
            val selectedGroup = NotificationStore.selectedGroup()
            val groupLabel = if (selectedGroup == null) {
                "全部应用 · ${NotificationStore.unreadCount()}条未读 · ${groups.size}组"
            } else {
                val group = groups.firstOrNull { it.packageName == selectedGroup }
                "${group?.appName ?: "应用"} · 未读${group?.unreadCount ?: 0}/${group?.count ?: 0} · 点按切换"
            }
            val noticeLabel = if (notice == null) {
                battery?.detailLabel()
                    ?: if (NotificationStore.isPermissionGranted) "暂无通知" else "请开启通知读取权限"
            } else {
                "${truncate(groupLabel, 28)}"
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

            if (groupPickerOpen && !MediaBridge.hasActiveSession && !IslandActivityScheduler.isCallDominant()) {
                drawNotificationGroupPicker(canvas, groups, selectedGroup)
            } else {
                // Render a true two-card page from the queue. Page swipes advance by two.
                val pageSnapshot = if (detailProgress <= 0f && !MediaBridge.hasActiveSession) NotificationStore.pageSnapshot() else null
                val firstPageNotice = pageSnapshot?.first
                val secondPageNotice = pageSnapshot?.second
                if (firstPageNotice != null && height >= dp(112f)) {
                    drawNotificationMiniCard(canvas, currentNoticeCardRect, firstPageNotice, pageSnapshot.selectedIndex == pageSnapshot.pageIndex * 2)
                    if (secondPageNotice != null) {
                        drawNotificationMiniCard(canvas, nextNoticeCardRect, secondPageNotice, pageSnapshot.selectedIndex == pageSnapshot.pageIndex * 2 + 1)
                    }
                }
            }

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
        val actions = if (NotificationStore.hasUndo() || TimerStore.state != TimerStore.State.IDLE) emptyList() else notice?.actions.orEmpty()
        if (actions.isNotEmpty()) {
            drawAction(canvas, firstActionRect, actions.getOrNull(0)?.label)
            drawAction(canvas, secondActionRect, actions.getOrNull(1)?.label)
        } else if (count > 1 && !NotificationStore.hasUndo() && TimerStore.state == TimerStore.State.IDLE) {
            drawControl(canvas, prevNoticeRect, "‹", true)
            drawControl(canvas, nextNoticeRect, "›", true)
            textPaint.textSize = dp(8f)
            textPaint.color = Color.LTGRAY
            val pageState = NotificationStore.pageSnapshot()
            val page = "${pageState.pageIndex + 1}/${pageState.pageCount}"
            canvas.drawText(page, prevNoticeRect.left - dp(22f), dp(63f), textPaint)
            textPaint.color = Color.WHITE
        }
        canvas.restoreToCount(noticeCanvasSave)
    }

    private fun drawNotificationGroupPicker(
        canvas: Canvas,
        groups: List<NoticeAppGroup>,
        selectedGroup: String?
    ) {
        val pageCount = (groups.size + 3) / 4
        groupPickerPage = groupPickerPage.coerceIn(0, pageCount.coerceAtLeast(1) - 1)
        val start = groupPickerPage * 4
        val visibleGroups = groups.drop(start).take(4)
        groupPickerPackages = listOf<String?>(null) + visibleGroups.map { it.packageName }
        val labels = listOf("全部应用 · ${NotificationStore.unreadCount()}条未读") +
            visibleGroups.map { group ->
                "${group.appName} · 未读${group.unreadCount}/${group.count}"
            }
        groupPickerRowRects.forEachIndexed { index, rect ->
            val packageName = groupPickerPackages.getOrNull(index)
            if (index >= labels.size) {
                rect.setEmpty()
            } else {
                val selected = packageName == selectedGroup
                controlPaint.alpha = if (selected) 108 else 48
                canvas.drawRoundRect(rect, dp(8f), dp(8f), controlPaint)
                controlPaint.alpha = 255
                secondaryPaint.textSize = dp(10f)
                secondaryPaint.color = if (selected) Color.WHITE else Color.LTGRAY
                canvas.drawText(
                    fitText(labels[index], rect.width() - dp(18f), secondaryPaint),
                    rect.left + dp(9f),
                    rect.centerY() - (secondaryPaint.ascent() + secondaryPaint.descent()) / 2f,
                    secondaryPaint
                )
                secondaryPaint.color = Color.LTGRAY
            }
        }
        secondaryPaint.textSize = dp(8f)
        val pageLabel = if (pageCount > 1) "${groupPickerPage + 1}/$pageCount · 上下滑动切换" else "选择应用分组"
        canvas.drawText(pageLabel, width / 2f - secondaryPaint.measureText(pageLabel) / 2f, dp(211f), secondaryPaint)
    }

    private fun drawNotificationMiniCard(canvas: Canvas, rect: RectF, item: NoticeItem, selected: Boolean) {
        controlPaint.alpha = if (selected) 88 else 48
        canvas.drawRoundRect(rect, dp(10f), dp(10f), controlPaint)
        controlPaint.alpha = 255
        val iconRect = RectF(rect.left + dp(7f), rect.centerY() - dp(8f),
            rect.left + dp(23f), rect.centerY() + dp(8f))
        val icon = item.appIcon
        if (icon != null && !icon.isRecycled) {
            canvas.drawBitmap(icon, null, iconRect, albumArtPaint)
        } else {
            controlPaint.alpha = 88
            canvas.drawRoundRect(iconRect, dp(4f), dp(4f), controlPaint)
            controlPaint.alpha = 255
            textPaint.textSize = dp(8f)
            val initial = item.appName.take(1).ifBlank { "·" }
            canvas.drawText(initial, iconRect.centerX() - textPaint.measureText(initial) / 2f,
                iconRect.centerY() - (textPaint.ascent() + textPaint.descent()) / 2f, textPaint)
        }
        secondaryPaint.textSize = dp(8f)
        textPaint.textSize = dp(8.5f)
        val textLeft = rect.left + dp(28f)
        val textWidth = (rect.right - textLeft - dp(5f)).coerceAtLeast(dp(20f))
        canvas.drawText(fitText(item.appName, textWidth, secondaryPaint), textLeft, rect.top + dp(15f), secondaryPaint)
        val title = item.title.ifBlank { item.text }
        canvas.drawText(fitText(title, textWidth, textPaint), textLeft, rect.top + dp(30f), textPaint)
    }

    /** Subtle physical press feedback without changing the capsule's matte-black finish. */
    private fun animateCapsulePress(pressed: Boolean) {
        capsulePressAnimator?.cancel()
        val target = if (pressed) 0.965f else 1f
        capsulePressAnimator = ValueAnimator.ofFloat(capsulePressScale, target).apply {
            duration = if (pressed) 105L else 230L
            interpolator = if (pressed) DecelerateInterpolator() else OvershootInterpolator(1.35f)
            addUpdateListener { animator ->
                capsulePressScale = animator.animatedValue as Float
                invalidate()
            }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: android.animation.Animator) {
                    if (capsulePressAnimator === this@apply) {
                        capsulePressScale = target
                        capsulePressAnimator = null
                        invalidate()
                    }
                }
                override fun onAnimationCancel(animation: android.animation.Animator) {
                    if (capsulePressAnimator === this@apply) capsulePressAnimator = null
                }
            })
            start()
        }
    }

    /** Expand the island for a notification from a user-selected app. */
    fun expandForSelectedNotification() {
        if (!expanded) setExpandedState(true)
    }

    /** Collapse the expanded popup when accessibility reports a tap in another app. */
    fun collapseForOutsideTap() {
        if (expanded) setExpandedState(false)
    }

    private fun setExpandedState(targetExpanded: Boolean) {
        if (expanded == targetExpanded && expansionAnimator?.isRunning != true) return
        expanded = targetExpanded
        scheduleAnimationLoop()

        // Retarget from the current frame so rapid taps never snap the island
        // back to the beginning of its morph.
        expansionAnimator?.cancel()
        val target = if (targetExpanded) 1f else 0f
        val distance = abs(target - expansionProgress).coerceIn(0f, 1f)
        val speedPercent = context.getSharedPreferences(GlassTheme.PREFS_NAME, Context.MODE_PRIVATE)
            .getInt("animation_speed_percent", 100).coerceIn(60, 160)
        val animationDuration = ((190L + (210L * distance).toLong()) * 100L / speedPercent)
            .coerceIn(140L, 520L)

        expansionAnimator = ValueAnimator.ofFloat(expansionProgress, target).apply {
            duration = animationDuration
            // Smooth ease-in/out keeps width, height and corner radius on one
            // continuous morph curve instead of a sharp initial jump.
            interpolator = android.view.animation.PathInterpolator(
                0.2f, 0f, 0f, 1f
            )
            addUpdateListener { animator ->
                expansionProgress = (animator.animatedValue as Float).coerceIn(0f, 1f)
                requestLayout()
                invalidate()
            }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: android.animation.Animator) {
                    if (expansionAnimator === this@apply) {
                        expansionProgress = target
                        expansionAnimator = null
                        requestLayout()
                        invalidate()
                    }
                }

                override fun onAnimationCancel(animation: android.animation.Animator) {
                    if (expansionAnimator === this@apply) {
                        expansionAnimator = null
                    }
                }
            })
            start()
        }
    }

    /** Animate a newly posted notification into the island without requiring manual paging. */
    private fun animateNotificationArrival(previous: NoticeItem?, incoming: NoticeItem) {
        val oldAnimator = noticeTransitionAnimator
        noticeTransitionAnimator = null
        oldAnimator?.cancel()
        outgoingNotice = previous
        transitionIncomingKey = incoming.key
        noticeTransitionProgress = 0f
        noticeTransitionX = dp(18f)
        val notificationSpeed = context.getSharedPreferences(GlassTheme.PREFS_NAME, Context.MODE_PRIVATE)
            .getInt("notification_animation_speed_percent", 100).coerceIn(60, 160)
        val notificationDuration = (260L * 100L / notificationSpeed).coerceIn(160L, 430L)
        noticeTransitionAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = notificationDuration
            interpolator = DecelerateInterpolator()
            addUpdateListener { animator ->
                if (noticeTransitionAnimator === this@apply) {
                    noticeTransitionProgress = animator.animatedValue as Float
                    noticeTransitionX = dp(18f) * (1f - noticeTransitionProgress)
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
                    if (noticeTransitionAnimator === this@apply) noticeTransitionAnimator = null
                }
            })
            start()
        }
    }

    private fun animateNoticeCardSelection(second: Boolean) {
        val (outgoing, incoming) = NotificationStore.selectPageItem(second)
        if (outgoing == null || incoming == null) { invalidate(); return }
        if (IslandTouchRoutingPolicy.shouldOpenSelectedNoticeDetail(
                outgoing.key, incoming.key, TimerStore.state, incoming.otpCode
            )) {
            openCurrentNoticeDetail()
            return
        }
        if (outgoing.key == incoming.key) { invalidate(); return }
        animateNoticeTransition(outgoing, incoming, if (second) 1f else -1f)
    }

    private fun openCurrentNoticeDetail() {
        val currentNotice = NotificationStore.getCurrent()
        if (currentNotice == null || currentNotice.otpCode != null ||
            TimerStore.state != TimerStore.State.IDLE) return
        if (noticeDetailExpanded) {
            exitNoticeDetail()
        } else {
            noticeDetailExpanded = true
            NotificationStore.markRead(currentNotice.key)
            noticeDetailKey = currentNotice.key
            noticeDetailOffset = 0
            animateNoticeDetail(1f)
        }
        performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
    }

    private fun animateNoticeChange(forward: Boolean) {
        val (outgoing, incoming) = NotificationStore.movePage(forward)
        exitNoticeDetail()
        if (outgoing == null || incoming == null || outgoing.key == incoming.key) { invalidate(); return }
        animateNoticeTransition(outgoing, incoming, if (forward) 1f else -1f)
    }

    private fun animateNoticeTransition(outgoing: NoticeItem, incoming: NoticeItem, direction: Float) {
        val previousAnimator = noticeTransitionAnimator
        noticeTransitionAnimator = null
        previousAnimator?.cancel()
        this.outgoingNotice = outgoing
        transitionIncomingKey = incoming.key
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
                        this@IslandView.outgoingNotice = null
                        transitionIncomingKey = null
                        noticeTransitionProgress = 1f
                        noticeTransitionX = 0f
                        invalidate()
                    }
                }
                override fun onAnimationCancel(animation: android.animation.Animator) {
                    if (noticeTransitionAnimator === this@apply) noticeTransitionAnimator = null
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

    private fun drawPlaybackControl(canvas: Canvas, enabled: Boolean) {
        // Reuse the normal hit-target background/pressed treatment, then animate
        // only the glyph. The control remains in its existing lower safe area.
        drawControl(canvas, playMediaRect, "", enabled)
        val progress = playbackTransitionProgress.coerceIn(0f, 1f)
        val currentGlyph = if (MediaBridge.isPlaying) "Ⅱ" else "▶"
        val oldGlyph = outgoingPlaybackGlyph
        val centerY = playMediaRect.centerY()
        textPaint.textSize = dp(if (pressedTarget == TouchTarget.MEDIA_PLAY) 13f else 12f)
        textPaint.textAlign = Paint.Align.CENTER
        if (oldGlyph != null && progress < 1f) {
            textPaint.alpha = (255f * (1f - progress)).toInt().coerceIn(0, 255)
            canvas.drawText(oldGlyph, playMediaRect.centerX(), centerY -
                (textPaint.ascent() + textPaint.descent()) / 2f - dp(3f) * progress, textPaint)
            textPaint.alpha = (255f * progress).toInt().coerceIn(0, 255)
            canvas.drawText(currentGlyph, playMediaRect.centerX(), centerY -
                (textPaint.ascent() + textPaint.descent()) / 2f + dp(3f) * (1f - progress), textPaint)
        } else {
            textPaint.alpha = if (enabled) 255 else 150
            canvas.drawText(currentGlyph, playMediaRect.centerX(), centerY -
                (textPaint.ascent() + textPaint.descent()) / 2f, textPaint)
        }
        textPaint.alpha = 255
        textPaint.textAlign = Paint.Align.LEFT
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
        val primaryActivity = IslandActivityScheduler.primaryActivity()

        // Dedicated panels own their full hit surface. Without this guard,
        // notification rectangles can overlap the live-activity headline/status,
        // and stale media rectangles can steal swipes from the activity pager.
        if (primaryActivity == IslandActivityScheduler.Activity.LIVE_ACTIVITY) {
            return if (capsuleRect.contains(x, y)) TouchTarget.CAPSULE else TouchTarget.NONE
        }
        if (IslandTouchRoutingPolicy.usesMediaShowcase(primaryActivity)) {
            return when {
                prevMediaRect.contains(x, y) -> TouchTarget.MEDIA_PREV
                playMediaRect.contains(x, y) -> TouchTarget.MEDIA_PLAY
                nextMediaRect.contains(x, y) -> TouchTarget.MEDIA_NEXT
                mediaProgressHitRect.contains(x, y) && MediaBridge.canSeek &&
                    MediaBridge.durationMs > 0L -> TouchTarget.MEDIA_SEEK
                capsuleRect.contains(x, y) -> TouchTarget.CAPSULE
                else -> TouchTarget.NONE
            }
        }
        return when {
            TimerStore.state != TimerStore.State.IDLE && timerResetRect.contains(x, y) -> TouchTarget.TIMER_RESET
            TimerStore.state != TimerStore.State.IDLE && timerToggleRect.contains(x, y) -> TouchTarget.TIMER_TOGGLE
            otpRect.contains(x, y) && IslandTouchRoutingPolicy.showsOtpPanel(
                TimerStore.state, NotificationStore.getCurrent()?.otpCode
            ) -> TouchTarget.OTP_COPY
            undoRect.contains(x, y) && NotificationStore.hasUndo() &&
                IslandTouchRoutingPolicy.allowsNoticeActions(TimerStore.state) -> TouchTarget.UNDO_DISMISS
            groupPickerOpen &&
                IslandTouchRoutingPolicy.ownsNotificationGroupPicker(primaryActivity) &&
                groupPickerRowRects.any { it.contains(x, y) } -> TouchTarget.GROUP_PICKER_ROW
            appLaunchRect.contains(x, y) && !NotificationStore.getCurrent()?.packageName.isNullOrBlank() &&
                IslandTouchRoutingPolicy.allowsNotificationPreview(TimerStore.state, NotificationStore.getCurrent()?.otpCode) -> TouchTarget.OPEN_NOTICE_APP
            groupFilterRect.contains(x, y) && NotificationStore.appGroups().isNotEmpty() &&
                IslandTouchRoutingPolicy.allowsNotificationPreview(TimerStore.state, NotificationStore.getCurrent()?.otpCode) -> TouchTarget.GROUP_FILTER
            currentNoticeCardRect.contains(x, y) && NotificationStore.getCount() > 0 &&
                !MediaBridge.hasActiveSession && !noticeDetailExpanded &&
                IslandTouchRoutingPolicy.allowsNotificationPreview(TimerStore.state, NotificationStore.getCurrent()?.otpCode) -> TouchTarget.CURRENT_NOTICE_CARD
            nextNoticeCardRect.contains(x, y) && NotificationStore.pageSnapshot().second != null &&
                !MediaBridge.hasActiveSession && !noticeDetailExpanded &&
                IslandTouchRoutingPolicy.allowsNotificationPreview(TimerStore.state, NotificationStore.getCurrent()?.otpCode) -> TouchTarget.NEXT_NOTICE_CARD
            noticeDetailRect.contains(x, y) && NotificationStore.getCurrent() != null &&
                IslandTouchRoutingPolicy.allowsNotificationPreview(TimerStore.state, NotificationStore.getCurrent()?.otpCode) -> TouchTarget.NOTICE_DETAIL
            prevNoticeRect.contains(x, y) && !NotificationStore.hasUndo() && NotificationStore.getCount() > 1 &&
                NotificationStore.getCurrent()?.actions.isNullOrEmpty() &&
                IslandTouchRoutingPolicy.allowsNoticeActions(TimerStore.state) -> TouchTarget.NOTICE_PREV
            nextNoticeRect.contains(x, y) && !NotificationStore.hasUndo() && NotificationStore.getCount() > 1 &&
                NotificationStore.getCurrent()?.actions.isNullOrEmpty() &&
                IslandTouchRoutingPolicy.allowsNoticeActions(TimerStore.state) -> TouchTarget.NOTICE_NEXT
            firstActionRect.contains(x, y) && !NotificationStore.hasUndo() && NotificationStore.getCurrent()?.actions?.isNotEmpty() == true &&
                IslandTouchRoutingPolicy.allowsNoticeActions(TimerStore.state) -> TouchTarget.ACTION_ONE
            secondActionRect.contains(x, y) && !NotificationStore.hasUndo() && (NotificationStore.getCurrent()?.actions?.size ?: 0) > 1 &&
                IslandTouchRoutingPolicy.allowsNoticeActions(TimerStore.state) -> TouchTarget.ACTION_TWO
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
                // FLAG_WATCH_OUTSIDE_TOUCH delivers one non-consuming event when
                // the user taps beyond this window. The underlying app still
                // receives its normal touch sequence.
                collapseForOutsideTap()
                return true
            }
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
                val bottomPosition = context.getSharedPreferences(GlassTheme.PREFS_NAME, Context.MODE_PRIVATE)
                    .getBoolean("bottom_position", false)
                notificationShadeGesture.begin(bottomPosition, downX, downY, dp(24f))
                pressedTarget = hitTest(event.x, event.y)
                clearPressedNoticeAction()
                if (pressedTarget == TouchTarget.ACTION_ONE || pressedTarget == TouchTarget.ACTION_TWO) {
                    val notice = NotificationStore.getCurrent()
                    val actionIndex = if (pressedTarget == TouchTarget.ACTION_ONE) 0 else 1
                    val action = notice?.actions?.getOrNull(actionIndex)
                    if (notice != null && action != null) {
                        pressedNoticeKey = notice.key
                        pressedNoticeTimestamp = notice.timestamp
                        pressedNoticeActionIndex = actionIndex
                        pressedNoticeActionIntent = action.pendingIntent
                    }
                }
                if (pressedTarget == TouchTarget.CAPSULE) animateCapsulePress(true)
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
                if (notificationShadeGesture.isConsuming) return true
                if (notificationShadeGesture.shouldExpand(event.x, event.y, dp(36f))) {
                    // Consume the full recognized gesture even if Android declines
                    // the global action; ACTION_UP must not trigger an island action.
                    pressedTarget = TouchTarget.NONE
                    animateCapsulePress(false)
                    AccessibilityIslandWindow.expandNotificationShade()
                    invalidate()
                    return true
                }
                if (isSeekingMedia) {
                    updateMediaSeekPreview(event.x, dispatch = true)
                    return true
                }
            }
            MotionEvent.ACTION_CANCEL -> {
                notificationShadeGesture.reset()
                animateCapsulePress(false)
                if (isSeekingMedia) {
                    // A canceled gesture must not leave an intermediate remote seek applied.
                    if (hasDispatchedMediaSeek && isSeekSessionCurrent()) {
                        MediaBridge.seekToPosition(seekStartPositionMs)
                    }
                    resetMediaSeekGesture()
                }
                pressedTarget = TouchTarget.NONE
                clearPressedNoticeAction()
                invalidate()
                return true
            }
            MotionEvent.ACTION_UP -> {
                if (notificationShadeGesture.isConsuming) {
                    notificationShadeGesture.reset()
                    pressedTarget = TouchTarget.NONE
                    clearPressedNoticeAction()
                    animateCapsulePress(false)
                    invalidate()
                    return true
                }
                notificationShadeGesture.reset()
                animateCapsulePress(false)
                if (isSeekingMedia) {
                    updateMediaSeekPreview(event.x, dispatch = false)
                    if (isSeekSessionCurrent()) {
                        MediaBridge.seekToPosition(seekPreviewPositionMs)
                        performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                    }
                    resetMediaSeekGesture()
                    clearPressedNoticeAction()
                    return true
                }
                val target = pressedTarget
                val actionKey = pressedNoticeKey
                val actionTimestamp = pressedNoticeTimestamp
                val actionIndex = pressedNoticeActionIndex
                val actionPendingIntent = pressedNoticeActionIntent
                pressedTarget = TouchTarget.NONE
                clearPressedNoticeAction()
                invalidate()
                val dx = event.x - downX
                val dy = event.y - downY

                // Live-activity paging owns horizontal swipes only while its
                // expanded panel is visible. Vertical gestures, notification
                // detail scrolling, media seeking and the group picker retain
                // their existing handlers.
                if (expanded && !groupPickerOpen && !noticeDetailExpanded &&
                    !isSeekingMedia &&
                    IslandActivityScheduler.primaryActivity() == IslandActivityScheduler.Activity.LIVE_ACTIVITY) {
                    val activities = LiveActivityStore.snapshots()
                    val horizontalCandidate = abs(dx) > dp(18f) && abs(dx) > abs(dy) * 1.25f
                    if (activities.size > 1 && horizontalCandidate) {
                        val direction = LiveActivitySwipePolicy.direction(dx, dy, dp(48f), 1.25f)
                        if (direction != 0) {
                            val currentIndex = activities.indexOfFirst {
                                liveActivityKey(it) == selectedLiveActivityKey
                            }.takeIf { it >= 0 } ?: 0
                            val nextIndex = (currentIndex + direction + activities.size) % activities.size
                            animateLiveActivitySelection(activities[nextIndex], direction)
                            performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                        }
                        return true
                    }
                }

                if (expanded && groupPickerOpen &&
                    downY in dp(76f)..dp(204f) &&
                    abs(dy) > dp(18f) && abs(dy) > abs(dx)) {
                    val pageCount = (NotificationStore.appGroups().size + 3) / 4
                    val nextPage = (groupPickerPage + if (dy < 0f) 1 else -1).coerceIn(0, pageCount.coerceAtLeast(1) - 1)
                    if (nextPage != groupPickerPage) {
                        groupPickerPage = nextPage
                        invalidate()
                        performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                    }
                    return true
                }

                // While the picker is visible, horizontal/vertical drags must
                // not fall through to notification paging, dismissal or undo.
                if (expanded && groupPickerOpen &&
                    (abs(dx) > dp(18f) || abs(dy) > dp(18f))) return true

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
                    TouchTarget.CAPSULE -> performClick()
                    TouchTarget.GROUP_FILTER -> {
                        val openingPicker = !groupPickerOpen
                        if (openingPicker) {
                            // The picker occupies the notification-card area.
                            // Close detail mode immediately so its text and hit
                            // targets cannot overlap the app-group rows.
                            noticeDetailAnimator?.cancel()
                            noticeDetailAnimator = null
                            noticePageAnimator?.cancel()
                            noticePageAnimator = null
                            noticeDetailExpanded = false
                            noticeDetailProgress = 0f
                            noticeDetailOffset = 0
                            noticeDetailKey = null
                            noticePageProgress = 1f
                        }
                        groupPickerOpen = openingPicker
                        groupPickerPage = 0
                        requestLayout()
                        invalidate()
                    }
                    TouchTarget.GROUP_PICKER_ROW -> {
                        val rowIndex = groupPickerRowRects.indexOfFirst { it.contains(event.x, event.y) }
                        val packageName = groupPickerPackages.getOrNull(rowIndex)
                        if (rowIndex >= 0 && rowIndex < groupPickerPackages.size) {
                            NotificationStore.selectGroup(packageName)
                            groupPickerOpen = false
                            groupPickerPage = 0
                            requestLayout()
                            performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                            invalidate()
                        }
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
                    TouchTarget.GROUP_FILTER -> {
                        NotificationStore.cycleGroupFilter()
                        exitNoticeDetail()
                        performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                    }
                    TouchTarget.NOTICE_DETAIL -> openCurrentNoticeDetail()
                    TouchTarget.NOTICE_PREV -> animateNoticeChange(false)
                    TouchTarget.NOTICE_NEXT -> animateNoticeChange(true)
                    TouchTarget.CURRENT_NOTICE_CARD -> animateNoticeCardSelection(false)
                    TouchTarget.NEXT_NOTICE_CARD -> animateNoticeCardSelection(true)
                    TouchTarget.ACTION_ONE -> executeNoticeAction(0, actionKey, actionTimestamp, actionIndex, actionPendingIntent)
                    TouchTarget.ACTION_TWO -> executeNoticeAction(1, actionKey, actionTimestamp, actionIndex, actionPendingIntent)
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

    /**
     * Sends a notification PendingIntent as the direct result of a capsule tap.
     * Android 14+ requires the sender to explicitly contribute BAL privileges;
     * Android 16+ offers the stricter allow-if-visible mode.
     */
    private fun sendUserInitiatedPendingIntent(
        pendingIntent: PendingIntent,
        fillInIntent: Intent? = null
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val options = ActivityOptions.makeBasic()
            when (PendingIntentBackgroundLaunchPolicy.modeForSdk(Build.VERSION.SDK_INT)) {
                PendingIntentBackgroundLaunchPolicy.SenderMode.ALLOW_IF_VISIBLE -> {
                    options.setPendingIntentBackgroundActivityStartMode(
                        ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOW_IF_VISIBLE
                    )
                }
                PendingIntentBackgroundLaunchPolicy.SenderMode.ALLOWED -> {
                    options.setPendingIntentBackgroundActivityStartMode(
                        ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED
                    )
                }
                PendingIntentBackgroundLaunchPolicy.SenderMode.LEGACY -> Unit
            }
            pendingIntent.send(context, 0, fillInIntent, null, null, null, options.toBundle())
        } else {
            pendingIntent.send(context, 0, fillInIntent)
        }
    }

    private fun openCurrentNoticeApp() {
        val notice = NotificationStore.getCurrent() ?: return

        // Prefer the notification's own PendingIntent: it may open a specific
        // conversation, route, or activity rather than the app's home screen.
        val contentIntent = notice.contentIntent
        if (contentIntent != null) {
            try {
                sendUserInitiatedPendingIntent(contentIntent)
                NotificationStore.markRead(notice.key)
                performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                return
            } catch (_: Exception) {
                // A notification can expire while its island card remains visible.
                // Fall through to the app-launcher fallback below.
            }
        }

        if (!NotificationLaunchPolicy.canUseLauncherFallback(notice.packageName, context.packageName)) {
            Toast.makeText(context, "无法打开此应用", Toast.LENGTH_SHORT).show()
            return
        }

        try {
            val launchIntent = context.packageManager.getLaunchIntentForPackage(notice.packageName)
            if (launchIntent == null) {
                Toast.makeText(context, "无法打开此应用", Toast.LENGTH_SHORT).show()
                return
            }
            launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
            context.startActivity(launchIntent)
            NotificationStore.markRead(notice.key)
            performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
        } catch (_: Exception) {
            // Android may reject a background activity launch. Never mark the
            // notification read unless one of the launch paths actually succeeds.
            Toast.makeText(context, "无法打开此应用", Toast.LENGTH_SHORT).show()
        }
    }

    private fun clearPressedNoticeAction() {
        pressedNoticeKey = null
        pressedNoticeTimestamp = null
        pressedNoticeActionIndex = null
        pressedNoticeActionIntent = null
    }

    private fun executeNoticeAction(
        index: Int,
        capturedKey: String?,
        capturedTimestamp: Long?,
        capturedActionIndex: Int?,
        capturedPendingIntent: PendingIntent?
    ) {
        val notice = NotificationStore.getCurrent()
        val action = notice?.actions?.getOrNull(index)
        if (notice == null || action == null ||
            capturedKey == null || capturedTimestamp == null ||
            capturedActionIndex != index || capturedPendingIntent == null ||
            !NotificationActionPolicy.matchesPressedAction(
                capturedKey, capturedTimestamp, capturedActionIndex,
                notice.key, notice.timestamp, notice.actions.size
            ) || action.pendingIntent != capturedPendingIntent
        ) {
            Toast.makeText(context, "通知已切换或更新，请重新点击操作", Toast.LENGTH_SHORT).show()
            return
        }
        // A data-only RemoteInput is still a reply action. Route it to the reply UI,
        // which explains that this input type is unsupported, rather than sending
        // the PendingIntent with an empty result bundle as an ordinary action.
        if (action.requiresReply) {
            showInlineReply(action, notice.key, notice.timestamp, index)
            return
        }
        try {
            sendUserInitiatedPendingIntent(action.pendingIntent)
            performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
        } catch (_: Exception) {
            Toast.makeText(context, "通知操作已失效，请重新通知", Toast.LENGTH_SHORT).show()
        }
    }

    private fun dismissInlineReplyDialogIfStale() {
        if (inlineReplyDialog == null) return
        val currentNotice = NotificationStore.getCurrent()
        val actionIndex = inlineReplyActionIndex
        val currentAction = actionIndex?.let { currentNotice?.actions?.getOrNull(it) }
        val matchesCapturedReply = actionIndex != null &&
            NotificationReplyPolicy.matchesCurrentNotice(
                capturedKey = inlineReplyNoticeKey.orEmpty(),
                capturedTimestamp = inlineReplyNoticeTimestamp ?: Long.MIN_VALUE,
                capturedActionIndex = actionIndex,
                currentKey = currentNotice?.key,
                currentTimestamp = currentNotice?.timestamp,
                currentActionCount = currentNotice?.actions?.size ?: 0
            ) &&
            currentAction?.pendingIntent == inlineReplyPendingIntent &&
            NotificationReplyInputPolicy.matches(
                captured = inlineReplyInputContract.orEmpty(),
                current = replyInputContract(currentAction?.remoteInputs.orEmpty())
            )
        if (!matchesCapturedReply) {
            dismissInlineReplyDialog()
        }
    }

    private fun dismissInlineReplyDialog() {
        val dialog = inlineReplyDialog
        inlineReplyDialog = null
        inlineReplyNoticeKey = null
        inlineReplyNoticeTimestamp = null
        inlineReplyActionIndex = null
        inlineReplyPendingIntent = null
        inlineReplyInputContract = null
        dialog?.dismiss()
    }

    private fun replyInputContract(remoteInputs: List<RemoteInput>): List<NotificationReplyInputDescriptor> =
        remoteInputs.map { input ->
            NotificationReplyInputDescriptor(
                resultKey = input.resultKey,
                allowFreeFormInput = input.allowFreeFormInput,
                choices = input.choices?.map { it.toString() }.orEmpty(),
                label = input.label?.toString(),
                editChoicesBeforeSending = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    input.editChoicesBeforeSending
                } else {
                    -1
                },
                allowedDataTypes = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    input.allowedDataTypes.orEmpty()
                } else {
                    emptySet()
                }
            )
        }

    private fun showTrackedInlineReplyDialog(
        dialog: AlertDialog,
        action: NoticeAction,
        noticeKey: String,
        noticeTimestamp: Long,
        actionIndex: Int
    ) {
        dismissInlineReplyDialog()
        inlineReplyDialog = dialog
        inlineReplyNoticeKey = noticeKey
        inlineReplyNoticeTimestamp = noticeTimestamp
        inlineReplyActionIndex = actionIndex
        inlineReplyPendingIntent = action.pendingIntent
        inlineReplyInputContract = replyInputContract(action.remoteInputs)
        dialog.setOnDismissListener {
            if (inlineReplyDialog === dialog) {
                inlineReplyDialog = null
                inlineReplyNoticeKey = null
                inlineReplyNoticeTimestamp = null
                inlineReplyActionIndex = null
                inlineReplyPendingIntent = null
                inlineReplyInputContract = null
            }
        }
        dialog.window?.setType(WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY)
        dialog.show()
    }

    private fun showInlineReply(
        action: NoticeAction,
        noticeKey: String,
        noticeTimestamp: Long,
        actionIndex: Int
    ) {
        if (!NotificationReplyPendingIntentPolicy.canSendRemoteInput(action.pendingIntent.isImmutable)) {
            Toast.makeText(context, "原应用提供的回复操作不可变，无法发送内联回复", Toast.LENGTH_SHORT).show()
            return
        }
        // Keep every declared input intact until validation. Filtering blank keys
        // here would make a malformed RemoteInput declaration look valid and could
        // submit a reply against a contract different from the originating app.
        val declaredInputs = action.remoteInputs
        val inputContract = replyInputContract(declaredInputs)
        if (!NotificationReplyInputPolicy.matches(inputContract, inputContract)) {
            Toast.makeText(context, "此通知的回复字段定义无效，无法安全发送", Toast.LENGTH_LONG).show()
            return
        }
        if (NotificationReplyCapabilityPolicy.hasUnsupportedDataOnlyInput(
                inputContract
            )) {
            Toast.makeText(
                context,
                "此回复包含图片或附件输入，当前版本不支持发送附件；请使用原应用回复",
                Toast.LENGTH_LONG
            ).show()
            return
        }
        val remoteInputs = declaredInputs
            .filter { it.allowFreeFormInput || !it.choices.isNullOrEmpty() }
        if (remoteInputs.isEmpty()) {
            Toast.makeText(
                context,
                "此回复类型暂不支持（例如图片或附件回复）",
                Toast.LENGTH_SHORT
            ).show()
            return
        }

        if (remoteInputs.size == 1) {
            val remoteInput = remoteInputs.single()
            val choices = remoteInput.choices
            if (!remoteInput.allowFreeFormInput && !choices.isNullOrEmpty()) {
                val dialog = AlertDialog.Builder(context)
                    .setTitle("选择回复")
                    .setSingleChoiceItems(choices, -1, null)
                    .setNegativeButton("取消", null)
                    .setPositiveButton("发送", null)
                    .create()
                dialog.setOnShowListener {
                    dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                        val selected = dialog.listView.checkedItemPosition
                        if (selected in choices.indices) {
                            if (sendRemoteReply(
                                    action, declaredInputs,
                                    mapOf(remoteInput.resultKey to choices[selected]),
                                    noticeKey, noticeTimestamp, actionIndex
                                )) {
                                dialog.dismiss()
                            }
                        } else {
                            Toast.makeText(context, "请选择回复内容", Toast.LENGTH_SHORT).show()
                        }
                    }
                }
                showTrackedInlineReplyDialog(dialog, action, noticeKey, noticeTimestamp, actionIndex)
                return
            }

            if (!remoteInput.allowFreeFormInput) {
                Toast.makeText(context, "此通知不支持文本回复", Toast.LENGTH_SHORT).show()
                return
            }

            val input = AutoCompleteTextView(context).apply {
                hint = remoteInput.label?.toString()?.ifBlank { "输入回复内容" } ?: "输入回复内容"
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
                setSingleLine(false)
                maxLines = 4
                if (!choices.isNullOrEmpty()) {
                    setAdapter(ArrayAdapter(
                        context,
                        android.R.layout.simple_dropdown_item_1line,
                        choices.map { it.toString() }
                    ))
                    threshold = 0
                    setOnClickListener { showDropDown() }
                }
            }
            val dialog = AlertDialog.Builder(context)
                .setTitle("回复通知")
                .setView(input)
                .setNegativeButton("取消", null)
                .setPositiveButton("发送", null)
                .create()
            dialog.setOnShowListener {
                dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                    val value = input.text?.toString()?.trim().orEmpty()
                    if (value.isNotEmpty()) {
                        if (sendRemoteReply(
                                action, declaredInputs, mapOf(remoteInput.resultKey to value),
                                noticeKey, noticeTimestamp, actionIndex
                            )) {
                            dialog.dismiss()
                        }
                    } else {
                        input.error = "请输入回复内容"
                    }
                }
            }
            showTrackedInlineReplyDialog(dialog, action, noticeKey, noticeTimestamp, actionIndex)
            return
        }

        // Some messaging notifications expose more than one RemoteInput (for
        // example, separate text fields). Keep every result key and submit the
        // complete result bundle instead of silently replying to only the first.
        val container = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            val inset = (16f * density).toInt()
            setPadding(inset, inset / 2, inset, inset / 2)
        }
        val resultReaders = linkedMapOf<String, () -> CharSequence?>()
        remoteInputs.forEachIndexed { index, remoteInput ->
            val label = remoteInput.label?.toString()?.takeIf { it.isNotBlank() }
                ?: "回复内容 " + (index + 1)
            container.addView(TextView(context).apply {
                text = label
                textSize = 14f
                setPadding(0, (8f * density).toInt(), 0, (4f * density).toInt())
            }, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ))

            if (remoteInput.allowFreeFormInput) {
                val input = AutoCompleteTextView(context).apply {
                    hint = label
                    inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
                    setSingleLine(false)
                    maxLines = 3
                    val choices = remoteInput.choices
                    if (!choices.isNullOrEmpty()) {
                        setAdapter(ArrayAdapter(
                            context,
                            android.R.layout.simple_dropdown_item_1line,
                            choices.map { it.toString() }
                        ))
                        threshold = 0
                        setOnClickListener { showDropDown() }
                    }
                }
                container.addView(input, LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ))
                resultReaders[remoteInput.resultKey] = { input.text?.toString()?.trim().orEmpty() }
            } else {
                val choices = remoteInput.choices.orEmpty().map { it.toString() }
                if (choices.isEmpty()) return@forEachIndexed
                // A Spinner selects its first row automatically. Add an explicit
                // prompt so an untouched choice field is never submitted as a reply.
                val spinner = Spinner(context).apply {
                    adapter = ArrayAdapter(
                        context,
                        android.R.layout.simple_spinner_item,
                        listOf("请选择…") + choices
                    ).also { it.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item) }
                    setSelection(0)
                }
                container.addView(spinner, LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ))
                resultReaders[remoteInput.resultKey] = {
                    NotificationReplyChoicePolicy.selectedChoice(
                        spinner.selectedItemPosition,
                        choices
                    )
                }
            }
        }

        val dialog = AlertDialog.Builder(context)
            .setTitle("回复通知")
            .setView(container)
            .setNegativeButton("取消", null)
            .setPositiveButton("发送", null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val values = resultReaders.mapNotNull { (key, readValue) ->
                    readValue()?.toString()?.trim()?.takeIf { it.isNotEmpty() }?.let { key to it }
                }.toMap()
                if (values.isNotEmpty()) {
                    if (sendRemoteReply(action, declaredInputs, values, noticeKey, noticeTimestamp, actionIndex)) {
                        dialog.dismiss()
                    }
                } else {
                    Toast.makeText(context, "至少填写一项回复内容", Toast.LENGTH_SHORT).show()
                }
            }
        }
        showTrackedInlineReplyDialog(dialog, action, noticeKey, noticeTimestamp, actionIndex)
    }

    private fun sendRemoteReply(
        action: NoticeAction,
        remoteInputs: List<RemoteInput>,
        values: Map<String, CharSequence>,
        noticeKey: String,
        noticeTimestamp: Long,
        actionIndex: Int
    ): Boolean {
        if (!NotificationReplyPendingIntentPolicy.canSendRemoteInput(action.pendingIntent.isImmutable)) {
            Toast.makeText(context, "原应用提供的回复操作不可变，无法发送内联回复", Toast.LENGTH_SHORT).show()
            return false
        }
        val currentNotice = NotificationStore.getCurrent()
        val currentAction = currentNotice?.actions?.getOrNull(actionIndex)
        val capturedInputContract = replyInputContract(remoteInputs)
        val currentInputContract = replyInputContract(currentAction?.remoteInputs.orEmpty())
        if (!NotificationReplyPolicy.matchesCurrentNotice(
                capturedKey = noticeKey,
                capturedTimestamp = noticeTimestamp,
                capturedActionIndex = actionIndex,
                currentKey = currentNotice?.key,
                currentTimestamp = currentNotice?.timestamp,
                currentActionCount = currentNotice?.actions?.size ?: 0
            ) || currentAction?.pendingIntent != action.pendingIntent ||
            !NotificationReplyInputPolicy.matches(capturedInputContract, currentInputContract)
        ) {
            Toast.makeText(context, "原通知已更新或失效，请重新打开回复", Toast.LENGTH_SHORT).show()
            return false
        }

        val acceptedValues = NotificationReplyPayloadPolicy.acceptedValues(
            validResultKeys = remoteInputs.map { it.resultKey }.toSet(),
            values = values
        )
        if (acceptedValues.isEmpty()) {
            Toast.makeText(context, "没有可发送的回复内容", Toast.LENGTH_SHORT).show()
            return false
        }

        try {
            val fillInIntent = Intent()
            val results = Bundle().apply {
                acceptedValues.forEach { (key, value) -> putCharSequence(key, value) }
            }
            RemoteInput.addResultsToIntent(remoteInputs.toTypedArray(), fillInIntent, results)
            sendUserInitiatedPendingIntent(action.pendingIntent, fillInIntent)
            performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
            Toast.makeText(context, "回复操作已提交，送达状态由原应用确认", Toast.LENGTH_SHORT).show()
            return true
        } catch (_: Exception) {
            Toast.makeText(context, "回复发送失败，通知可能已失效", Toast.LENGTH_SHORT).show()
            return false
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

    private fun thirtyTwoBars(): Int = 32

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
