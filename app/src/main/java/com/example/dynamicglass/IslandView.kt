package com.example.dynamicglass

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import kotlin.math.sin

class IslandView(context: Context) : View(context) {
    private val density = resources.displayMetrics.density
    private val handler = Handler(Looper.getMainLooper())
    private var expanded = false
    private var phase = 0f
    private var isPaused = false
    private var lastClickTime = 0L
    private var cachedTheme: GlassTheme? = null
    private var cachedWidth = 0
    private var cachedHeight = 0
    private var cachedShader: LinearGradient? = null

    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(1.2f)
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }
    private val subTextPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val pillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(60, 255, 255, 255) }
    private val disabledTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(100, 255, 255, 255) }

    private val rootRect = RectF()
    private val noticeCardRect = RectF()
    private val prevMediaRect = RectF()
    private val playMediaRect = RectF()
    private val nextMediaRect = RectF()
    private val prevNoticeRect = RectF()
    private val nextNoticeRect = RectF()
    private val quickRects = Array(5) { RectF() }

    private enum class TouchTarget {
        NONE, EXPAND_COLLAPSE, MEDIA_PREV, MEDIA_PLAY, MEDIA_NEXT,
        NOTICE_PREV, NOTICE_NEXT, QUICK_SETTINGS, QUICK_CLOCK,
        QUICK_CALENDAR, QUICK_CAMERA, QUICK_TORCH
    }

    private var pressedTarget = TouchTarget.NONE
    private val stateUpdateListener: () -> Unit = { if (!isPaused) invalidate() }

    private val animRunnable = object : Runnable {
        override fun run() {
            if (!isPaused && GlassTheme.getCurrent(context).isAnimated) {
                phase = (phase + 0.05f) % (Math.PI.toFloat() * 2f)
                invalidate()
                handler.postDelayed(this, if (expanded) 100L else 180L)
            } else {
                handler.postDelayed(this, 800L)
            }
        }
    }

    init { contentDescription = "Dynamic Glass 灵动岛，点击展开或收起" }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        NotificationStore.addListener(stateUpdateListener)
        MediaBridge.addListener(stateUpdateListener)
        handler.removeCallbacks(animRunnable)
        handler.post(animRunnable)
    }

    override fun onDetachedFromWindow() {
        NotificationStore.removeListener(stateUpdateListener)
        MediaBridge.removeListener(stateUpdateListener)
        handler.removeCallbacks(animRunnable)
        super.onDetachedFromWindow()
    }

    fun pauseAnimation() {
        isPaused = true
        handler.removeCallbacks(animRunnable)
    }

    fun resumeAnimation() {
        if (!isPaused) return
        isPaused = false
        handler.removeCallbacks(animRunnable)
        handler.post(animRunnable)
        invalidate()
    }

    fun refreshConfig() {
        cachedShader = null
        requestLayout()
        invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val prefs = context.getSharedPreferences(GlassTheme.PREFS_NAME, Context.MODE_PRIVATE)
        val screenWidthDp = (resources.displayMetrics.widthPixels / density).toInt()
        val maxAvailableDp = (screenWidthDp - 16).coerceAtLeast(120)
        val baseWidth = prefs.getInt("width_dp", 180)
            .coerceIn(120, (screenWidthDp - 24).coerceAtLeast(120))
        val wDp = if (expanded) {
            val desiredExpandedDp = (baseWidth + 140).coerceAtMost(maxAvailableDp)
            if (maxAvailableDp >= 280) desiredExpandedDp.coerceAtLeast(280) else maxAvailableDp
        } else baseWidth.coerceAtMost(maxAvailableDp)
        setMeasuredDimension(dpInt(wDp), dpInt(if (expanded) 176 else 40))
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        rootRect.set(dp(1f), dp(1f), w - dp(1f), h - dp(1f))
        updateLayoutRects(w.toFloat())
        cachedShader = null
    }

    private fun updateLayoutRects(w: Float) {
        prevMediaRect.set(w - dp(126f), dp(10f), w - dp(92f), dp(36f))
        playMediaRect.set(w - dp(86f), dp(10f), w - dp(52f), dp(36f))
        nextMediaRect.set(w - dp(46f), dp(10f), w - dp(12f), dp(36f))
        noticeCardRect.set(dp(12f), dp(46f), w - dp(12f), dp(116f))
        prevNoticeRect.set(w - dp(94f), dp(84f), w - dp(66f), dp(108f))
        nextNoticeRect.set(w - dp(60f), dp(84f), w - dp(32f), dp(108f))
        val gap = dp(4f)
        val totalW = (w - dp(24f) - gap * 4).coerceAtLeast(0f)
        val btnW = totalW / 5f
        for (i in 0..4) {
            val left = dp(12f) + i * (btnW + gap)
            quickRects[i].set(left, dp(128f), left + btnW, dp(162f))
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val theme = GlassTheme.getCurrent(context)
        val w = width.toFloat()
        val h = height.toFloat()
        val radius = if (expanded) dp(24f) else h / 2f

        if (theme.isAnimated) {
            val offset = sin(phase.toDouble()).toFloat() * w * 0.25f
            bgPaint.shader = LinearGradient(offset, 0f, w + offset, h,
                theme.bgStartColor, theme.bgEndColor, Shader.TileMode.CLAMP)
        } else {
            if (cachedShader == null || cachedTheme != theme || cachedWidth != width || cachedHeight != height) {
                cachedTheme = theme
                cachedWidth = width
                cachedHeight = height
                cachedShader = LinearGradient(0f, 0f, w, h,
                    theme.bgStartColor, theme.bgEndColor, Shader.TileMode.CLAMP)
            }
            bgPaint.shader = cachedShader
        }
        canvas.drawRoundRect(rootRect, radius, radius, bgPaint)
        borderPaint.color = theme.borderColor
        canvas.drawRoundRect(rootRect, radius, radius, borderPaint)
        textPaint.color = theme.textColor
        subTextPaint.color = theme.subTextColor
        if (expanded) drawExpanded(canvas, w) else drawCollapsed(canvas, w, h)
    }

    private fun drawCollapsed(canvas: Canvas, w: Float, h: Float) {
        val notice = NotificationStore.getCurrent()
        val label = when {
            MediaBridge.isPlaying -> "♪ ${truncate(MediaBridge.title, 12)}"
            notice != null -> "${truncate(notice.title, 12)} (${NotificationStore.getCount()})"
            else -> "Dynamic Glass"
        }
        textPaint.textSize = dp(13f)
        canvas.drawText(label, (w - textPaint.measureText(label)) / 2f, h / 2f + dp(4.5f), textPaint)
    }

    private fun drawExpanded(canvas: Canvas, w: Float) {
        textPaint.textSize = dp(13f)
        val mediaLine = if (MediaBridge.hasActiveSession) {
            "${if (MediaBridge.isPlaying) "播放中" else "已暂停"} · ${truncate(MediaBridge.title, 14)}"
        } else "未在播放"
        canvas.drawText(mediaLine, dp(16f), dp(28f), textPaint)

        subTextPaint.textSize = dp(12f)
        disabledTextPaint.textSize = dp(12f)
        val canToggle = if (MediaBridge.isPlaying) MediaBridge.canPause else MediaBridge.canPlay
        drawButton(canvas, prevMediaRect, "⏮", MediaBridge.canSkipPrev)
        drawButton(canvas, playMediaRect, if (MediaBridge.isPlaying) "⏸" else "▶", canToggle)
        drawButton(canvas, nextMediaRect, "⏭", MediaBridge.canSkipNext)

        canvas.drawRoundRect(noticeCardRect, dp(14f), dp(14f), pillPaint)
        val notice = NotificationStore.getCurrent()
        val count = NotificationStore.getCount()
        if (notice != null) {
            textPaint.textSize = dp(12f)
            canvas.drawText("${truncate(notice.appName, 6)} · ${truncate(notice.title, 12)} ${notice.formattedTime()} (${NotificationStore.currentIndex + 1}/$count)",
                dp(22f), dp(68f), textPaint)
            subTextPaint.textSize = dp(11f)
            canvas.drawText(truncate(notice.text.ifBlank { "无正文内容" }, 22), dp(22f), dp(96f), subTextPaint)
            drawButton(canvas, prevNoticeRect, "‹", count > 1)
            drawButton(canvas, nextNoticeRect, "›", count > 1)
        } else {
            subTextPaint.textSize = dp(12f)
            canvas.drawText(if (NotificationStore.isPermissionGranted) "暂无新通知" else "请先开启通知读取权限",
                dp(22f), dp(86f), subTextPaint)
        }

        val labels = listOf("设置", "时钟", "日历", "相机",
            if (QuickActionsHelper.isTorchEnabled()) "灯开" else "灯关")
        for (i in 0..4) drawButton(canvas, quickRects[i], labels[i], true)
    }

    private fun drawButton(canvas: Canvas, rect: RectF, text: String, enabled: Boolean) {
        canvas.drawRoundRect(rect, dp(10f), dp(10f), pillPaint)
        val paint = if (enabled) subTextPaint else disabledTextPaint
        canvas.drawText(text, rect.left + (rect.width() - paint.measureText(text)) / 2f,
            rect.centerY() + dp(4f), paint)
    }

    private fun hitTest(x: Float, y: Float): TouchTarget {
        if (!expanded) return TouchTarget.EXPAND_COLLAPSE
        return when {
            prevMediaRect.contains(x, y) -> TouchTarget.MEDIA_PREV
            playMediaRect.contains(x, y) -> TouchTarget.MEDIA_PLAY
            nextMediaRect.contains(x, y) -> TouchTarget.MEDIA_NEXT
            prevNoticeRect.contains(x, y) && NotificationStore.getCount() > 1 -> TouchTarget.NOTICE_PREV
            nextNoticeRect.contains(x, y) && NotificationStore.getCount() > 1 -> TouchTarget.NOTICE_NEXT
            quickRects[0].contains(x, y) -> TouchTarget.QUICK_SETTINGS
            quickRects[1].contains(x, y) -> TouchTarget.QUICK_CLOCK
            quickRects[2].contains(x, y) -> TouchTarget.QUICK_CALENDAR
            quickRects[3].contains(x, y) -> TouchTarget.QUICK_CAMERA
            quickRects[4].contains(x, y) -> TouchTarget.QUICK_TORCH
            rootRect.contains(x, y) -> TouchTarget.EXPAND_COLLAPSE
            else -> TouchTarget.NONE
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> { pressedTarget = hitTest(event.x, event.y); return true }
            MotionEvent.ACTION_CANCEL -> { pressedTarget = TouchTarget.NONE; return true }
            MotionEvent.ACTION_UP -> {
                val downTarget = pressedTarget
                val upTarget = hitTest(event.x, event.y)
                pressedTarget = TouchTarget.NONE
                if (downTarget == TouchTarget.NONE || downTarget != upTarget) return true
                val now = SystemClock.elapsedRealtime()
                if (now - lastClickTime < 160L) return true
                lastClickTime = now
                when (upTarget) {
                    TouchTarget.EXPAND_COLLAPSE -> {
                        performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                        expanded = !expanded
                        requestLayout()
                        invalidate()
                    }
                    TouchTarget.MEDIA_PREV -> { performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY); MediaBridge.skipToPrevious(); invalidate() }
                    TouchTarget.MEDIA_PLAY -> { performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY); MediaBridge.togglePlayback(); invalidate() }
                    TouchTarget.MEDIA_NEXT -> { performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY); MediaBridge.skipToNext(); invalidate() }
                    TouchTarget.NOTICE_PREV -> { performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY); NotificationStore.prev() }
                    TouchTarget.NOTICE_NEXT -> { performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY); NotificationStore.next() }
                    TouchTarget.QUICK_SETTINGS -> QuickActionsHelper.openSettings(context)
                    TouchTarget.QUICK_CLOCK -> QuickActionsHelper.openClock(context)
                    TouchTarget.QUICK_CALENDAR -> QuickActionsHelper.openCalendar(context)
                    TouchTarget.QUICK_CAMERA -> QuickActionsHelper.openCamera(context)
                    TouchTarget.QUICK_TORCH -> {
                        performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                        QuickActionsHelper.toggleFlashlight(context)
                        invalidate()
                    }
                    TouchTarget.NONE -> Unit
                }
                return true
            }
        }
        return true
    }

    private fun truncate(s: String, maxLen: Int): String =
        if (s.length > maxLen) s.take(maxLen) + "…" else s

    private fun dp(v: Float): Float = v * density
    private fun dpInt(v: Int): Int = (v * density).toInt()
}
