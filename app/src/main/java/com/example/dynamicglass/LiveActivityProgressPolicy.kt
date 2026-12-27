package com.example.dynamicglass

/**
 * Milestone position for activities whose provider exposes recognizable stages.
 * Values are ordinal steps, not percentages or estimates of real-world completion.
 */
object LiveActivityProgressPolicy {
    fun segmentCount(category: String): Int? = when {
        category.contains("外卖") -> 5
        category.contains("打车") -> 4
        else -> null
    }

    fun step(category: String, stage: String): Int? = when {
        category.contains("外卖") -> when {
            stage.contains("等待接单") -> 0
            stage.contains("备餐") -> 1
            stage.contains("取餐") -> 2
            stage.contains("骑手已接单") -> 3
            stage.contains("骑手配送中") -> 4
            stage.contains("即将送达") || stage.contains("已送达") -> 5
            else -> null
        }
        category.contains("打车") -> when {
            stage.contains("等待司机") -> 0
            stage.contains("接驾中") -> 1
            stage.contains("司机已到达") -> 2
            stage.contains("行程中") -> 3
            stage.contains("行程已结束") -> 4
            else -> null
        }
        else -> null
    }
}
