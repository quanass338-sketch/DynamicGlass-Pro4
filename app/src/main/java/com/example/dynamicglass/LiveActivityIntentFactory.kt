package com.example.dynamicglass

import android.content.Context
import android.content.Intent

/** Builds a safe tap target for a system Live Update owned by another app. */
internal object LiveActivityIntentFactory {
    fun create(context: Context, sourcePackage: String): Intent {
        val sourceLaunchIntent = if (sourcePackage.isBlank()) null else runCatching {
            context.packageManager.getLaunchIntentForPackage(sourcePackage)
        }.getOrNull()

        return (sourceLaunchIntent ?: Intent(context, MainActivity::class.java)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        }
    }
}
