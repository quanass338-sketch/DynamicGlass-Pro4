package com.example.dynamicglass

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class LiveActivityFormatterTest {
    private fun snapshot(
        packageName: String,
        category: String,
        text: String,
        isForegroundContext: Boolean = true
    ) = LiveActivityStore.Snapshot(
        packageName, category, text, System.currentTimeMillis(), isForegroundContext
    )

    @Test
    fun statusTextUpdatesKeepTheSameAnimationIdentity() {
        val first = snapshot("com.sankuai.meituan", "外卖", "骑手已接单")
        val updated = snapshot("com.sankuai.meituan", "外卖", "骑手配送中")
        val otherApp = snapshot("com.sdu.didi.psnger", "打车", "司机接驾中")

        assertEquals(LiveActivityFormatter.animationIdentity(first), LiveActivityFormatter.animationIdentity(updated))
        assertTrue(LiveActivityFormatter.animationIdentity(first) != LiveActivityFormatter.animationIdentity(otherApp))
        assertEquals(null, LiveActivityFormatter.animationIdentity(null))
    }

    @Test
    fun recognizesFoodDeliveryProgress() {
        val result = LiveActivityFormatter.format(
            snapshot("com.sankuai.meituan", "外卖", "商家已接单 · 骑手配送中 · 预计 10 分钟送达")
        )
        assertEquals("外卖", result?.category)
        assertEquals("骑手配送中", result?.stage)
        assertTrue(result?.detail?.contains("预计") == true)
    }

    @Test
    fun recognizesRideHailingPickup() {
        val result = LiveActivityFormatter.format(
            snapshot("com.sdu.didi.psnger", "打车", "司机已到达，请上车")
        )
        assertEquals("打车", result?.category)
        assertEquals("司机已到达", result?.stage)
    }

    @Test
    fun recognizesNavigationTurnAndDistance() {
        val result = LiveActivityFormatter.format(
            snapshot("com.autonavi.minimap", "打车 / 导航", "前方 300 米右转，预计 5 分钟到达")
        )
        assertEquals("导航", result?.category)
        assertEquals("即将右转", result?.stage)
        assertTrue(result?.detail?.contains("300 米") == true)
        assertTrue(result?.detail?.contains("5 分钟") == true)
    }

    @Test
    fun mapsDeliveryAndRideStagesToDiscreteProgressWithoutInventingNavigationPercent() {
        assertEquals(20, LiveActivityFormatter.stageProgress("外卖", "商家备餐中"))
        assertEquals(75, LiveActivityFormatter.stageProgress("外卖", "骑手配送中"))
        assertEquals(90, LiveActivityFormatter.stageProgress("外卖", "即将送达"))
        assertEquals(30, LiveActivityFormatter.stageProgress("打车", "司机接驾中"))
        assertEquals(75, LiveActivityFormatter.stageProgress("打车", "行程中"))
        assertEquals(null, LiveActivityFormatter.stageProgress("导航", "即将右转"))
    }

    @Test
    fun keepsFallbackForUnrecognizedAppText() {
        val result = LiveActivityFormatter.format(
            snapshot("com.sankuai.meituan", "外卖", "订单状态正在更新")
        )
        assertEquals("订单更新", result?.stage)
    }

    @Test
    fun onlyRecognizedOngoingNavigationCanBePromoted() {
        assertEquals(true, LiveActivityFormatter.isOngoing(
            snapshot("com.autonavi.minimap", "导航", "前方 500 米右转")
        ))
        assertEquals(false, LiveActivityFormatter.isOngoing(
            snapshot("com.autonavi.minimap", "导航", "已到达目的地")
        ))
        assertEquals(false, LiveActivityFormatter.isOngoing(
            snapshot("com.autonavi.minimap", "导航", "欢迎使用高德地图")
        ))
    }

    @Test
    fun completedRideAndDeliveryAreNotPromoted() {
        assertEquals(true, LiveActivityFormatter.isOngoing(
            snapshot("com.sdu.didi.psnger", "打车", "司机已到达，请上车")
        ))
        assertEquals(false, LiveActivityFormatter.isOngoing(
            snapshot("com.sdu.didi.psnger", "打车", "行程已结束")
        ))
        assertEquals(true, LiveActivityFormatter.isOngoing(
            snapshot("com.sankuai.meituan", "外卖", "骑手正在配送")
        ))
        assertEquals(false, LiveActivityFormatter.isOngoing(
            snapshot("com.sankuai.meituan", "外卖", "订单已完成，已送达")
        ))
    }

    @Test
    fun notificationOnlyActivityIsNotPromotedUntilAppIsInForeground() {
        val notificationSnapshot = snapshot(
            "com.sankuai.meituan", "外卖", "骑手正在配送", isForegroundContext = false
        )
        val foregroundSnapshot = snapshot(
            "com.sankuai.meituan", "外卖", "骑手正在配送", isForegroundContext = true
        )
        assertEquals(false, LiveActivityFormatter.isOngoing(notificationSnapshot))
        assertEquals(true, LiveActivityFormatter.isOngoing(foregroundSnapshot))
    }

    @Test
    fun unknownAppsAndNullSnapshotsAreNotPromoted() {
        assertEquals(false, LiveActivityFormatter.isOngoing(
            snapshot("com.unknown.app", "导航", "正在导航")
        ))
        assertEquals(false, LiveActivityFormatter.isOngoing(null))
    }

}
