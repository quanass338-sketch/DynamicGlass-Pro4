package com.example.dynamicglass

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log

class TimerAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != TimerStore.ACTION_FINISH) return
        try {
            TimerStore.onAlarm(context)
        } catch (e: Exception) {
            Log.e("DynamicGlass-Timer", "Failed to process countdown alarm", e)
        }
    }
}
