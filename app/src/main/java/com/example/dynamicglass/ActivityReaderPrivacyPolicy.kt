package com.example.dynamicglass

/** Privacy gate and conservative label filter for accessibility-based live activity reading. */
object ActivityReaderPrivacyPolicy {
    const val PREF_ENABLED = "activity_reader_enabled"

    private val sensitiveMarker = Regex(
        "password|passcode|login password|verification code|one[- ]time code|security code|otp|cvv|cvc|验证码|短信码|动态码|支付密码|登录密码|银行卡|信用卡|安全码",
        RegexOption.IGNORE_CASE
    )
    private val phoneNumber = Regex("(?<!\\d)(?:\\+?86[- ]?)?1[3-9]\\d{9}(?!\\d)")
    private val longNumericSecret = Regex("(?<!\\d)\\d{13,19}(?!\\d)")
    private val emailAddress = Regex("[A-Z0-9._%+-]+@[A-Z0-9.-]+\\.[A-Z]{2,}", RegexOption.IGNORE_CASE)

    fun shouldRead(enabled: Boolean, packageAllowed: Boolean): Boolean =
        enabled && packageAllowed

    fun isSafeLabel(raw: String): Boolean {
        val value = raw.trim()
        if (value.isEmpty() || value.length > 120) return false
        if (sensitiveMarker.containsMatchIn(value)) return false
        if (phoneNumber.containsMatchIn(value) ||
            longNumericSecret.containsMatchIn(value) ||
            emailAddress.containsMatchIn(value)) return false
        return true
    }
}
