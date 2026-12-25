package com.example.dynamicglass

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveActivityParserTest {
    @Test fun parsesNavigationTurnAndDistance() {
        val result = LiveActivityParser.parse("打车 / 导航", "前方 300 米左转 · 距离目的地 1.2 公里")
        assertTrue(result.headline.contains("左转"))
        assertTrue(result.detail.contains("300 米") || result.detail.contains("1.2 公里"))
    }

    @Test fun recognizesDistanceOnlyNavigation() {
        val result = LiveActivityParser.parse("打车 / 导航", "剩余 850 米 · 目的地")
        assertTrue(result.headline.contains("剩余 850 米"))
        assertTrue(result.detail.contains("目的地"))
    }

    @Test fun extractsDeliveryStatusWithoutTreatingStatusAsMerchant() {
        val result = LiveActivityParser.parse("外卖", "骑手正在配送 · 蜜雪冰城")
        assertTrue(result.headline.contains("骑手"))
        assertEquals("蜜雪冰城", result.detail)
    }

    @Test fun musicFallbackIsStableForSparseLabels() {
        val result = LiveActivityParser.parse("音乐", "播放 · 暂停")
        assertEquals("正在播放", result.headline)
        assertEquals("音乐播放中", result.detail)
    }
}
