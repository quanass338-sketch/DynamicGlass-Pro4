package com.example.dynamicglass

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ActivityReaderPrivacyPolicyTest {
    @Test
    fun pauseAndAppAllowlistBothGateReading() {
        assertTrue(ActivityReaderPrivacyPolicy.shouldRead(true, true))
        assertFalse(ActivityReaderPrivacyPolicy.shouldRead(false, true))
        assertFalse(ActivityReaderPrivacyPolicy.shouldRead(true, false))
        assertFalse(ActivityReaderPrivacyPolicy.shouldRead(false, false))
    }

    @Test
    fun ordinaryActivityLabelsRemainAvailable() {
        assertTrue(ActivityReaderPrivacyPolicy.isSafeLabel("骑手正在配送"))
        assertTrue(ActivityReaderPrivacyPolicy.isSafeLabel("前方 300 米后右转"))
        assertTrue(ActivityReaderPrivacyPolicy.isSafeLabel("周杰伦 - 晴天"))
    }

    @Test
    fun passwordAndVerificationLabelsAreRejected() {
        assertFalse(ActivityReaderPrivacyPolicy.isSafeLabel("请输入登录密码"))
        assertFalse(ActivityReaderPrivacyPolicy.isSafeLabel("短信验证码 123456"))
        assertFalse(ActivityReaderPrivacyPolicy.isSafeLabel("Enter your one-time code"))
    }

    @Test
    fun directContactAndLongNumericSecretsAreRejected() {
        assertFalse(ActivityReaderPrivacyPolicy.isSafeLabel("联系电话 13812345678"))
        assertFalse(ActivityReaderPrivacyPolicy.isSafeLabel("alex@example.com"))
        assertFalse(ActivityReaderPrivacyPolicy.isSafeLabel("6222021234567890123"))
    }

    @Test
    fun blankAndOverlongLabelsAreRejected() {
        assertFalse(ActivityReaderPrivacyPolicy.isSafeLabel("   "))
        assertFalse(ActivityReaderPrivacyPolicy.isSafeLabel("x".repeat(121)))
    }
}
