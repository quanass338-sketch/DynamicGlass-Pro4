package com.example.dynamicglass.activity

/** Meituan and Taobao delivery status recognition. */
object FoodDeliveryActivityAdapter : LiveActivityAdapter {
    override val categoryLabel: String = "外卖"

    override fun supports(packageName: String): Boolean =
        packageName == "com.sankuai.meituan" || packageName == "com.taobao.taobao"

    override fun resolveStage(normalizedText: String): String? = when {
        hasAny(normalizedText, "已送达", "订单已完成", "已完成配送") -> "已送达"
        hasAny(normalizedText, "即将送达", "马上送达", "快到了", "即将到达") -> "即将送达"
        hasAny(normalizedText, "配送中", "正在配送", "骑手正在", "送往您") -> "骑手配送中"
        hasAny(normalizedText, "骑手已接单", "配送员已接单", "骑手接单") -> "骑手已接单"
        hasAny(normalizedText, "取餐中", "正在取餐", "取货中", "正在取货") -> "取餐中"
        hasAny(normalizedText, "制作中", "商家备餐", "正在备餐", "商家已接单") -> "商家备餐中"
        hasAny(normalizedText, "等待商家", "待接单", "等待接单") -> "等待接单"
        else -> null
    }
}
