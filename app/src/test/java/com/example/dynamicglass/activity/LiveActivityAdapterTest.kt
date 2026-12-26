package com.example.dynamicglass.activity

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveActivityAdapterTest {
    @Test
    fun foodDeliveryAdapterMatchesOnlySupportedProviders() {
        assertTrue(FoodDeliveryActivityAdapter.supports("com.sankuai.meituan"))
        assertTrue(FoodDeliveryActivityAdapter.supports("com.taobao.taobao"))
        assertFalse(FoodDeliveryActivityAdapter.supports("com.example.other"))
    }

    @Test
    fun foodDeliveryProgressUsesMostAdvancedMatchingStage() {
        assertEquals(
            "已送达",
            FoodDeliveryActivityAdapter.resolveStage("骑手配送中，订单已完成配送")
        )
        assertEquals(
            "骑手配送中",
            FoodDeliveryActivityAdapter.resolveStage("商家已接单，骑手配送中")
        )
        assertEquals(
            "商家备餐中",
            FoodDeliveryActivityAdapter.resolveStage("商家已接单，正在备餐")
        )
        assertEquals(null, FoodDeliveryActivityAdapter.resolveStage("订单状态正在更新"))
    }

    @Test
    fun rideAdapterRecognizesPickupAndTripStages() {
        assertTrue(RideActivityAdapter.supports("com.sdu.didi.psnger"))
        assertEquals("司机已到达", RideActivityAdapter.resolveStage("司机已到达，请上车"))
        assertEquals("行程中", RideActivityAdapter.resolveStage("已上车，前往目的地"))
        assertEquals("行程已结束", RideActivityAdapter.resolveStage("已到达目的地，请支付车费"))
        assertEquals(null, RideActivityAdapter.resolveStage("正在刷新"))
    }

    @Test
    fun navigationAdapterRecognizesTurnsAndDistanceFallback() {
        assertTrue(NavigationActivityAdapter.supports("com.autonavi.minimap"))
        assertTrue(NavigationActivityAdapter.supports("com.baidu.BaiduMap"))
        assertTrue(NavigationActivityAdapter.supports("com.google.android.apps.maps"))
        assertEquals("即将右转", NavigationActivityAdapter.resolveStage("前方 300 米右转"))
        assertEquals("请掉头", NavigationActivityAdapter.resolveStage("前方请调头"))
        assertEquals("导航中", NavigationActivityAdapter.resolveStage("前方 1.2 公里"))
        assertEquals(null, NavigationActivityAdapter.resolveStage("路线信息暂不可用"))
    }
}
