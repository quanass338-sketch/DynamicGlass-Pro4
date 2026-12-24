package com.example.dynamicglass

/**
 * Conservative, on-device OTP extraction.
 * A numeric sequence is accepted only when the surrounding message contains
 * an explicit verification-code keyword, reducing accidental extraction of IDs.
 */
object OtpDetector {
    private val keywordRegex = Regex(
        "(验证码|校验码|动态码|短信码|verification\\s*code|one[- ]time\\s*password|\\bOTP\\b)",
        RegexOption.IGNORE_CASE
    )
    private val digitsRegex = Regex("(?<!\\d)(\\d(?:[ -]?\\d){3,7})(?!\\d)")

    fun extract(message: String): String? {
        if (message.isBlank() || !keywordRegex.containsMatchIn(message)) return null
        return digitsRegex.findAll(message)
            .map { it.groupValues[1].filter(Char::isDigit) }
            .firstOrNull { it.length in 4..8 }
    }
}
