package com.example.dynamicglass.activity

/** Didi ride-hailing status recognition. */
object RideActivityAdapter : LiveActivityAdapter {
    override val categoryLabel: String = "打车"

    override fun supports(packageName: String): Boolean =
        packageName == "com.sdu.didi.psnger"

    override fun resolveStage(normalizedText: String): String? = when {
        hasAny(normalizedText, "行程已结束", "到达目的地", "支付车费", "评价司机") -> "行程已结束"
        hasAny(normalizedText, "行程中", "正在行驶", "已上车", "前往目的地") -> "行程中"
        hasAny(normalizedText, "司机已到达", "司机到达", "请上车", "车辆已到") -> "司机已到达"
        hasAny(normalizedText, "司机已接单", "接驾中", "正在接驾", "司机接单") -> "司机接驾中"
        hasAny(normalizedText, "正在呼叫", "等待接单", "呼叫司机", "正在为您叫车") -> "等待司机接单"
        else -> null
    }
}
