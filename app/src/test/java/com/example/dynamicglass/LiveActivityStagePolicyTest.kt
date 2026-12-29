package com.example.dynamicglass

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveActivityStagePolicyTest {
    @Test fun deliveryStagesAreClassifiedFromObservedStatus() {
        assertEquals(LiveActivityStage.DELIVERY_PREPARING,
            LiveActivityStagePolicy.classify("外卖", "商家已接单"))
        assertEquals(LiveActivityStage.DELIVERY_PICKUP,
            LiveActivityStagePolicy.classify("外卖", "待取餐"))
        assertEquals(LiveActivityStage.DELIVERY_IN_TRANSIT,
            LiveActivityStagePolicy.classify("外卖", "骑手正在配送"))
        assertEquals(LiveActivityStage.DELIVERY_COMPLETED,
            LiveActivityStagePolicy.classify("外卖", "已送达"))
        assertEquals(LiveActivityStage.DELIVERY_CANCELLED,
            LiveActivityStagePolicy.classify("外卖", "订单已取消"))
    }

    @Test fun rideStagesAreClassifiedWithoutGuessingUnknownProgress() {
        assertEquals(LiveActivityStage.RIDE_WAITING,
            LiveActivityStagePolicy.classify("打车", "等待司机接单"))
        assertEquals(LiveActivityStage.RIDE_ASSIGNED,
            LiveActivityStagePolicy.classify("打车", "司机正在赶来"))
        assertEquals(LiveActivityStage.RIDE_DRIVER_ARRIVED,
            LiveActivityStagePolicy.classify("打车", "司机已到达上车点"))
        assertEquals(LiveActivityStage.RIDE_IN_TRIP,
            LiveActivityStagePolicy.classify("打车", "行程中"))
        assertEquals(LiveActivityStage.RIDE_COMPLETED,
            LiveActivityStagePolicy.classify("打车", "行程结束"))
        assertEquals(LiveActivityStage.RIDE_CANCELLED,
            LiveActivityStagePolicy.classify("打车", "订单已取消"))
        assertEquals(LiveActivityStage.UNKNOWN,
            LiveActivityStagePolicy.classify("打车", "优惠活动 · 个人中心"))
    }

    @Test fun navigationStagesDistinguishRouteAndArrival() {
        assertEquals(LiveActivityStage.NAVIGATING,
            LiveActivityStagePolicy.classify("导航", "剩余 850 米"))
        assertEquals(LiveActivityStage.NAVIGATION_TURN,
            LiveActivityStagePolicy.classify("导航", "前方 300 米左转"))
        assertEquals(LiveActivityStage.NAVIGATION_ARRIVED,
            LiveActivityStagePolicy.classify("导航", "到达目的地"))
    }

    @Test fun combinedRideNavigationPrefersExplicitNavigationInstruction() {
        assertEquals(LiveActivityStage.NAVIGATION_TURN,
            LiveActivityStagePolicy.classify("打车 / 导航", "前方 200 米右转"))
        assertEquals(LiveActivityStage.RIDE_ASSIGNED,
            LiveActivityStagePolicy.classify("打车 / 导航", "司机正在赶来"))
        assertEquals(LiveActivityStage.NAVIGATION_ARRIVED,
            LiveActivityStagePolicy.classify("打车 / 导航", "到达目的地"))
        assertEquals(LiveActivityStage.RIDE_CANCELLED,
            LiveActivityStagePolicy.classify("打车 / 导航", "订单已取消"))
    }

    @Test fun stageChangesTriggerOneShotTransitionButUnknownDoesNot() {
        assertTrue(LiveActivityStageTransitionPolicy.shouldAnimate(
            LiveActivityStage.DELIVERY_PREPARING, LiveActivityStage.DELIVERY_PICKUP))
        assertTrue(LiveActivityStageTransitionPolicy.shouldAnimate(
            LiveActivityStage.RIDE_ASSIGNED, LiveActivityStage.RIDE_DRIVER_ARRIVED))
        assertFalse(LiveActivityStageTransitionPolicy.shouldAnimate(
            LiveActivityStage.DELIVERY_PICKUP, LiveActivityStage.DELIVERY_PICKUP))
        assertFalse(LiveActivityStageTransitionPolicy.shouldAnimate(
            LiveActivityStage.UNKNOWN, LiveActivityStage.RIDE_ASSIGNED))
        assertFalse(LiveActivityStageTransitionPolicy.shouldAnimate(
            LiveActivityStage.NAVIGATING, LiveActivityStage.UNKNOWN))
    }

    @Test fun stageTransitionRequiresSameSelectedActivityAndPrimaryPanel() {
        assertTrue(LiveActivityStageTransitionPolicy.shouldAnimateForActivity(
            "pkg|打车", "pkg|打车", true,
            LiveActivityStage.RIDE_ASSIGNED, LiveActivityStage.RIDE_IN_TRIP
        ))
        assertFalse(LiveActivityStageTransitionPolicy.shouldAnimateForActivity(
            "pkg-a|打车", "pkg-b|打车", true,
            LiveActivityStage.RIDE_ASSIGNED, LiveActivityStage.RIDE_IN_TRIP
        ))
        assertFalse(LiveActivityStageTransitionPolicy.shouldAnimateForActivity(
            "pkg|打车", "pkg|打车", false,
            LiveActivityStage.RIDE_ASSIGNED, LiveActivityStage.RIDE_IN_TRIP
        ))
        assertFalse(LiveActivityStageTransitionPolicy.shouldAnimateForActivity(
            null, "pkg|打车", true,
            LiveActivityStage.RIDE_ASSIGNED, LiveActivityStage.RIDE_IN_TRIP
        ))
    }

    @Test fun onlyActiveStagesKeepContinuousAnimationRunning() {
        assertTrue(LiveActivityStagePolicy.shouldAnimate(LiveActivityStage.DELIVERY_IN_TRANSIT))
        assertTrue(LiveActivityStagePolicy.shouldAnimate(LiveActivityStage.RIDE_DRIVER_ARRIVED))
        assertFalse(LiveActivityStagePolicy.shouldAnimate(LiveActivityStage.DELIVERY_COMPLETED))
        assertFalse(LiveActivityStagePolicy.shouldAnimate(LiveActivityStage.DELIVERY_CANCELLED))
        assertFalse(LiveActivityStagePolicy.shouldAnimate(LiveActivityStage.RIDE_CANCELLED))
        assertFalse(LiveActivityStagePolicy.shouldAnimate(LiveActivityStage.NAVIGATION_ARRIVED))
        assertFalse(LiveActivityStagePolicy.shouldAnimate(LiveActivityStage.UNKNOWN))
    }
}
