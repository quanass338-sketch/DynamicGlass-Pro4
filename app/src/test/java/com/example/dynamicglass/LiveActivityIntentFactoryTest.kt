package com.example.dynamicglass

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
class LiveActivityIntentFactoryTest {
    @Test
    fun fallsBackToDynamicGlassWhenSourceAppCannotBeResolved() {
        val context = RuntimeEnvironment.getApplication()
        val intent = LiveActivityIntentFactory.create(context, "com.example.missing.source")

        assertEquals(MainActivity::class.java.name, intent.component?.className)
        assertTrue(intent.flags and Intent.FLAG_ACTIVITY_NEW_TASK != 0)
        assertTrue(intent.flags and Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED != 0)
    }

    @Test
    fun blankSourcePackageUsesSafeFallback() {
        val context = RuntimeEnvironment.getApplication()
        val intent = LiveActivityIntentFactory.create(context, "")

        assertEquals(MainActivity::class.java.name, intent.component?.className)
    }
    @Test
    fun missingSourcePackageHasNoLargeIconFallback() {
        val context = RuntimeEnvironment.getApplication()
        val icon = LiveActivityIntentFactory.loadSourceAppIcon(context, "com.example.missing.source")
        assertEquals(null, icon)
    }

    @Test
    fun blankSourcePackageHasNoLargeIcon() {
        val context = RuntimeEnvironment.getApplication()
        val icon = LiveActivityIntentFactory.loadSourceAppIcon(context, "")
        assertEquals(null, icon)
    }

}
