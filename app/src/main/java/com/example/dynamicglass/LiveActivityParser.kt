package com.example.dynamicglass

/** Converts noisy accessibility labels into short, category-specific island content. */
data class LiveActivityContent(
    val headline: String,
    val detail: String,
    val status: String
)

object LiveActivityParser {
    private val noise = Regex("^(播放|暂停|上一首|下一首|更多|搜索|返回|关闭|分享|收藏|音乐|外卖|打车|导航|订单详情)$")

    fun parse(category: String, raw: String): LiveActivityContent {
        val tokens = raw.split(Regex("[·|\\n\\r]+"))
            .map { it.trim().replace(Regex("\\s+"), " ") }
            .filter { it.length in 2..72 && !noise.matches(it) }
            .distinct()
        val all = tokens.joinToString(" · ")

        return when {
            category.contains("音乐") -> parseMusic(tokens)
            category.contains("外卖") -> parseDelivery(tokens, all)
            category.contains("打车") && category.contains("导航") ->
                if (hasNavigationInstruction(all)) parseNavigation(tokens, all) else parseRide(tokens, all)
            category.contains("打车") -> parseRide(tokens, all)
            category.contains("导航") -> parseNavigation(tokens, all)
            else -> LiveActivityContent(tokens.firstOrNull() ?: "实时活动", tokens.getOrNull(1).orEmpty(), "进行中")
        }
    }

    private fun parseMusic(tokens: List<String>): LiveActivityContent {
        val title = tokens.firstOrNull() ?: "正在播放"
        val artist = tokens.getOrNull(1) ?: "音乐播放中"
        return LiveActivityContent(title.take(36), artist.take(48), "播放中")
    }

    private fun parseDelivery(tokens: List<String>, all: String): LiveActivityContent {
        val status = find(all, listOf(
            "预计.{0,10}(送达|到达)", "骑手.{0,14}", "正在配送", "配送中", "已送达",
            "商家已接单", "等待骑手", "取餐中", "待取餐", "订单已完成"
        ))
        val merchant = tokens.firstOrNull { !it.contains(Regex("配送|送达|骑手|订单|分钟")) }
        return LiveActivityContent(
            (status ?: "订单配送中").take(36),
            (merchant ?: tokens.getOrNull(1) ?: "配送状态更新").take(48),
            status ?: "配送中"
        )
    }

    private fun parseRide(tokens: List<String>, all: String): LiveActivityContent {
        val status = find(all, listOf(
            "司机.{0,16}", "车牌.{0,12}", "正在前往.{0,16}", "前往上车点", "已到达上车点",
            "行程中", "已接单", "预计.{0,10}到达", "等待上车"
        ))
        val detail = tokens.firstOrNull { it != status && (it.contains("分钟") || it.contains("公里") || it.contains("车") || it.contains("上车")) }
            ?: tokens.firstOrNull { it != status }
        return LiveActivityContent((status ?: "行程进行中").take(36), (detail ?: "行程状态更新").take(48), status ?: "行程中")
    }

    private fun hasNavigationInstruction(text: String): Boolean =
        Regex("(?:前方)?(?:\\d+(?:\\.\\d+)?\\s*)?(?:米|公里)?(?:后)?(?:直行|左转|右转|靠左|靠右|掉头|进入环岛|驶出高速)|距离目的地|到达目的地")
            .containsMatchIn(text)

    private fun parseNavigation(tokens: List<String>, all: String): LiveActivityContent {
        val instruction = find(all, listOf(
            "(?:前方)?(?:\\d+(?:\\.\\d+)?\\s*)?(?:米|公里)?(?:后)?(?:直行|左转|右转|靠左|靠右|掉头|进入环岛|驶出高速)",
            "距离目的地.{0,16}", "到达目的地.{0,10}"
        ))
        val distance = tokens.firstOrNull { it.contains(Regex("\\d+\\s*(米|公里|m|km)")) }
        val destination = tokens.firstOrNull { it.contains("目的地") || it.contains("终点") }
        val detail = listOfNotNull(distance, destination).distinct().joinToString(" · ")
            .ifBlank { tokens.firstOrNull { it != instruction }.orEmpty() }
        return LiveActivityContent(
            (instruction ?: "导航进行中").take(36),
            detail.ifBlank { "路线引导中" }.take(48),
            instruction ?: "导航中"
        )
    }

    private fun find(text: String, patterns: List<String>): String? {
        for (pattern in patterns) {
            val match = Regex(pattern, RegexOption.IGNORE_CASE).find(text)?.value?.trim()
            if (!match.isNullOrBlank()) return match
        }
        return null
    }
}
