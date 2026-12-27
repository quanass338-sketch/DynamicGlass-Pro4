package com.example.dynamicglass

/** Converts noisy accessibility labels into short, category-specific island content. */
data class LiveActivityContent(
    val headline: String,
    val detail: String,
    val status: String
)

object LiveActivityParser {
    private val noise = Regex(
        "^(播放|暂停|上一首|下一首|更多|搜索|返回|关闭|分享|收藏|音乐|外卖|打车|导航|订单详情|打开应用|查看详情)$",
        RegexOption.IGNORE_CASE
    )
    private val distancePattern = Regex("\\d+(?:\\.\\d+)?\\s*(?:米|公里|m|km)", RegexOption.IGNORE_CASE)
    private val platePattern = Regex("[京津沪渝冀豫云辽黑湘皖鲁新苏浙赣鄂桂甘晋蒙陕吉闽贵粤青藏川宁琼][A-Z][A-Z0-9]{4,6}", RegexOption.IGNORE_CASE)

    /**
     * Accessibility trees contain large amounts of ordinary page text. Only
     * accept category-specific status signals; app membership alone is not
     * evidence that a live activity is running.
     */
    fun isActionable(category: String, raw: String): Boolean {
        val value = raw.trim()
        if (value.isBlank()) return false
        return when {
            category.contains("外卖") -> Regex(
                "骑手|配送中|正在配送|预计.{0,12}(送达|到达)|已送达|商家已接单|等待骑手|取餐中|待取餐|订单已完成|订单已取消|退款成功|订单关闭",
                RegexOption.IGNORE_CASE
            ).containsMatchIn(value)
            category.contains("打车") && category.contains("导航") -> hasNavigationInstruction(value) || Regex("司机|上车点|行程中|已接单|等待上车|车牌|预计.{0,10}到达|行程结束|订单已结束|订单已完成|已取消|已到达目的地|已支付", RegexOption.IGNORE_CASE).containsMatchIn(value)
            category.contains("导航") -> hasNavigationInstruction(value) || Regex("导航结束|行程结束|已取消", RegexOption.IGNORE_CASE).containsMatchIn(value)
            category.contains("打车") -> Regex(
                "司机|上车点|行程中|已接单|等待上车|车牌|车牌号|预计.{0,10}到达|行程结束|订单已结束|订单已完成|已取消|已到达目的地|已支付",
                RegexOption.IGNORE_CASE
            ).containsMatchIn(value)
            // Music playback metadata/control is primarily supplied by MediaSession.
            // Accessibility text is accepted only when it explicitly states playback.
            category.contains("音乐") -> Regex(
                "正在播放|播放中|已暂停|暂停播放|正在聆听|now playing|currently playing",
                RegexOption.IGNORE_CASE
            ).containsMatchIn(value)
            else -> false
        }
    }

    /** A terminal signal is shown briefly, then the island releases the slot. */
    fun isTerminal(category: String, raw: String): Boolean {
        val value = raw.trim()
        if (value.isBlank()) return false
        return when {
            category.contains("外卖") -> Regex(
                "已送达|订单已完成|订单已取消|已取消|退款成功|订单关闭",
                RegexOption.IGNORE_CASE
            ).containsMatchIn(value)
            category.contains("打车") && category.contains("导航") -> Regex(
                "到达目的地|已到达目的地|导航结束|行程结束|订单已结束|订单已完成|已取消|已支付",
                RegexOption.IGNORE_CASE
            ).containsMatchIn(value)
            category.contains("导航") -> Regex(
                "到达目的地|已到达目的地|导航结束|行程结束|已取消",
                RegexOption.IGNORE_CASE
            ).containsMatchIn(value)
            category.contains("打车") -> Regex(
                "行程结束|订单已结束|订单已完成|已取消|行程已取消|已到达目的地|已支付",
                RegexOption.IGNORE_CASE
            ).containsMatchIn(value)
            else -> false
        }
    }

    fun parse(category: String, raw: String): LiveActivityContent {
        val tokens = raw.split(Regex("[·|\\n\\r]+"))
            .flatMap { part -> part.split(Regex("(?<=[。；])|(?=[。；])")) }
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
        val candidates = tokens.filterNot { it.matches(Regex(".*(正在播放|已暂停|播放中|歌曲|专辑).*")) }
        val title = candidates.firstOrNull() ?: "正在播放"
        val artist = candidates.getOrNull(1) ?: "音乐播放中"
        return LiveActivityContent(title.take(36), artist.take(48), "播放中")
    }

    private fun parseDelivery(tokens: List<String>, all: String): LiveActivityContent {
        val status = find(all, listOf(
            "预计.{0,12}(送达|到达)", "骑手.{0,18}", "正在配送", "配送中", "已送达",
            "商家已接单", "等待骑手", "取餐中", "待取餐", "订单已完成", "骑手已接单"
        ))
        val merchant = tokens.firstOrNull {
            !it.contains(Regex("配送|送达|骑手|订单|分钟|预计|取餐|接单"))
        }
        return LiveActivityContent(
            (status ?: "订单配送中").take(36),
            (merchant ?: tokens.firstOrNull().orEmpty().ifBlank { "配送状态更新" }).take(48),
            status ?: "配送中"
        )
    }

    private fun parseRide(tokens: List<String>, all: String): LiveActivityContent {
        val plate = platePattern.find(all)?.value
        val driver = find(all, listOf("司机[:：]\\s*[^·]{1,16}"))
            ?.replace(Regex("^司机[:：]\\s*", RegexOption.IGNORE_CASE), "")
            ?.replace(platePattern, "")
            ?.replace(Regex("[（()）]"), "")
            ?.trim()
            ?.takeIf { it.isNotBlank() && it.length <= 16 }
        val status = find(all, listOf(
            "正在前往.{0,16}", "前往上车点", "已到达上车点", "行程中", "已接单",
            "预计.{0,10}到达", "等待上车", "司机已接单", "司机正在赶来"
        ))
        val detail = listOfNotNull(driver, plate).distinct().joinToString(" · ")
            .ifBlank { tokens.firstOrNull { distancePattern.containsMatchIn(it) } ?: "行程状态更新" }
        return LiveActivityContent(
            (status ?: "行程进行中").take(36),
            detail.take(48),
            status ?: "行程中"
        )
    }

    private fun hasNavigationInstruction(text: String): Boolean =
        Regex("(?:前方)?(?:\\d+(?:\\.\\d+)?\\s*)?(?:米|公里)?(?:后)?(?:直行|左转|右转|靠左|靠右|掉头|进入环岛|驶出高速)|距离目的地|到达目的地|剩余.{0,8}(?:米|公里)", RegexOption.IGNORE_CASE)
            .containsMatchIn(text)

    private fun parseNavigation(tokens: List<String>, all: String): LiveActivityContent {
        val instruction = find(all, listOf(
            "(?:前方)?(?:\\d+(?:\\.\\d+)?\\s*)?(?:米|公里)?(?:后)?(?:直行|左转|右转|靠左|靠右|掉头|进入环岛|驶出高速)",
            "距离目的地.{0,16}", "到达目的地.{0,10}", "剩余.{0,12}(?:米|公里)"
        ))
        val distance = tokens.firstOrNull { distancePattern.containsMatchIn(it) }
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
