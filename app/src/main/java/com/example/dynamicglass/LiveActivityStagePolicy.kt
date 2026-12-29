package com.example.dynamicglass

/**
 * Maps observed activity text to a conservative presentation stage.
 * This policy never invents progress: unmatched text remains UNKNOWN.
 */
enum class LiveActivityStage {
    UNKNOWN,
    DELIVERY_PREPARING,
    DELIVERY_PICKUP,
    DELIVERY_IN_TRANSIT,
    DELIVERY_COMPLETED,
    DELIVERY_CANCELLED,
    RIDE_WAITING,
    RIDE_ASSIGNED,
    RIDE_DRIVER_ARRIVED,
    RIDE_IN_TRIP,
    RIDE_COMPLETED,
    RIDE_CANCELLED,
    NAVIGATING,
    NAVIGATION_TURN,
    NAVIGATION_ARRIVED
}

object LiveActivityStageTransitionPolicy {
    fun shouldAnimate(previous: LiveActivityStage, current: LiveActivityStage): Boolean =
        previous != LiveActivityStage.UNKNOWN &&
            current != LiveActivityStage.UNKNOWN &&
            previous != current

    fun shouldAnimateForActivity(
        previousActivityKey: String?,
        currentActivityKey: String,
        isPrimaryPanel: Boolean,
        previous: LiveActivityStage,
        current: LiveActivityStage
    ): Boolean = isPrimaryPanel &&
        !previousActivityKey.isNullOrBlank() &&
        previousActivityKey == currentActivityKey &&
        shouldAnimate(previous, current)
}

object LiveActivityStagePolicy {
    fun classify(category: String, headline: String, detail: String = "", status: String = ""): LiveActivityStage {
        val text = "$headline · $detail · $status".lowercase()
        val isRide = category.contains("打车")
        val isNavigation = category.contains("导航")
        val isDelivery = category.contains("外卖")

        if (isDelivery) {
            return when {
                containsAny(text, "订单已取消", "订单取消", "已取消", "商家取消", "骑手取消") ->
                    LiveActivityStage.DELIVERY_CANCELLED
                containsAny(text, "已送达", "订单已完成", "退款成功", "订单关闭") ->
                    LiveActivityStage.DELIVERY_COMPLETED
                containsAny(text, "正在配送", "配送中", "骑手正在", "骑手已取货", "已取餐", "骑手已出发") ->
                    LiveActivityStage.DELIVERY_IN_TRANSIT
                containsAny(text, "取餐中", "待取餐", "等待取餐", "到店取货", "商家出餐", "已到店") ->
                    LiveActivityStage.DELIVERY_PICKUP
                containsAny(text, "商家已接单", "等待骑手", "骑手已接单", "备餐中", "制作中", "订单已接") ->
                    LiveActivityStage.DELIVERY_PREPARING
                else -> LiveActivityStage.UNKNOWN
            }
        }

        if (isRide && isNavigation) {
            // Explicit terminal navigation text takes precedence over route cues;
            // arrival messages often contain no distance or turn instruction.
            if (containsAny(text, "到达目的地", "已到达目的地", "导航结束")) {
                return LiveActivityStage.NAVIGATION_ARRIVED
            }
            if (containsAny(text, "前方", "左转", "右转", "靠左", "靠右", "掉头", "剩余", "距离目的地", "导航中")) {
                return if (containsAny(text, "左转", "右转", "靠左", "靠右", "掉头", "直行", "进入环岛", "驶出高速")) {
                    LiveActivityStage.NAVIGATION_TURN
                } else LiveActivityStage.NAVIGATING
            }
        }

        if (isRide) {
            return when {
                containsAny(text, "订单已取消", "行程取消", "已取消", "司机取消") ->
                    LiveActivityStage.RIDE_CANCELLED
                containsAny(text, "行程结束", "订单已结束", "订单已完成", "已支付", "已到达目的地") ->
                    LiveActivityStage.RIDE_COMPLETED
                containsAny(text, "行程中", "正在行驶", "开始行程", "已上车", "前往目的地") ->
                    LiveActivityStage.RIDE_IN_TRIP
                containsAny(text, "已到达上车点", "司机已到达", "司机到达", "车辆已到达") ->
                    LiveActivityStage.RIDE_DRIVER_ARRIVED
                containsAny(text, "司机已接单", "已接单", "司机正在赶来", "正在前往上车点", "前往上车点") ->
                    LiveActivityStage.RIDE_ASSIGNED
                containsAny(text, "等待接单", "正在呼叫", "等待司机", "等待上车") ->
                    LiveActivityStage.RIDE_WAITING
                else -> LiveActivityStage.UNKNOWN
            }
        }

        if (isNavigation) {
            return when {
                containsAny(text, "到达目的地", "已到达目的地", "导航结束") ->
                    LiveActivityStage.NAVIGATION_ARRIVED
                containsAny(text, "左转", "右转", "靠左", "靠右", "掉头", "直行", "进入环岛", "驶出高速") ->
                    LiveActivityStage.NAVIGATION_TURN
                containsAny(text, "剩余", "距离目的地", "导航中", "路线引导") ->
                    LiveActivityStage.NAVIGATING
                else -> LiveActivityStage.UNKNOWN
            }
        }
        return LiveActivityStage.UNKNOWN
    }

    fun shouldAnimate(stage: LiveActivityStage): Boolean = when (stage) {
        LiveActivityStage.DELIVERY_COMPLETED,
        LiveActivityStage.DELIVERY_CANCELLED,
        LiveActivityStage.RIDE_COMPLETED,
        LiveActivityStage.RIDE_CANCELLED,
        LiveActivityStage.NAVIGATION_ARRIVED,
        LiveActivityStage.UNKNOWN -> false
        else -> true
    }

    private fun containsAny(text: String, vararg terms: String): Boolean =
        terms.any(text::contains)
}
