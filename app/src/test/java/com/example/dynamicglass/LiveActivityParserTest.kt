package com.example.dynamicglass

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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

    @Test fun parsesRideStatusDriverAndPlate() {
        val result = LiveActivityParser.parse("打车", "司机正在赶来 · 司机：张师傅 · 湘A12345")
        assertTrue(result.headline.contains("司机正在赶来"))
        assertTrue(result.detail.contains("张师傅"))
        assertTrue(result.detail.contains("湘A12345"))
    }

    @Test fun deliveryCompletionKeepsMerchantAsDetail() {
        val result = LiveActivityParser.parse("外卖", "订单已完成 · 茶颜悦色")
        assertEquals("订单已完成", result.headline)
        assertEquals("茶颜悦色", result.detail)
    }

    @Test fun rideDriverDetailOmitsFieldLabelAndKeepsEta() {
        val result = LiveActivityParser.parse("打车", "预计 5 分钟到达 · 司机:李师傅 · 粤B12345")
        assertTrue(result.headline.contains("预计 5 分钟到达"))
        assertEquals("李师傅 · 粤B12345", result.detail)
    }

    @Test fun deliveryEtaAndMerchantAreSeparated() {
        val result = LiveActivityParser.parse("外卖", "预计 20 分钟送达 · 茶颜悦色")
        assertTrue(result.headline.contains("预计 20 分钟送达"))
        assertEquals("茶颜悦色", result.detail)
    }

    @Test fun rideDriverAndPlateAreSeparatedWhenTheyShareOneToken() {
        val result = LiveActivityParser.parse("打车", "司机：李师傅（粤B12345） · 预计 5 分钟到达")
        assertEquals("李师傅 · 粤B12345", result.detail)
        assertTrue(result.headline.contains("预计 5 分钟到达"))
    }

    @Test fun rideStatusTextIsNotMistakenForDriverName() {
        val result = LiveActivityParser.parse("打车", "司机正在赶来 · 预计 5 分钟到达")
        assertEquals("行程状态更新", result.detail)
        assertTrue(result.headline.contains("预计 5 分钟到达"))
    }

    @Test fun musicFallbackIsStableForSparseLabels() {
        val result = LiveActivityParser.parse("音乐", "播放 · 暂停")
        assertEquals("正在播放", result.headline)
        assertEquals("音乐播放中", result.detail)
    }

    @Test fun rejectsOrdinaryDeliveryPageText() {
        assertFalse(LiveActivityParser.isActionable("外卖", "美团优选 · 我的订单 · 优惠券 · 地址管理"))
        assertFalse(LiveActivityParser.isActionable("外卖", "蜜雪冰城 · 杨枝甘露 · 立即下单"))
    }

    @Test fun acceptsDeliveryStatusSignals() {
        assertTrue(LiveActivityParser.isActionable("外卖", "骑手正在配送 · 蜜雪冰城"))
        assertTrue(LiveActivityParser.isActionable("外卖", "预计 20 分钟送达"))
    }

    @Test fun rejectsOrdinaryRideAndNavigationPages() {
        assertFalse(LiveActivityParser.isActionable("打车", "滴滴出行 · 个人中心 · 优惠活动"))
        assertFalse(LiveActivityParser.isActionable("导航", "地图 · 图层 · 搜索地点"))
    }

    @Test fun acceptsRideAndNavigationSignals() {
        assertTrue(LiveActivityParser.isActionable("打车", "司机正在赶来 · 湘A12345"))
        assertTrue(LiveActivityParser.isActionable("导航", "前方 300 米左转"))
    }

    @Test fun musicAccessibilityRequiresExplicitPlaybackState() {
        assertFalse(LiveActivityParser.isActionable("音乐", "推荐 · 排行榜 · 我的歌单"))
        assertTrue(LiveActivityParser.isActionable("音乐", "正在播放 · 晴天"))
    }

    @Test fun rejectsUnknownActivityCategories() {
        assertFalse(LiveActivityParser.isActionable("普通应用", "正在进行中 · 查看详情"))
    }
    @Test fun recognizesTerminalDeliveryStates() {
        assertTrue(LiveActivityParser.isActionable("外卖", "订单已完成"))
        assertTrue(LiveActivityParser.isTerminal("外卖", "订单已完成 · 茶颜悦色"))
        assertTrue(LiveActivityParser.isTerminal("外卖", "骑手已送达"))
    }

    @Test fun recognizesTerminalRideAndNavigationStates() {
        assertTrue(LiveActivityParser.isActionable("打车", "行程结束"))
        assertTrue(LiveActivityParser.isTerminal("打车", "行程结束 · 已支付"))
        assertTrue(LiveActivityParser.isActionable("导航", "到达目的地"))
        assertTrue(LiveActivityParser.isTerminal("导航", "到达目的地"))
    }

    @Test fun activeProgressIsNotTerminal() {
        assertFalse(LiveActivityParser.isTerminal("外卖", "骑手正在配送"))
        assertFalse(LiveActivityParser.isTerminal("打车", "司机正在赶来"))
        assertFalse(LiveActivityParser.isTerminal("导航", "前方 300 米左转"))
    }

    @Test fun combinedRideNavigationReleasesAfterTripCompletion() {
        assertTrue(LiveActivityParser.isActionable("打车 / 导航", "行程结束 · 已支付"))
        assertTrue(LiveActivityParser.isTerminal("打车 / 导航", "行程结束 · 已支付"))
    }

}
