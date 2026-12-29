package com.example.dynamicglass

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NotificationFilterPolicyTest {
    @Test
    fun showsPackagesNotInHiddenSetByDefault() {
        assertFalse(NotificationFilterPolicy.shouldIgnore(
            "com.example.chat", "com.example.dynamicglass", emptySet()
        ))
    }

    @Test
    fun hidesSelectedPackages() {
        assertTrue(NotificationFilterPolicy.shouldIgnore(
            "com.example.chat", "com.example.dynamicglass", setOf("com.example.chat")
        ))
    }

    @Test
    fun alwaysHidesTheOwnPackage() {
        assertTrue(NotificationFilterPolicy.shouldIgnore(
            "com.example.dynamicglass", "com.example.dynamicglass", emptySet()
        ))
    }

    @Test
    fun rejectsBlankPackageNames() {
        assertTrue(NotificationFilterPolicy.shouldIgnore(
            "  ", "com.example.dynamicglass", emptySet()
        ))
    }
}
