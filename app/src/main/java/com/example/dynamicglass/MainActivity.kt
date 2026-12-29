package com.example.dynamicglass

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.widget.Button
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {
    private val prefs by lazy { getSharedPreferences(GlassTheme.PREFS_NAME, MODE_PRIVATE) }
    private val uiHandler = Handler(Looper.getMainLooper())
    private var statusLabel: TextView? = null
    private var positionButton: Button? = null
    private var startVerifyAttempts = 0
    private val maxStartVerifyAttempts = 5
    private val startVerifyIntervalMs = 400L

    private val verifyStartRunnable = object : Runnable {
        override fun run() {
            if (isFinishing || isDestroyed) return
            updateStatusViews()
            if (IslandService.isRunning && isAccessibilityServiceEnabled()) {
                startVerifyAttempts = 0
                Toast.makeText(this@MainActivity, "无障碍灵动岛服务已成功运行", Toast.LENGTH_SHORT).show()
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
        buildScreenOnce()
        updateStatusViews()
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1001)
        }
    }

    @Deprecated("Deprecated in Android API; retained for the system document picker callback")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        SupportCenter.handleApkSelection(this, requestCode, resultCode, data)
    }

    override fun onResume() {
        super.onResume()
        updateStatusViews()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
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
        val noticeEnabled = isNotificationListenerEnabled()
        val noticeConnected = NotificationStore.isPermissionGranted
        val accessibilityEnabled = isAccessibilityServiceEnabled()
        val running = IslandService.isRunning && accessibilityEnabled
        val callPermission = checkSelfPermission(Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED
        val isBottom = prefs.getBoolean("bottom_position", false)
        val noticeText = when {
            noticeEnabled && noticeConnected -> "已连接"
            noticeEnabled -> "已授权(等待连接)"
            else -> "未授权"
        }
        statusLabel?.apply {
            text = "服务：${if (running) "运行中" else "未运行"}  |  无障碍窗口：${if (accessibilityEnabled) "已开启" else "未开启"}  |  通知：$noticeText\n通话：${if (callPermission) "已授权" else "未授权"}  |  活动读取：${if (accessibilityEnabled) "已开启" else "未开启"}"
            // Green means the core notification path and optional live-activity
            // reader are both ready; do not show a fully-ready state prematurely.
            setTextColor(if (running && noticeEnabled && noticeConnected) 0xFF69F0AE.toInt() else 0xFFFFB74D.toInt())
        }
        positionButton?.text = if (isBottom) "当前位置：底部（点击切到顶部）" else "当前位置：顶部（点击切到底部）"
    }

    private fun buildScreenOnce() {
        val scroll = ScrollView(this).apply {
            setBackgroundColor(0xFF0B1018.toInt())
            clipToPadding = false
        }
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
        addFull(label("$deviceSubtitle · 纯黑哑光灵动岛", 13f, 0xFF9FB8D8.toInt()))
        addFull(label("运行与权限状态", 17f))
        statusLabel = label("", 12f, 0xFFFFB74D.toInt()).also(::addFull)

        addFull(button("1. 开启无障碍窗口服务（必需）") {
            if (!isAccessibilityServiceEnabled()) startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            else Toast.makeText(this, "无障碍窗口服务已开启", Toast.LENGTH_SHORT).show()
        })
        addFull(button("2. 开启通知和媒体读取权限") {
            startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        })
        addFull(button("4. 配置音乐 / 外卖 / 打车 / 导航应用白名单") { showActivityAllowlistDialog() })
        addFull(label("实时活动隐私控制", 17f))
        addFull(CheckBox(this).apply {
            text = "允许读取白名单应用的实时活动信息"
            setTextColor(0xFFEAF3FF.toInt())
            isChecked = prefs.getBoolean(ActivityReaderPrivacyPolicy.PREF_ENABLED, true)
            setOnCheckedChangeListener { _, enabled ->
                prefs.edit().putBoolean(ActivityReaderPrivacyPolicy.PREF_ENABLED, enabled).apply()
                if (!enabled) LiveActivityStore.clear()
                Toast.makeText(
                    this@MainActivity,
                    if (enabled) "已恢复实时活动读取" else "已暂停读取并清除当前活动缓存",
                    Toast.LENGTH_SHORT
                ).show()
            }
        })
        addFull(label("暂停只影响音乐 / 外卖 / 打车 / 导航活动读取；胶囊窗口、通知接收和通知队列保持运行。", 12f, 0xFF8A9AB0.toInt()))
        addFull(button("立即清除当前实时活动缓存") {
            LiveActivityStore.clear()
            Toast.makeText(this, "当前实时活动缓存已清除", Toast.LENGTH_SHORT).show()
        })
        addFull(label("通知自动展开", 17f))
        addFull(CheckBox(this).apply {
            text = "启用白名单通知自动展开"
            setTextColor(0xFFEAF3FF.toInt())
            isChecked = prefs.getBoolean("auto_expand_notifications_enabled", true)
            setOnCheckedChangeListener { _, enabled ->
                prefs.edit().putBoolean("auto_expand_notifications_enabled", enabled).apply()
                Toast.makeText(
                    this@MainActivity,
                    if (enabled) "已启用通知自动展开" else "已暂停通知自动展开；仍可手动展开胶囊",
                    Toast.LENGTH_SHORT
                ).show()
            }
        })
        addFull(label("关闭此开关只暂停自动展开，不影响通知接收、通知队列或手动点击胶囊。", 12f, 0xFF8A9AB0.toInt()))
        addFull(label("通知来源过滤", 17f))
        addFull(button("设置不显示通知的应用") { showHiddenNotificationAppsDialog() })
        addFull(label("隐藏只影响 DynamicGlass 胶囊，不会清除或关闭 Android 系统通知。", 12f, 0xFF8A9AB0.toInt()))
        addFull(button("设置通知自动展开的应用") { showAutoExpandDialog() })
        addFull(button("3. 授权通话状态识别（仅状态，不读取号码）") {
            if (checkSelfPermission(Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED) {
                Toast.makeText(this, "通话状态权限已开启", Toast.LENGTH_SHORT).show()
                notifyServiceRefresh()
            } else {
                requestPermissions(arrayOf(Manifest.permission.READ_PHONE_STATE), 1002)
            }
        })
        addFull(button("启动灵动岛服务") {
            if (!isAccessibilityServiceEnabled()) {
                Toast.makeText(this, "请先在系统无障碍设置中开启 Dynamic Glass 胶囊窗口与活动读取服务", Toast.LENGTH_LONG).show()
            } else try {
                val intent = Intent(this, IslandService::class.java)
                if (Build.VERSION.SDK_INT >= 26) startForegroundService(intent) else startService(intent)
                startPollingServiceStatus()
            } catch (e: Exception) {
                Toast.makeText(this, "启动失败：${e.message}", Toast.LENGTH_LONG).show()
            }
        })
        addFull(button("停止灵动岛服务") {
            uiHandler.removeCallbacks(verifyStartRunnable)
            startVerifyAttempts = 0
            stopService(Intent(this, IslandService::class.java))
            Toast.makeText(this, "已请求停止灵动岛服务", Toast.LENGTH_SHORT).show()
            scheduleStatusRefresh(250L)
        })

        addFull(label("外观与位置", 17f))
        addFull(label("顶部胶囊水平位置：固定居中对齐前置摄像头"))
        addFull(label("顶部垂直微调 (dp)"))
        addSeek(root, "island_offset_y_dp", 0, 0, 36)
        addFull(label("收起胶囊宽度 (dp)"))
        addSeek(root, "width_dp", 132, 120, 220)
        addFull(label("收起胶囊高度 (dp)"))
        addSeek(root, "capsule_height_dp", 38, 32, 52)
        addFull(label("弹窗宽度 (dp)"))
        addSeek(root, "popup_width_dp", 296, 220, 340)
        addFull(label("普通弹窗高度 (dp)"))
        addSeek(root, "popup_height_dp", 132, 82, 220)
        addFull(label("音乐弹窗宽度 (dp)"))
        addSeek(root, "media_expanded_width_dp", 248, 220, 290)
        addFull(label("音乐弹窗高度 (dp)"))
        addSeek(root, "media_expanded_height_dp", 238, 180, 260)
        addFull(label("弹窗圆角 (dp) · 数值越大越圆"))
        addSeek(root, "popup_radius_dp", 28, 8, 40)
        addFull(label("展开/收起动画速度 (%) · 数值越大越快"))
        addSeek(root, "animation_speed_percent", 100, 60, 160)
        addFull(label("通知入场动画速度 (%) · 数值越大越快"))
        addSeek(root, "notification_animation_speed_percent", 100, 60, 160)
        positionButton = null

        addFull(label("支持与下载", 17f))
        addFull(button("用户反馈与功能建议") { SupportCenter.showFeedback(this) })
        addFull(button("应用下载与版本更新") { SupportCenter.showDownloads(this) })

        addFull(label("提示：胶囊窗口由无障碍服务承载，不需要单独授权普通悬浮窗；外屏仍受 One UI 窗口策略限制。",
            12f, 0xFF8A9AB0.toInt()))
        scroll.addView(root)
        setContentView(scroll)
        // Android 15+ enforces edge-to-edge for modern target SDKs. Reserve
        // system-bar space explicitly so the first and last controls remain usable.
        scroll.setOnApplyWindowInsetsListener { _, insets ->
            @Suppress("DEPRECATION")
            val topInset = if (Build.VERSION.SDK_INT >= 30) {
                insets.getInsets(android.view.WindowInsets.Type.statusBars()).top
            } else insets.systemWindowInsetTop
            @Suppress("DEPRECATION")
            val bottomInset = if (Build.VERSION.SDK_INT >= 30) {
                insets.getInsets(android.view.WindowInsets.Type.navigationBars()).bottom
            } else insets.systemWindowInsetBottom
            root.setPadding(dp(18), dp(24) + topInset, dp(18), dp(32) + bottomInset)
            insets
        }
        scroll.requestApplyInsets()
    }

    private fun isAccessibilityServiceEnabled(): Boolean {
        return try {
            val enabled = Settings.Secure.getString(contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
            val target = ComponentName(this, DynamicGlassAccessibilityService::class.java).flattenToString()
            enabled.split(':').any { it.equals(target, ignoreCase = true) }
        } catch (_: Exception) { false }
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

    private fun installedLaunchableApps(): List<ActivityAppEntry> {
        val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return packageManager.queryIntentActivities(launcherIntent, 0)
            .mapNotNull { resolve ->
                val packageName = resolve.activityInfo?.packageName ?: return@mapNotNull null
                if (packageName == applicationInfo.packageName) return@mapNotNull null
                val label = try {
                    resolve.loadLabel(packageManager).toString().trim()
                } catch (_: Exception) {
                    packageName
                }
                if (label.isBlank()) return@mapNotNull null
                ActivityAppEntry(label, packageName, "应用")
            }
            .distinctBy { it.packageName }
            .sortedBy { it.label.lowercase() }
    }

    private fun showHiddenNotificationAppsDialog() {
        val apps = installedLaunchableApps()
        val hidden = prefs.getStringSet("hidden_notification_packages", emptySet())
            ?.toMutableSet() ?: mutableSetOf()
        val checks = apps.map { app ->
            CheckBox(this).apply {
                text = app.label
                isChecked = app.packageName in hidden
                setOnCheckedChangeListener { _, checked ->
                    if (checked) hidden.add(app.packageName) else hidden.remove(app.packageName)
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
            .setTitle("隐藏通知来源（勾选后不显示）")
            .setMessage("默认显示所有应用通知。勾选应用后，其通知不会进入 DynamicGlass 胶囊；系统通知本身不受影响。")
            .setView(scroll)
            .setNegativeButton("取消", null)
            .setPositiveButton("保存") { _, _ ->
                prefs.edit().putStringSet("hidden_notification_packages", hidden.toSet()).apply()
                NotificationAccessService.refreshActiveNotifications()
                Toast.makeText(this, "通知显示过滤规则已保存", Toast.LENGTH_SHORT).show()
            }
            .show()
    }

    private fun showAutoExpandDialog() {
        // The activity-reader allowlist is intentionally curated, but notification
        // auto-expand should work with any installed app that has a launcher entry.
        val apps = installedLaunchableApps()
        val selected = prefs.getStringSet("auto_expand_notification_packages", emptySet())
            ?.toMutableSet() ?: mutableSetOf()
        val checks = apps.map { app ->
            CheckBox(this).apply {
                text = app.label
                isChecked = app.packageName in selected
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
            .setTitle("自动展开通知应用（" + apps.size + "）")
            .setMessage("列出设备上有桌面启动入口的已安装应用。勾选后，该应用发布新通知时自动展开胶囊；不会改变系统通知。")
            .setView(scroll)
            .setNegativeButton("取消", null)
            .setPositiveButton("保存") { _, _ ->
                prefs.edit().putStringSet("auto_expand_notification_packages", selected.toSet()).apply()
                Toast.makeText(this, "自动展开应用已保存", Toast.LENGTH_SHORT).show()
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
