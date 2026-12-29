package com.example.dynamicglass

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.text.InputType
import android.widget.Toast
import androidx.core.app.NotificationManagerCompat

class MainActivity : Activity() {
    private val prefs by lazy { getSharedPreferences(GlassTheme.PREFS_NAME, MODE_PRIVATE) }
    private val uiHandler = Handler(Looper.getMainLooper())
    private var statusLabel: TextView? = null
    private var themeHeaderLabel: TextView? = null
    private var positionButton: Button? = null
    private var visualizerButton: Button? = null
    private val themeButtons = mutableMapOf<GlassTheme, Button>()
    private var startVerifyAttempts = 0
    private val maxStartVerifyAttempts = 5
    private val startVerifyIntervalMs = 400L

    private val verifyStartRunnable = object : Runnable {
        override fun run() {
            if (isFinishing || isDestroyed) return
            updateStatusViews()
            if (IslandService.isRunning && Settings.canDrawOverlays(this@MainActivity)) {
                startVerifyAttempts = 0
                Toast.makeText(this@MainActivity, "灵动岛服务已成功运行", Toast.LENGTH_SHORT).show()
                return
            }
            startVerifyAttempts++
            if (startVerifyAttempts < maxStartVerifyAttempts) {
                uiHandler.postDelayed(this, startVerifyIntervalMs)
            } else {
                startVerifyAttempts = 0
                Toast.makeText(this@MainActivity, "服务未成功启动，请检查权限或系统后台限制", Toast.LENGTH_LONG).show()
            }
        }
    }

    private val refreshStatusRunnable = Runnable {
        if (!isFinishing && !isDestroyed) updateStatusViews()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        TimerStore.initialize(this)
        buildScreenOnce()
        updateStatusViews()
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1001)
        }
    }

    override fun onResume() {
        super.onResume()
        notifyServiceRefresh()
        updateStatusViews()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 1003) {
            val granted = grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED
            prefs.edit().putBoolean(MediaVisualizerController.PREF_ENABLED, granted).apply()
            if (granted) notifyServiceRefresh()
            Toast.makeText(this, if (granted) "真实音乐频谱已启用" else "未授权，继续使用离线模拟频谱", Toast.LENGTH_LONG).show()
            updateStatusViews()
            return
        }
        if (requestCode == 1002) {
            val granted = grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED
            Toast.makeText(this, if (granted) "通话状态识别已授权" else "未授权，通话动态岛功能不可用",
                Toast.LENGTH_LONG).show()
            if (granted) notifyServiceRefresh()
            updateStatusViews()
        }
    }

    override fun onDestroy() {
        uiHandler.removeCallbacks(verifyStartRunnable)
        uiHandler.removeCallbacks(refreshStatusRunnable)
        super.onDestroy()
    }

    private fun startPollingServiceStatus() {
        startVerifyAttempts = 0
        uiHandler.removeCallbacks(verifyStartRunnable)
        uiHandler.postDelayed(verifyStartRunnable, startVerifyIntervalMs)
    }

    private fun scheduleStatusRefresh(delayMs: Long) {
        uiHandler.removeCallbacks(refreshStatusRunnable)
        uiHandler.postDelayed(refreshStatusRunnable, delayMs)
    }

    private fun isNotificationListenerEnabled(): Boolean {
        return try {
            val flat = Settings.Secure.getString(contentResolver, "enabled_notification_listeners") ?: return false
            val target = ComponentName(this, NotificationAccessService::class.java).flattenToString()
            flat.split(":").any { it.equals(target, ignoreCase = true) }
        } catch (_: Exception) {
            NotificationStore.isPermissionGranted
        }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun notifyServiceRefresh() {
        if (!IslandService.isRunning) return
        try {
            startService(Intent(this, IslandService::class.java).apply { action = IslandService.ACTION_REFRESH })
        } catch (_: Exception) { }
    }

    private fun updateStatusViews() {
        val overlayGranted = Settings.canDrawOverlays(this)
        val noticeEnabled = isNotificationListenerEnabled()
        val noticeConnected = NotificationStore.isPermissionGranted
        val serviceActive = IslandService.isRunning
        val overlayActive = IslandService.isOverlayActive && overlayGranted
        val callPermission = checkSelfPermission(Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED
        val accessibilityEnabled = isAccessibilityServiceEnabled()
        val liveUpdateText = liveUpdatePermissionText()
        val currentTheme = GlassTheme.getCurrent(this)
        val isBottom = prefs.getBoolean("bottom_position", false)
        val noticeText = when {
            noticeEnabled && noticeConnected -> "已连接"
            noticeEnabled -> "已授权(等待连接)"
            else -> "未授权"
        }
        statusLabel?.apply {
            text = "服务：${if (serviceActive) "运行中" else "未运行"}  |  显示：${if (overlayActive) "自定义胶囊" else if (serviceActive) "系统通知模式" else "未启动"}  |  悬浮窗：${if (overlayGranted) "已授权" else "未授权"}  |  通知：$noticeText  |  通话：${if (callPermission) "已授权" else "未授权"}  |  活动读取：${if (accessibilityEnabled) "已开启" else "未开启"}  |  锁屏活动：$liveUpdateText"
            setTextColor(if (serviceActive && noticeEnabled) 0xFF69F0AE.toInt() else 0xFFFFB74D.toInt())
        }
        themeHeaderLabel?.text = "胶囊强调色与动态效果（切换即生效，当前：${currentTheme.displayName}）"
        themeButtons.forEach { (theme, btn) -> btn.text = "${if (theme == currentTheme) "✓ " else ""}${theme.displayName}" }
        positionButton?.text = if (isBottom) "当前位置：底部（点击切到顶部）" else "当前位置：顶部（点击切到底部）"
        val visualizerEnabled = prefs.getBoolean(MediaVisualizerController.PREF_ENABLED, false)
        val audioPermission = checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        visualizerButton?.text = when {
            visualizerEnabled && audioPermission -> "真实音乐频谱：已启用（点击关闭）"
            visualizerEnabled -> "真实音乐频谱：权限已撤销（点击重新授权）"
            else -> "启用真实音乐频谱（可选）"
        }
    }

    private fun buildScreenOnce() {
        val scroll = ScrollView(this).apply { setBackgroundColor(0xFF0B1018.toInt()) }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(18), dp(24), dp(18), dp(32))
        }
        fun label(value: String, size: Float = 15f, color: Int = 0xFFEAF3FF.toInt()) = TextView(this).apply {
            text = value
            textSize = size
            setTextColor(color)
            setPadding(0, dp(8), 0, dp(4))
        }
        fun button(value: String, action: () -> Unit) = Button(this).apply {
            text = value
            setOnClickListener { action() }
        }
        fun addFull(view: android.view.View) {
            root.addView(view, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(0, dp(3), 0, dp(3)) })
        }

        val deviceSubtitle = "${Build.MANUFACTURER.replaceFirstChar { it.uppercase() }} ${Build.MODEL} / Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})"
        addFull(label("DynamicGlass Pro 5.0", 24f))
        addFull(label("$deviceSubtitle · 纯黑胶囊灵动岛", 13f, 0xFF9FB8D8.toInt()))
        addFull(label("运行与权限状态", 17f))
        statusLabel = label("", 12f, 0xFFFFB74D.toInt()).also(::addFull)

        addFull(button("1. 授权悬浮窗权限") {
            if (!Settings.canDrawOverlays(this)) {
                startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            } else Toast.makeText(this, "悬浮窗权限已开启", Toast.LENGTH_SHORT).show()
        })
        addFull(button("2. 开启通知和媒体读取权限") {
            startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        })
        addFull(button("3. 配置普通通知应用白名单") { showNotificationAllowlistDialog() })
        addFull(button("4. 配置电量提醒") { showBatteryAlertDialog() })
        addFull(button("5. 配置音乐 / 外卖 / 打车 / 导航应用白名单") { showActivityAllowlistDialog() })
        visualizerButton = button("启用真实音乐频谱（可选）") { toggleAudioVisualizer() }.also(::addFull)
        addFull(label("真实频谱只分析当前播放混音，不录音、不保存音频；需要单独授权麦克风权限。关闭或拒绝后继续使用离线模拟动画。",
            12f, 0xFF8A9AB0.toInt()))
        addFull(button("5. 开启无障碍活动读取权限") { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) })
        addFull(button("6. 配置锁屏实时活动权限") { openLiveUpdateSettings() })
        addFull(button("3. 授权通话状态识别（仅状态，不读取号码）") {
            if (checkSelfPermission(Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED) {
                Toast.makeText(this, "通话状态权限已开启", Toast.LENGTH_SHORT).show()
                notifyServiceRefresh()
            } else {
                requestPermissions(arrayOf(Manifest.permission.READ_PHONE_STATE), 1002)
            }
        })
        addFull(button("启动灵动岛服务（自动选择显示模式）") {
            try {
                val intent = Intent(this, IslandService::class.java)
                if (Build.VERSION.SDK_INT >= 26) startForegroundService(intent) else startService(intent)
                startPollingServiceStatus()
            } catch (e: Exception) {
                Toast.makeText(this, "启动失败：${e.message}", Toast.LENGTH_LONG).show()
            }
        })
        addFull(button("设置倒计时") { showTimerSetupDialog() })
        addFull(button("停止灵动岛服务") {
            uiHandler.removeCallbacks(verifyStartRunnable)
            startVerifyAttempts = 0
            stopService(Intent(this, IslandService::class.java))
            Toast.makeText(this, "已请求停止灵动岛服务", Toast.LENGTH_SHORT).show()
            scheduleStatusRefresh(250L)
        })

        themeHeaderLabel = label("", 17f).also(::addFull)
        themeButtons.clear()
        GlassTheme.entries.forEach { theme ->
            val btn = button(theme.displayName) {
                GlassTheme.setCurrent(this, theme)
                notifyServiceRefresh()
                Toast.makeText(this, "已切换为：${theme.displayName}", Toast.LENGTH_SHORT).show()
                updateStatusViews()
            }
            themeButtons[theme] = btn
            addFull(btn)
        }

        addFull(label("外观与位置", 17f))
        addFull(label("基础宽度 (dp)"))
        addSeek(root, "width_dp", 132, 140, 260)
        positionButton = button("") {
            prefs.edit().putBoolean("bottom_position", !prefs.getBoolean("bottom_position", false)).apply()
            notifyServiceRefresh()
            updateStatusViews()
        }.also(::addFull)

        addFull(label("没有悬浮窗权限时自动使用系统通知模式；授权后启动服务即可切换为自定义胶囊。外屏和开机自启仍受 One UI 限制。",
            12f, 0xFF8A9AB0.toInt()))
        scroll.addView(root)
        setContentView(scroll)
    }

    private fun toggleAudioVisualizer() {
        val currentlyEnabled = prefs.getBoolean(MediaVisualizerController.PREF_ENABLED, false)
        val permissionGranted = checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        if (currentlyEnabled && permissionGranted) {
            prefs.edit().putBoolean(MediaVisualizerController.PREF_ENABLED, false).apply()
            notifyServiceRefresh()
            Toast.makeText(this, "真实音乐频谱已关闭", Toast.LENGTH_SHORT).show()
            updateStatusViews()
            return
        }
        if (permissionGranted) {
            prefs.edit().putBoolean(MediaVisualizerController.PREF_ENABLED, true).apply()
            notifyServiceRefresh()
            Toast.makeText(this, "真实音乐频谱已启用", Toast.LENGTH_SHORT).show()
            updateStatusViews()
        } else {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 1003)
        }
    }

    private fun liveUpdatePermissionText(): String {
        if (Build.VERSION.SDK_INT < 36) return "需要 Android 16+"
        return try {
            val manager = getSystemService(android.app.NotificationManager::class.java)
            val channel = manager.getNotificationChannel(IslandService.LIVE_UPDATE_CHANNEL_ID)
            when {
                channel?.importance == android.app.NotificationManager.IMPORTANCE_MIN -> "通知渠道被禁用"
                NotificationManagerCompat.from(this).canPostPromotedNotifications() -> "已允许"
                else -> "未授权"
            }
        } catch (_: Exception) {
            "状态不可用"
        }
    }

    private fun openLiveUpdateSettings() {
        if (Build.VERSION.SDK_INT < 36) {
            Toast.makeText(this, "锁屏实时活动需要 Android 16 或更高版本", Toast.LENGTH_LONG).show()
            return
        }
        val promotionSettings = Intent(Settings.ACTION_APP_NOTIFICATION_PROMOTION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
        try {
            if (promotionSettings.resolveActivity(packageManager) != null) {
                startActivity(promotionSettings)
            } else {
                startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, packageName))
            }
        } catch (_: Exception) {
            Toast.makeText(this, "系统未提供实时活动权限页面，请在应用通知设置中检查", Toast.LENGTH_LONG).show()
        }
    }

    private fun isAccessibilityServiceEnabled(): Boolean {
        return try {
            val enabled = Settings.Secure.getString(contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
            val target = ComponentName(this, DynamicGlassAccessibilityService::class.java).flattenToString()
            enabled.split(':').any { it.equals(target, ignoreCase = true) }
        } catch (_: Exception) { false }
    }

    private fun showBatteryAlertDialog() {
        val lowEnabled = CheckBox(this).apply {
            text = "低电量提醒（放电降至阈值时提醒）"
            isChecked = prefs.getBoolean(BatteryAlertPolicy.KEY_LOW_ENABLED, false)
        }
        val fullEnabled = CheckBox(this).apply {
            text = "充满电提醒（达到 100% 时提醒）"
            isChecked = prefs.getBoolean(BatteryAlertPolicy.KEY_FULL_ENABLED, false)
        }
        val thresholdLabel = TextView(this).apply {
            setTextColor(0xFFEAF3FF.toInt())
            textSize = 14f
        }
        val threshold = SeekBar(this).apply {
            max = 25
            progress = (prefs.getInt(
                BatteryAlertPolicy.KEY_LOW_THRESHOLD, BatteryAlertPolicy.DEFAULT_LOW_THRESHOLD
            ) - 5).coerceIn(0, 25)
        }
        fun updateThresholdLabel() {
            thresholdLabel.text = "低电量阈值：${threshold.progress + 5}%"
        }
        threshold.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                updateThresholdLabel()
            }
            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })
        updateThresholdLabel()
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), dp(8))
            addView(lowEnabled)
            addView(thresholdLabel)
            addView(threshold)
            addView(fullEnabled)
        }
        AlertDialog.Builder(this)
            .setTitle("电池提醒")
            .setMessage("提醒默认关闭。触发后通过系统通知提示；不会持续轮询电池，也不会影响灵动岛刷新。")
            .setView(content)
            .setNegativeButton("取消", null)
            .setPositiveButton("保存") { _, _ ->
                prefs.edit()
                    .putBoolean(BatteryAlertPolicy.KEY_LOW_ENABLED, lowEnabled.isChecked)
                    .putBoolean(BatteryAlertPolicy.KEY_FULL_ENABLED, fullEnabled.isChecked)
                    .putInt(BatteryAlertPolicy.KEY_LOW_THRESHOLD, threshold.progress + 5)
                    .apply()
                notifyServiceRefresh()
                Toast.makeText(this, "电池提醒设置已保存", Toast.LENGTH_SHORT).show()
            }
            .show()
    }

    private fun showNotificationAllowlistDialog() {
        val apps = NotificationAppAllowlist.getApps(this)
        if (apps.isEmpty()) {
            Toast.makeText(this, "没有找到可选择的已安装应用", Toast.LENGTH_SHORT).show()
            return
        }
        val availablePackages = apps.map { it.packageName }.toSet()
        val selected = NotificationAppAllowlist.getSelected(this, availablePackages).toMutableSet()
        val checks = apps.map { app ->
            CheckBox(this).apply {
                text = app.label
                isChecked = selected.contains(app.packageName)
                setOnCheckedChangeListener { _, checked ->
                    if (checked) selected.add(app.packageName) else selected.remove(app.packageName)
                }
            }
        }
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), dp(8))
            checks.forEach { addView(it) }
        }
        val scroll = ScrollView(this).apply { addView(container) }
        AlertDialog.Builder(this)
            .setTitle("普通通知应用白名单")
            .setMessage("仅显示勾选应用的普通通知。首次使用默认允许所有应用；活动读取白名单不受影响。")
            .setView(scroll)
            .setNegativeButton("取消", null)
            .setNeutralButton("全选") { _, _ ->
                NotificationAppAllowlist.saveSelected(this, availablePackages)
                Toast.makeText(this, "已允许所有可选应用", Toast.LENGTH_SHORT).show()
            }
            .setPositiveButton("保存") { _, _ ->
                NotificationAppAllowlist.saveSelected(this, selected)
                Toast.makeText(this, "普通通知白名单已保存", Toast.LENGTH_SHORT).show()
            }
            .show()
    }

    private fun showActivityAllowlistDialog() {
        val apps = ActivityAppAllowlist.apps
        val selected = ActivityAppAllowlist.getSelected(this).toMutableSet()
        val checks = apps.map { app ->
            CheckBox(this).apply {
                text = app.categoryLabel + " · " + app.label
                isChecked = selected.contains(app.packageName)
                setOnCheckedChangeListener { _, checked -> if (checked) selected.add(app.packageName) else selected.remove(app.packageName) }
            }
        }
        val container = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(8), dp(20), dp(8)); checks.forEach { addView(it) } }
        val scroll = ScrollView(this).apply { addView(container) }
        AlertDialog.Builder(this).setTitle("活动读取应用白名单")
            .setMessage("仅处理勾选的应用。默认勾选你刚才确认的应用；取消勾选即可停用。")
            .setView(scroll).setNegativeButton("取消", null)
            .setNeutralButton("全选") { _, _ -> ActivityAppAllowlist.saveSelected(this, apps.map { it.packageName }.toSet()); Toast.makeText(this, "已选择列表中的全部应用", Toast.LENGTH_SHORT).show() }
            .setPositiveButton("保存") { _, _ -> ActivityAppAllowlist.saveSelected(this, selected); Toast.makeText(this, "白名单已保存。请在无障碍设置中手动开启服务。", Toast.LENGTH_LONG).show(); updateStatusViews() }.show()
    }
    private fun showTimerSetupDialog() {
        val input = EditText(this).apply {
            hint = "分钟（1–1440）"
            inputType = InputType.TYPE_CLASS_NUMBER
            setText("5")
            selectAll()
        }
        AlertDialog.Builder(this)
            .setTitle("设置灵动岛倒计时")
            .setMessage("计时器会在灵动岛中持续显示。")
            .setView(input)
            .setNegativeButton("取消", null)
            .setPositiveButton("开始") { _, _ ->
                val minutes = input.text?.toString()?.toLongOrNull()
                if (minutes == null || minutes !in 1L..1440L) {
                    Toast.makeText(this, "请输入 1–1440 分钟", Toast.LENGTH_SHORT).show()
                } else {
                    TimerStore.setDuration(minutes * 60_000L)
                    TimerStore.start()
                    notifyServiceRefresh()
                    Toast.makeText(this, "倒计时已启动", Toast.LENGTH_SHORT).show()
                }
            }
            .show()
    }

    private fun addSeek(root: LinearLayout, key: String, default: Int, min: Int, max: Int) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val seek = SeekBar(this).apply {
            this.max = max - min
            progress = (prefs.getInt(key, default) - min).coerceIn(0, max - min)
        }
        val value = TextView(this).apply {
            setTextColor(0xFF80D8FF.toInt())
            text = (seek.progress + min).toString()
            minWidth = dp(36)
        }
        seek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar?, progress: Int, fromUser: Boolean) {
                val v = progress + min
                value.text = v.toString()
                if (fromUser) prefs.edit().putInt(key, v).apply()
            }
            override fun onStartTrackingTouch(sb: SeekBar?) {}
            override fun onStopTrackingTouch(sb: SeekBar?) { notifyServiceRefresh() }
        })
        row.addView(seek, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        row.addView(value)
        root.addView(row, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
    }
}
