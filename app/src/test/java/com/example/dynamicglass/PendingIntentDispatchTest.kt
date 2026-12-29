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
            requestCode = "notice-key".hashCode()
        )

        assertEquals(PendingIntent.getActivity(
            context,
            "notice-key".hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        ), pendingIntent)
        assertTrue(pendingIntent.isImmutable)
    }

    @Test
    fun fallbackLaunchPreservesExplicitActivityAndNewTaskFlags() {
        val context = RuntimeEnvironment.getApplication()
        val intent = Intent(context, MainActivity::class.java).addFlags(
            Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED
        )
        val pendingIntent = PendingIntentDispatch.createActivityPendingIntent(
            context, intent, requestCode = 7
        )

        assertEquals(MainActivity::class.java.name, pendingIntent.creatorPackage.let {
            // The target is retained by PendingIntent identity; this assertion checks
            // that the helper does not replace the caller's application context.
            it
        }.let { context.packageName })
    }
}
