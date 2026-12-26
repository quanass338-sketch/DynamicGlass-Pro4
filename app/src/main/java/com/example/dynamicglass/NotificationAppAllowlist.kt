package com.example.dynamicglass

import android.content.Context
import android.content.Intent

data class NotificationAppEntry(val label: String, val packageName: String)

internal fun isNotificationPackageAllowed(
    packageName: String,
    selectionConfigured: Boolean,
    selectedPackages: Set<String>
): Boolean = !selectionConfigured || packageName in selectedPackages

/**
 * Independent notification filter. Until the user saves a selection, all apps
 * retain the existing behavior. The activity-reader allowlist is not modified.
 */
object NotificationAppAllowlist {
    private const val PREF_KEY = "notification_allowed_packages"
    private const val CONFIGURED_KEY = "notification_allowlist_configured"

    fun getApps(context: Context): List<NotificationAppEntry> {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return context.packageManager.queryIntentActivities(intent, 0)
            .mapNotNull { info ->
                val appInfo = info.activityInfo?.applicationInfo ?: return@mapNotNull null
                val packageName = appInfo.packageName
                if (packageName == context.packageName) return@mapNotNull null
                val label = runCatching {
                    context.packageManager.getApplicationLabel(appInfo).toString()
                }.getOrDefault(packageName)
                NotificationAppEntry(label, packageName)
            }
            .distinctBy { it.packageName }
            .sortedBy { it.label.lowercase() }
    }

    fun getSelected(context: Context, availablePackages: Set<String>): Set<String> {
        val prefs = context.getSharedPreferences(GlassTheme.PREFS_NAME, Context.MODE_PRIVATE)
        if (!prefs.getBoolean(CONFIGURED_KEY, false)) return availablePackages
        return prefs.getStringSet(PREF_KEY, emptySet())?.toSet().orEmpty()
            .intersect(availablePackages)
    }

    fun saveSelected(context: Context, packages: Set<String>) {
        context.getSharedPreferences(GlassTheme.PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putStringSet(PREF_KEY, packages.toSet())
            .putBoolean(CONFIGURED_KEY, true)
            .apply()
    }

    fun isAllowed(context: Context, packageName: String): Boolean {
        val prefs = context.getSharedPreferences(GlassTheme.PREFS_NAME, Context.MODE_PRIVATE)
        val configured = prefs.getBoolean(CONFIGURED_KEY, false)
        val selected = prefs.getStringSet(PREF_KEY, emptySet())?.toSet().orEmpty()
        return isNotificationPackageAllowed(packageName, configured, selected)
    }
}
