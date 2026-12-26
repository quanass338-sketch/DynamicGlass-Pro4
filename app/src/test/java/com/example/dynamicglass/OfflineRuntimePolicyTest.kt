package com.example.dynamicglass

import android.Manifest
import android.content.pm.PackageManager
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class OfflineRuntimePolicyTest {

    @Test
    fun applicationDoesNotRequestInternetPermission() {
        val context = RuntimeEnvironment.getApplication()

        @Suppress("DEPRECATION")
        val packageInfo = context.packageManager.getPackageInfo(
            context.packageName,
            PackageManager.GET_PERMISSIONS
        )

        val requestedPermissions = packageInfo.requestedPermissions.orEmpty()
        assertFalse(
            "DynamicGlass must remain usable without network access",
            requestedPermissions.contains(Manifest.permission.INTERNET)
        )
    }
}
