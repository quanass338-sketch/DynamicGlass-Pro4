package com.example.dynamicglass

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {
    private val prefs by lazy { getSharedPreferences("dynamic_glass_settings", MODE_PRIVATE) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildScreen()
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1001)
        }
    }

    private fun buildScreen() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(26, 42, 26, 28)
            setBackgroundColor(0xFF0D1020.toInt())
        }
        fun label(value: String, size: Float = 15f) = TextView(this).apply {
            text = value
            textSize = size
            setTextColor(0xFFEAF7FF.toInt())
            setPadding(0, 12, 0, 6)
        }
        fun button(value: String, action: () -> Unit) = Button(this).apply {
            text = value
            setOnClickListener { action() }
        }
        fun addFull(view: android.view.View) {
            root.addView(view, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(0, 5, 0, 5) })
        }

        addFull(label("Dynamic Glass Pro", 28f))
        addFull(label("冰蓝玻璃 · 紫色光晕 · Android 12–16"))
        addFull(button("授权悬浮窗权限") {
            if (!Settings.canDrawOverlays(this)) {
                startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            } else Toast.makeText(this, "悬浮窗权限已开启", Toast.LENGTH_SHORT).show()
        })
        addFull(button("开启通知和媒体访问") {
            startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        })
        addFull(button("启动灵动岛") {
            if (!Settings.canDrawOverlays(this)) {
                Toast.makeText(this, "请先授权悬浮窗权限", Toast.LENGTH_LONG).show()
            } else {
                val i = Intent(this, IslandService::class.java)
                if (Build.VERSION.SDK_INT >= 26) startForegroundService(i) else startService(i)
            }
        })
        addFull(button("关闭灵动岛") { stopService(Intent(this, IslandService::class.java)) })

        addFull(label("外观设置", 20f))
        addFull(label("胶囊宽度"))
        addSeek(root, "width_dp", 176, 150, 320)
        addFull(label("玻璃透明度"))
        addSeek(root, "opacity", 92, 35, 100)
        addFull(label("动画速度（数值越大越快）"))
        addSeek(root, "animation_speed", 260, 100, 700)
        addFull(label("显示位置"))
        addFull(button(if (prefs.getBoolean("bottom_position", false)) "当前位置：底部（点击切换顶部）" else "当前位置：顶部（点击切换底部）") {
            prefs.edit().putBoolean("bottom_position", !prefs.getBoolean("bottom_position", false)).apply()
            buildScreen()
        })
        addFull(label("提示：通知内容可能包含私人信息。请仅在信任设备上授予通知访问权限。", 12f))
        setContentView(root)
    }

    private fun addSeek(root: LinearLayout, key: String, default: Int, min: Int, max: Int) {
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val seek = SeekBar(this).apply {
            this.max = max - min
            progress = (prefs.getInt(key, default) - min).coerceIn(0, max - min)
        }
        val value = TextView(this).apply {
            setTextColor(0xFFBDEBFF.toInt())
            text = (seek.progress + min).toString()
            minWidth = 48
        }
        seek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar?, progress: Int, fromUser: Boolean) {
                val v = progress + min
                value.text = v.toString()
                if (fromUser) prefs.edit().putInt(key, v).apply()
            }
            override fun onStartTrackingTouch(sb: SeekBar?) {}
            override fun onStopTrackingTouch(sb: SeekBar?) {}
        })
        row.addView(seek, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        row.addView(value)
        root.addView(row, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ))
    }
}
