package com.example.dynamicglass

import android.app.PendingIntent
import android.content.Intent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PendingIntentDispatchTest {
    @Test
    fun fallbackLaunchIsWrappedAsImmutableActivityPendingIntent() {
        val context = RuntimeEnvironment.getApplication()
        val intent = Intent(context, MainActivity::class.java)
        val pendingIntent = PendingIntentDispatch.createActivityPendingIntent(
            context,
            intent,
            requestCode = "notice-key".hashCode(),
            identity = "notice-key"
        )

        assertEquals(PendingIntent.getActivity(
            context,
            "notice-key".hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            ActivityOptions.makeBasic().toBundle()
        ), pendingIntent)
        assertTrue(pendingIntent.isImmutable)
    }

    @Test
    fun collidingNotificationKeyHashesStillCreateDistinctPendingIntents() {
        val context = RuntimeEnvironment.getApplication()
        val firstKey = "FB"
        val secondKey = "Ea"
        assertEquals(firstKey.hashCode(), secondKey.hashCode())

        val first = PendingIntentDispatch.createActivityPendingIntent(
            context,
            Intent(context, MainActivity::class.java),
            firstKey.hashCode(),
            firstKey
        )
        val second = PendingIntentDispatch.createActivityPendingIntent(
            context,
            Intent(context, MainActivity::class.java),
            secondKey.hashCode(),
            secondKey
        )

        org.junit.Assert.assertNotEquals(first, second)
    }

    @Test
    fun differentNotificationKeysCanUseIndependentFallbackPendingIntents() {
        val context = RuntimeEnvironment.getApplication()
        val intent = Intent(context, MainActivity::class.java)
        val first = PendingIntentDispatch.createActivityPendingIntent(context, intent, 101)
        val second = PendingIntentDispatch.createActivityPendingIntent(context, intent, 202)

        org.junit.Assert.assertNotEquals(first, second)
    }
}
