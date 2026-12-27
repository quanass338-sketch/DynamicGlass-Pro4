package com.example.dynamicglass

import org.junit.Assert.assertEquals
import org.junit.Test

class NotificationAnimationPolicyTest {
    @Test
    fun resolvesMessageFromAndroidNotificationCategory() {
        assertEquals(
            NotificationAnimationKind.MESSAGE,
            NotificationAnimationPolicy.resolve("com.example.chat", "msg")
        )
    }

    @Test
    fun resolvesCommonMessagingAppsEvenWithoutCategoryMetadata() {
        listOf(
            "com.tencent.mm",
            "com.tencent.mobileqq",
            "com.android.mms",
            "com.google.android.apps.messaging"
        ).forEach { packageName ->
            assertEquals(
                NotificationAnimationKind.MESSAGE,
                NotificationAnimationPolicy.resolve(packageName, null)
            )
        }
    }

    @Test
    fun resolvesKnownDeliveryAppsBeforeGenericCategory() {
        assertEquals(
            NotificationAnimationKind.DELIVERY,
            NotificationAnimationPolicy.resolve("com.sankuai.meituan", "msg")
        )
        assertEquals(
            NotificationAnimationKind.DELIVERY,
            NotificationAnimationPolicy.resolve("com.taobao.taobao", null)
        )
    }

    @Test
    fun resolvesKnownRideAndNavigationApps() {
        assertEquals(
            NotificationAnimationKind.RIDE,
            NotificationAnimationPolicy.resolve("com.sdu.didi.psnger", null)
        )
        assertEquals(
            NotificationAnimationKind.NAVIGATION,
            NotificationAnimationPolicy.resolve("com.autonavi.minimap", null)
        )
        assertEquals(
            NotificationAnimationKind.NAVIGATION,
            NotificationAnimationPolicy.resolve("com.baidu.BaiduMap", null)
        )
        assertEquals(
            NotificationAnimationKind.NAVIGATION,
            NotificationAnimationPolicy.resolve("com.google.android.apps.maps", null)
        )
    }

    @Test
    fun unknownNotificationsRemainGeneric() {
        assertEquals(
            NotificationAnimationKind.GENERIC,
            NotificationAnimationPolicy.resolve("com.example.unknown", "social")
        )
        assertEquals(
            NotificationAnimationKind.GENERIC,
            NotificationAnimationPolicy.resolve("com.example.unknown", null)
        )
    }
}
