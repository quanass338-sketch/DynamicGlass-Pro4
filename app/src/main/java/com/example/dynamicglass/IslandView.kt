package com.example.dynamicglass

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.view.MotionEvent
import android.view.View
import android.view.animation.OvershootInterpolator
import android.widget.Toast
import android.content.IntentFilter
import android.os.BatteryManager
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class IslandView(context: Context) : View(context) {
    private val density = resources.displayMetrics.density
    private var expanded = false
    private var playing = true
    private var scale = 1f
    private var downX = 0f
    private var downY = 0f
    private var page = 0 // 0 media, 1 notifications, 2 device status
    private val body = Paint(Paint.ANTI_ALIAS_FLAG)
    private val border = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(1f)
        color = 0x889BE8FF.toInt()
    }
    private val glow = Paint(Paint.ANTI_ALIAS_FLAG)
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFF0F8FF.toInt()
        textSize = dp(12f)
        typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
    }
    private val small = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFB9C9E8.toInt()
        textSize = dp(9f)
    }
    private val rect = RectF()
    private var clock = ""

    init {
        isClickable = true
        contentDescription = "Dynamic Glass. Tap to expand or collapse."
        post(object : Runnable {
            override fun run() {
                clock = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
                invalidate()
                postDelayed(this, 1000)
            }
        })
    }

    private fun dp(v: Float) = v * density
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val prefs = context.getSharedPreferences("dynamic_glass_settings", Context.MODE_PRIVATE)
        val baseWidth = prefs.getInt("width_dp", 176).toFloat()
        val w = if (expanded) (baseWidth + 84f).coerceAtMost(340f) else baseWidth
        val h = if (expanded) 142f else 42f
        setMeasuredDimension(dp(w).toInt(), dp(h).toInt())
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        val inset = dp(2f)
        rect.set(inset, inset, w - inset, h - inset)

        glow.color = 0x448D6BFF
        glow.setShadowLayer(dp(13f), 0f, dp(2f), 0xAA8A65FF.toInt())
        canvas.drawRoundRect(rect, dp(28f), dp(28f), glow)
        glow.clearShadowLayer()

        val opacity = context.getSharedPreferences("dynamic_glass_settings", Context.MODE_PRIVATE)
            .getInt("opacity", 92).coerceIn(35, 100)
        val alpha = (255 * opacity / 100)
        body.shader = LinearGradient(
            0f, 0f, w, h,
            intArrayOf((alpha shl 24) or 0x002A3A55, ((alpha * 0.94f).toInt() shl 24) or 0x00171C32,
                (alpha shl 24) or 0x002B2449),
            null, Shader.TileMode.CLAMP
        )
        canvas.drawRoundRect(rect, dp(28f), dp(28f), body)
        body.shader = null
        canvas.drawRoundRect(rect, dp(28f), dp(28f), border)

        // Small ice-blue highlight.
        val highlight = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x227DEBFF }
        canvas.drawRoundRect(dp(10f), dp(4f), w - dp(10f), dp(7f), dp(4f), dp(4f), highlight)

        if (!expanded) {
            canvas.drawCircle(dp(17f), h / 2f, dp(4f), Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF7DEBD9.toInt() })
            canvas.drawText("Dynamic Glass", dp(29f), h / 2f + dp(4f), text)
            drawBars(canvas, w - dp(29f), h / 2f)
        } else {
            val statePrefs = context.getSharedPreferences(NotificationAccessService.PREFS, Context.MODE_PRIVATE)
            val callActive = statePrefs.getBoolean(NotificationAccessService.KEY_CALL_ACTIVE, false)
            val noticeTitle = statePrefs.getString(NotificationAccessService.KEY_NOTICE_TITLE, "暂无通知").orEmpty()
            val noticeText = statePrefs.getString(NotificationAccessService.KEY_NOTICE_TEXT, "").orEmpty()
            val mediaTitle = statePrefs.getString(NotificationAccessService.KEY_MEDIA_TITLE, "等待媒体播放") ?: "等待媒体播放"
            val mediaArtist = statePrefs.getString(NotificationAccessService.KEY_MEDIA_ARTIST, "开启通知访问以读取音乐") ?: ""
            val batteryIntent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
            when (page) {
                0 -> {
                    canvas.drawText("♫  MUSIC PLAYER", dp(17f), dp(25f), small)
                    canvas.drawText(mediaTitle.take(25), dp(17f), dp(48f), text)
                    canvas.drawText(mediaArtist.take(30), dp(17f), dp(65f), small)
                    MediaBridge.albumArt?.let { art ->
                        val artPaint = Paint(Paint.ANTI_ALIAS_FLAG)
                        val artRect = RectF(dp(17f), dp(77f), dp(49f), dp(109f))
                        canvas.save()
                        val clip = android.graphics.Path().apply { addRoundRect(artRect, dp(6f), dp(6f), android.graphics.Path.Direction.CW) }
                        canvas.clipPath(clip)
                        canvas.drawBitmap(art, null, artRect, artPaint)
                        canvas.restore()
                    }
                    val state = MediaBridge.controller?.playbackState
                    val pos = state?.position ?: 0L
                    val duration = statePrefs.getLong(NotificationAccessService.KEY_MEDIA_DURATION, 0L)
                    if (duration > 0) {
                        val left = dp(58f); val right = w - dp(58f); val y = h - dp(28f)
                        val track = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x665E6D88 }
                        canvas.drawRoundRect(left, y, right, y + dp(3f), dp(2f), dp(2f), track)
                        val progress = (pos.toFloat() / duration).coerceIn(0f, 1f)
                        track.color = 0xFF91E8E3.toInt()
                        canvas.drawRoundRect(left, y, left + (right-left)*progress, y + dp(3f), dp(2f), dp(2f), track)
                    }
                    canvas.drawText("‹ 10s", dp(17f), h - dp(10f), small)
                    canvas.drawText("+10s", w - dp(50f), h - dp(10f), small)
                }
                1 -> {
                    canvas.drawText(if (callActive) "☎  CALL ALERT" else "◉  NOTIFICATIONS", dp(17f), dp(25f), small)
                    canvas.drawText(noticeTitle.take(28), dp(17f), dp(51f), text)
                    canvas.drawText(noticeText.take(34), dp(17f), dp(72f), small)
                    canvas.drawText("向左 / 右滑动切换面板", dp(17f), h - dp(13f), small)
                }
                else -> {
                    canvas.drawText("DEVICE STATUS", dp(17f), dp(25f), small)
                    canvas.drawText(if (level >= 0) "电池电量 $level%" else "电池状态不可用", dp(17f), dp(52f), text)
                    canvas.drawText("时间 $clock", dp(17f), dp(75f), small)
                    canvas.drawText("向左 / 右滑动切换面板", dp(17f), h - dp(13f), small)
                }
            }
            canvas.drawText(clock, w - dp(48f), dp(25f), small)
            val buttonPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFB9F0ED.toInt() }
            canvas.drawCircle(w - dp(28f), h - dp(30f), dp(14f), buttonPaint)
            val symbol = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xFF172432.toInt()
                strokeWidth = dp(2f)
                strokeCap = Paint.Cap.ROUND
            }
            if (playing) {
                canvas.drawLine(w - dp(32f), h - dp(36f), w - dp(32f), h - dp(24f), symbol)
                canvas.drawLine(w - dp(24f), h - dp(36f), w - dp(24f), h - dp(24f), symbol)
            } else {
                val path = android.graphics.Path().apply {
                    moveTo(w - dp(32f), h - dp(37f)); lineTo(w - dp(32f), h - dp(23f)); lineTo(w - dp(21f), h - dp(30f)); close()
                }
                canvas.drawPath(path, symbol)
            }
            drawBars(canvas, w - dp(75f), h - dp(30f))
        }
    }

    private fun drawBars(canvas: Canvas, x: Float, cy: Float) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF91E8E3.toInt() }
        val heights = floatArrayOf(7f, 13f, 9f, 15f)
        heights.forEachIndexed { i, value ->
            val left = x + dp(i * 5f)
            canvas.drawRoundRect(left, cy - dp(value / 2), left + dp(2.5f), cy + dp(value / 2), dp(2f), dp(2f), p)
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.action == MotionEvent.ACTION_DOWN) {
            downX = event.x
            downY = event.y
            return true
        }
        if (event.action == MotionEvent.ACTION_UP) {
            val dx = event.x - downX
            val dy = event.y - downY
            if (expanded && kotlin.math.abs(dx) > dp(28f)) {
                page = (page + if (dx < 0) 1 else 2) % 3
                invalidate()
            } else if (expanded && event.x > width - dp(52f) && event.y > height - dp(58f) && page == 0) {
                MediaBridge.togglePlayback()
                invalidate()
                Toast.makeText(context, "已发送播放控制指令（需兼容的媒体应用）", Toast.LENGTH_SHORT).show()
            } else if (expanded && page == 0 && event.x < dp(75f) && event.y > dp(85f)) {
                MediaBridge.seekBy(-10_000L)
                invalidate()
            } else if (expanded && page == 0 && event.x > dp(75f) && event.x < width - dp(55f) && event.y > dp(85f)) {
                MediaBridge.seekBy(10_000L)
                invalidate()
            } else {
                expanded = !expanded
                animateResize()
            }
            performClick()
            return true
        }
        return true
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }

    private fun animateResize() {
        val target = if (expanded) 1.06f else 0.96f
        ValueAnimator.ofFloat(scale, target).apply {
            duration = context.getSharedPreferences("dynamic_glass_settings", Context.MODE_PRIVATE)
                .getInt("animation_speed", 260).toLong().coerceIn(100L, 700L)
            interpolator = OvershootInterpolator(1.2f)
            addUpdateListener {
                scale = it.animatedValue as Float
                scaleX = scale
                scaleY = scale
            }
            start()
        }
        requestLayout()
        invalidate()
    }
}
