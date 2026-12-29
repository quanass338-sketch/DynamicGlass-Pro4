package com.example.dynamicglass

import android.content.Context
import android.graphics.Color

enum class GlassTheme(
    val id: String,
    val displayName: String,
    val bgStartColor: Int,
    val bgEndColor: Int,
    val borderColor: Int,
    val textColor: Int,
    val subTextColor: Int,
    val accentColor: Int,
    val isAnimated: Boolean = false
) {
    ICE_BLUE(
        id = "ice_blue",
        displayName = "冰蓝强调色",
        bgStartColor = Color.argb(185, 16, 42, 72),
        bgEndColor = Color.argb(165, 28, 76, 120),
        borderColor = Color.argb(170, 130, 210, 255),
        textColor = Color.WHITE,
        subTextColor = Color.argb(215, 210, 240, 255),
        accentColor = Color.rgb(90, 200, 255)
    ),
    PURPLE(
        id = "purple",
        displayName = "紫罗兰强调色",
        bgStartColor = Color.argb(190, 46, 20, 74),
        bgEndColor = Color.argb(170, 92, 42, 138),
        borderColor = Color.argb(175, 200, 140, 255),
        textColor = Color.WHITE,
        subTextColor = Color.argb(215, 235, 210, 255),
        accentColor = Color.rgb(190, 130, 255)
    ),
    AURORA(
        id = "aurora",
        displayName = "极光动态效果",
        bgStartColor = Color.argb(195, 12, 58, 72),
        bgEndColor = Color.argb(185, 62, 32, 98),
        borderColor = Color.argb(180, 110, 245, 220),
        textColor = Color.WHITE,
        subTextColor = Color.argb(220, 215, 255, 245),
        accentColor = Color.rgb(80, 240, 200),
        isAnimated = true
    ),
    DARK(
        id = "dark",
        displayName = "深色模式",
        bgStartColor = Color.argb(220, 14, 16, 20),
        bgEndColor = Color.argb(215, 28, 30, 36),
        borderColor = Color.argb(110, 140, 150, 165),
        textColor = Color.rgb(240, 242, 245),
        subTextColor = Color.argb(195, 185, 195, 210),
        accentColor = Color.rgb(120, 175, 255)
    );

    companion object {
        const val PREFS_NAME = "dynamic_glass_settings"
        private const val KEY_THEME = "selected_theme"

        fun getCurrent(context: Context): GlassTheme {
            val id = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getString(KEY_THEME, ICE_BLUE.id)
            return entries.firstOrNull { it.id == id } ?: ICE_BLUE
        }

        fun setCurrent(context: Context, theme: GlassTheme) {
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_THEME, theme.id)
                .apply()
        }
    }
}
