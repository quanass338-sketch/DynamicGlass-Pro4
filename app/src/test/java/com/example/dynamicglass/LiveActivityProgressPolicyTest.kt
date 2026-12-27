package com.example.dynamicglass

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LiveActivityProgressPolicyTest {
    @Test fun deliveryStagesMapToOrderedMilestones() {
        assertEquals(0, LiveActivityProgressPolicy.step("外卖", "等待接单"))
        assertEquals(1, LiveActivityProgressPolicy.step("外卖", "商家备餐中"))
        assertEquals(2, LiveActivityProgressPolicy.step("外卖", "取餐中"))
        assertEquals(3, LiveActivityProgressPolicy.step("外卖", "骑手已接单"))
        assertEquals(4, LiveActivityProgressPolicy.step("外卖", "骑手配送中"))
        assertEquals(5, LiveActivityProgressPolicy.step("外卖", "即将送达"))
    }

    @Test fun rideStagesMapToOrderedMilestones() {
        assertEquals(0, LiveActivityProgressPolicy.step("打车", "等待司机接单"))
        assertEquals(1, LiveActivityProgressPolicy.step("打车", "司机接驾中"))
        assertEquals(2, LiveActivityProgressPolicy.step("打车", "司机已到达"))
        assertEquals(3, LiveActivityProgressPolicy.step("打车", "行程中"))
        assertEquals(4, LiveActivityProgressPolicy.step("打车", "行程已结束"))
    }

    @Test fun navigationDoesNotInventRouteCompletionPercentage() {
        assertNull(LiveActivityProgressPolicy.step("导航", "继续直行"))
        assertNull(LiveActivityProgressPolicy.segmentCount("导航"))
    }
}
