package com.example.dynamicglass

import android.app.ActivityOptions
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build

/**
 * Sends notification PendingIntents only from an explicit user interaction.
 *
 * Android 14+ requires the sender to opt in before its BAL privilege can be
 * considered. On API 36+, use the narrower allow-if-visible mode; older
 * supported releases use ALLOWED because the narrower mode is not available.
 */
internal object PendingIntentDispatch {
    /** Wraps a launcher intent so Android's PendingIntent BAL opt-in also applies to fallback launches. */
    fun createActivityPendingIntent(
        context: Context,
        intent: Intent,
        requestCode: Int,
        identity: String
    ): PendingIntent {
        // Request codes are 32-bit hashes and can collide. Intent identifiers
        // participate in PendingIntent identity, preserving the full notification key.
        intent.setIdentifier("dynamicglass.notification:$identity")
        return PendingIntent.getActivity(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    fun send(
        context: Context,
        pendingIntent: PendingIntent,
        fillInIntent: Intent? = null
    ) {
        val mode = PendingIntentBackgroundLaunchPolicy.modeFor(Build.VERSION.SDK_INT)
        if (mode == null) {
            if (fillInIntent == null) {
                pendingIntent.send()
            } else {
                pendingIntent.send(context, 0, fillInIntent)
            }
            return
        }

        val options = ActivityOptions.makeBasic()
            .setPendingIntentBackgroundActivityStartMode(mode)
            .toBundle()

        if (fillInIntent == null) {
            pendingIntent.send(options)
        } else {
            pendingIntent.send(context, 0, fillInIntent, null, null, null, options)
        }
    }
}

internal object PendingIntentBackgroundLaunchPolicy {
    fun modeFor(sdkInt: Int): Int? = when {
        sdkInt < Build.VERSION_CODES.UPSIDE_DOWN_CAKE -> null
        sdkInt >= Build.VERSION_CODES.BAKLAVA ->
            ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOW_IF_VISIBLE
        else -> ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED
    }
}
