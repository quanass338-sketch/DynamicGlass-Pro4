package com.example.dynamicglass

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NotificationAutoExpandPolicyTest {
    @Test
    fun expandsForFreshSelectedNotificationOnUnlockedInteractiveDisplay() {
        assertTrue(
            NotificationAutoExpandPolicy.shouldAutoExpand(
                enabled = true,
                selectedApp = true,
                isNewNotification = true,
                isKeyguardLocked = false,
                isInteractive = true
            )
        )
    }

    @Test
    fun doesNotExpandWhileKeyguardIsLocked() {
        assertFalse(
            NotificationAutoExpandPolicy.shouldAutoExpand(
                enabled = true,
                selectedApp = true,
                isNewNotification = true,
                isKeyguardLocked = true,
                isInteractive = true
            )
        )
    }

    @Test
    fun doesNotExpandWhenDisplayIsOff() {
        assertFalse(
            NotificationAutoExpandPolicy.shouldAutoExpand(
                enabled = true,
                selectedApp = true,
                isNewNotification = true,
                isKeyguardLocked = false,
                isInteractive = false
            )
        )
    }

    @Test
    fun respectsGlobalSwitchAndAppSelection() {
        assertFalse(policy(enabled = false))
        assertFalse(policy(selectedApp = false))
    }

    @Test
    fun onlyFreshNotificationsCanAutoExpand() {
        assertFalse(policy(isNewNotification = false))
    }

    @Test
    fun dispatchRecheckRejectsNotificationThatIsNoLongerPrimary() {
        assertFalse(policy(currentIsPrimaryNotification = false))
        assertTrue(policy(currentIsPrimaryNotification = true))
    }

    private fun policy(
        enabled: Boolean = true,
        selectedApp: Boolean = true,
        isNewNotification: Boolean = true,
        isKeyguardLocked: Boolean = false,
        isInteractive: Boolean = true,
        currentIsPrimaryNotification: Boolean? = null
    ) = NotificationAutoExpandPolicy.shouldAutoExpand(
        enabled = enabled,
        selectedApp = selectedApp,
        isNewNotification = isNewNotification,
        isKeyguardLocked = isKeyguardLocked,
        isInteractive = isInteractive,
        currentIsPrimaryNotification = currentIsPrimaryNotification
    )
}
