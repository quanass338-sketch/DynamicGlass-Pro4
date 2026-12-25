package com.example.dynamicglass

/**
 * Converts allowlisted app accessibility labels into a small, app-specific
 * activity state. This is intentionally heuristic: app UI text varies by
 * region/version, so the original text is retained as a fallback/detail.
 */
data class LiveActivityPresentation(
    val category: String,
    val stage: String,
    val detail: String,
    val compactLabel: String
)

object LiveActivityFormatter {
    /** Stable identity for one activity session; changing status text must not replay its entry animation. */
    fun animationIdentity(snapshot: LiveActivityStore.Snapshot?): String? =
        snapshot?.let { "${it.packageName}|${it.category}" }

    fun format(snapshot: LiveActivityStore.Snapshot?): LiveActivityPresentation? {
        snapshot ?: return null
        val raw = snapshot.text.replace(Regex("\\s+"), " ").trim()
        if (raw.isBlank()) return null
        val text = raw.lowercase()
        val packageName = snapshot.packageName

        val stage = when {
            packageName == "com.sankuai.meituan" || packageName == "com.taobao.taobao" ->
                foodStage(text)
            packageName == "com.sdu.didi.psnger" ->
                rideStage(text)
            packageName == "com.autonavi.minimap" || packageName == "com.baidu.BaiduMap" ||
                packageName == "com.google.android.apps.maps" ->
                navigationStage(text)
            else -> null
        } ?: fallbackStage(snapshot.category, raw)

        val detail = when {
            snapshot.category.contains("导航") -> extractNavigationDetail(raw)
            else -> extractUsefulDetail(raw, stage)
        }
        val category = when {
            packageName == "com.sankuai.meituan" || packageName == "com.taobao.taobao" -> "外卖"
            packageName == "com.sdu.didi.psnger" -> "打车"
            packageName == "com.autonavi.minimap" || packageName == "com.baidu.BaiduMap" ||
                packageName == "com.google.android.apps.maps" -> "导航"
            else -> snapshot.category
        }
        return LiveActivityPresentation(category, stage, detail, "$category · $stage")
    }

    private fun foodStage(text: String): String? = when {
        hasAny(text, "已送达", "订单已完成", "已完成配送") -> "已送达"
        hasAny(text, "即将送达", "马上送达", "快到了", "即将到达") -> "即将送达"
        hasAny(text, "配送中", "正在配送", "骑手正在", "送往您") -> "骑手配送中"
        hasAny(text, "骑手已接单", "配送员已接单", "骑手接单") -> "骑手已接单"
        hasAny(text, "取餐中", "正在取餐", "取货中", "正在取货") -> "取餐中"
        hasAny(text, "制作中", "商家备餐", "正在备餐", "商家已接单") -> "商家备餐中"
        hasAny(text, "等待商家", "待接单", "等待接单") -> "等待接单"
        else -> null
    }

    private fun rideStage(text: String): String? = when {
        hasAny(text, "行程已结束", "到达目的地", "支付车费", "评价司机") -> "行程已结束"
        hasAny(text, "行程中", "正在行驶", "已上车", "前往目的地") -> "行程中"
        hasAny(text, "司机已到达", "司机到达", "请上车", "车辆已到") -> "司机已到达"
        hasAny(text, "司机已接单", "接驾中", "正在接驾", "司机接单") -> "司机接驾中"
        hasAny(text, "正在呼叫", "等待接单", "呼叫司机", "正在为您叫车") -> "等待司机接单"
        else -> null
    }

    private fun navigationStage(text: String): String? = when {
        hasAny(text, "到达目的地", "已到达目的地", "行程结束") -> "已到达"
        hasAny(text, "掉头", "请调头") -> "请掉头"
        hasAny(text, "左转") -> "即将左转"
        hasAny(text, "右转") -> "即将右转"
        hasAny(text, "靠左") -> "靠左行驶"
        hasAny(text, "靠右") -> "靠右行驶"
        hasAny(text, "直行", "继续沿") -> "继续直行"
        hasAny(text, "导航", "公里", "千米", "米", "km") || Regex("\\d+(?:\\.\\d+)?\\s*(?:m|米)").containsMatchIn(text) -> "导航中"
        else -> null
    }

    private fun fallbackStage(category: String, raw: String): String =
        when {
            category.contains("外卖") -> "订单更新"
            category.contains("打车") -> "行程更新"
            category.contains("导航") -> "导航更新"
            else -> raw.take(18)
        }

    private fun extractNavigationDetail(raw: String): String {
        val distance = Regex("(?i)\\d+(?:\\.\\d+)?\\s*(?:公里|千米|km|米|m)")
            .find(raw)?.value
        val eta = Regex("(?:预计|约)?\\s*\\d{1,3}\\s*分钟").find(raw)?.value
        return listOfNotNull(distance, eta).joinToString(" · ").ifBlank { raw.take(36) }
    }

    private fun extractUsefulDetail(raw: String, stage: String): String {
        val cleaned = raw.replace(stage, "").replace(Regex("\\s*[·|｜]\\s*"), " · ").trim(' ', '·', '|', '｜', ':', '：')
        return cleaned.takeIf { it.isNotBlank() }?.take(48) ?: raw.take(48)
    }

    private fun hasAny(text: String, vararg tokens: String): Boolean =
        tokens.any { text.contains(it.lowercase()) }
}
