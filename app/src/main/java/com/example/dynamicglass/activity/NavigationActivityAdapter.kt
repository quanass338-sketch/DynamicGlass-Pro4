package com.example.dynamicglass.activity

/** Amap, Baidu Maps, and Google Maps navigation status recognition. */
object NavigationActivityAdapter : LiveActivityAdapter {
    override val categoryLabel: String = "导航"

    override fun supports(packageName: String): Boolean =
        packageName == "com.autonavi.minimap" ||
            packageName == "com.baidu.BaiduMap" ||
            packageName == "com.google.android.apps.maps"

    override fun resolveStage(normalizedText: String): String? = when {
        hasAny(normalizedText, "到达目的地", "已到达目的地", "行程结束") -> "已到达"
        hasAny(normalizedText, "掉头", "请调头") -> "请掉头"
        hasAny(normalizedText, "左转") -> "即将左转"
        hasAny(normalizedText, "右转") -> "即将右转"
        hasAny(normalizedText, "靠左") -> "靠左行驶"
        hasAny(normalizedText, "靠右") -> "靠右行驶"
        hasAny(normalizedText, "直行", "继续沿") -> "继续直行"
        hasAny(normalizedText, "导航", "公里", "千米", "米", "km") ||
            Regex("\\d+(?:\\.\\d+)?\\s*(?:m|米)").containsMatchIn(normalizedText) -> "导航中"
        else -> null
    }
}
