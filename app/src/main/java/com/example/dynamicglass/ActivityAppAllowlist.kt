package com.example.dynamicglass

import android.content.Context

data class ActivityAppEntry(val label: String, val packageName: String, val categoryLabel: String)

object ActivityAppAllowlist {
    private const val PREF_KEY = "activity_reader_allowed_packages"
    val apps = listOf(
        ActivityAppEntry("Spotify", "com.spotify.music", "音乐"),
        ActivityAppEntry("网易云音乐", "com.netease.cloudmusic", "音乐"),
        ActivityAppEntry("QQ音乐", "com.tencent.qqmusic", "音乐"),
        ActivityAppEntry("美团", "com.sankuai.meituan", "外卖"),
        ActivityAppEntry("淘宝 / 淘宝闪购", "com.taobao.taobao", "外卖"),
        ActivityAppEntry("滴滴出行", "com.sdu.didi.psnger", "打车"),
        ActivityAppEntry("高德地图 / 高德打车", "com.autonavi.minimap", "打车 / 导航"),
        ActivityAppEntry("百度地图", "com.baidu.BaiduMap", "导航"),
        ActivityAppEntry("Google Maps", "com.google.android.apps.maps", "导航")
    )
    fun getSelected(context: Context): Set<String> =
        context.getSharedPreferences(GlassTheme.PREFS_NAME, Context.MODE_PRIVATE)
            .getStringSet(PREF_KEY, apps.map { it.packageName }.toSet())?.toSet() ?: emptySet()
    fun saveSelected(context: Context, packages: Set<String>) {
        context.getSharedPreferences(GlassTheme.PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putStringSet(PREF_KEY, packages.toSet()).apply()
    }
    fun isAllowed(context: Context, packageName: String): Boolean =
        packageName in getSelected(context) && apps.any { it.packageName == packageName }
}
