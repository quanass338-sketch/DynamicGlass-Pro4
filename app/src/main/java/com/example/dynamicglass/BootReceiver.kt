package com.example.dynamicglass

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        // Restore the persisted countdown even when overlay permission is absent.
        TimerStore.initialize(context)
        val enabledServices = android.provider.Settings.Secure.getString(
            context.contentResolver,
            android.provider.Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ).orEmpty()
        val serviceName = android.content.ComponentName(
            context, DynamicGlassAccessibilityService::class.java
        ).flattenToString()
        if (enabledServices.split(':').none { it.equals(serviceName, ignoreCase = true) }) return

        try {
            val service = Intent(context, IslandService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(service)
            } else {
                context.startService(service)
            }
        } catch (e: Exception) {
            // OEM background-start restrictions may prevent automatic startup.
            Log.w("DynamicGlass", "Boot auto-start was blocked by the system", e)
        }
    }
}
