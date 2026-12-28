package com.example.dynamicglass

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Rect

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
    /** Loads the source app's launcher icon for the system activity card. */
    fun loadSourceAppIcon(context: Context, sourcePackage: String): Bitmap? {
        if (sourcePackage.isBlank()) return null
        val drawable = runCatching {
            context.packageManager.getApplicationIcon(sourcePackage)
        }.getOrNull() ?: return null

        val sourceWidth = drawable.intrinsicWidth.takeIf { it > 0 } ?: 96
        val sourceHeight = drawable.intrinsicHeight.takeIf { it > 0 } ?: 96
        val scale = minOf(1f, 128f / maxOf(sourceWidth, sourceHeight))
        val width = (sourceWidth * scale).toInt().coerceAtLeast(1)
        val height = (sourceHeight * scale).toInt().coerceAtLeast(1)
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val previousBounds = Rect(drawable.bounds)
        drawable.setBounds(0, 0, width, height)
        drawable.draw(canvas)
        drawable.bounds = previousBounds
        return bitmap
    }

}
