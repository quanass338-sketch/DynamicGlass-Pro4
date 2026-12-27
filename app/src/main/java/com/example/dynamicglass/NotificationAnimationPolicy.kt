package com.example.dynamicglass

enum class NotificationAnimationKind {
    MESSAGE,
    DELIVERY,
    RIDE,
    NAVIGATION,
    GENERIC
}

/**
 * Resolves animation families from stable notification metadata.
 * Unknown applications/categories deliberately fall back to GENERIC.
 */
object NotificationAnimationPolicy {
    fun resolve(packageName: String, category: String?): NotificationAnimationKind {
        when (packageName) {
            "com.tencent.mm",
            "com.tencent.mobileqq",
            "com.android.mms",
            "com.google.android.apps.messaging" -> return NotificationAnimationKind.MESSAGE
            "com.sankuai.meituan", "com.taobao.taobao" -> return NotificationAnimationKind.DELIVERY
            "com.sdu.didi.psnger" -> return NotificationAnimationKind.RIDE
            "com.autonavi.minimap",
            "com.baidu.BaiduMap",
            "com.google.android.apps.maps" -> return NotificationAnimationKind.NAVIGATION
        }
        return when (category?.trim()?.lowercase()) {
            "msg", "message" -> NotificationAnimationKind.MESSAGE
            else -> NotificationAnimationKind.GENERIC
        }
    }
}
