package com.example.dynamicglass

import android.content.Context
import android.content.Intent
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.os.Handler
import android.os.Looper
import android.provider.AlarmClock
import android.provider.CalendarContract
import android.provider.MediaStore
import android.provider.Settings
import android.util.Log
import android.widget.Toast

object QuickActionsHelper {
    private const val TAG = "DynamicGlass-Quick"

    @Volatile private var torchEnabled = false
    @Volatile private var backFlashCameraId: String? = null
    @Volatile private var callbackRegistered = false
    @Volatile private var activeOwnerToken: Any? = null

    private var cameraManager: CameraManager? = null
    private var onTorchChangedListener: (() -> Unit)? = null
    private val mainHandler = Handler(Looper.getMainLooper())

    private val torchCallback = object : CameraManager.TorchCallback() {
        override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
            val targetId = backFlashCameraId ?: return
            if (cameraId != targetId) return
            torchEnabled = enabled
            if (activeOwnerToken != null) onTorchChangedListener?.invoke()
        }

        override fun onTorchModeUnavailable(cameraId: String) {
            val targetId = backFlashCameraId ?: return
            if (cameraId != targetId) return
            torchEnabled = false
            if (activeOwnerToken != null) onTorchChangedListener?.invoke()
        }
    }

    private fun getCameraManager(context: Context): CameraManager {
        cameraManager?.let { return it }
        return (context.applicationContext.getSystemService(Context.CAMERA_SERVICE) as CameraManager)
            .also { cameraManager = it }
    }

    @Synchronized
    fun registerTorchCallback(context: Context, owner: Any, onChanged: (() -> Unit)? = null) {
        activeOwnerToken = owner
        onTorchChangedListener = onChanged
        if (callbackRegistered) {
            onChanged?.invoke()
            return
        }
        try {
            val manager = getCameraManager(context)
            backFlashCameraId = findBackFlashCameraId(manager)
            if (backFlashCameraId == null) {
                torchEnabled = false
                onChanged?.invoke()
                return
            }
            manager.registerTorchCallback(torchCallback, mainHandler)
            callbackRegistered = true
        } catch (e: Exception) {
            callbackRegistered = false
            Log.w(TAG, "registerTorchCallback failed", e)
        }
    }

    @Synchronized
    fun unregisterTorchCallback(context: Context, owner: Any) {
        if (activeOwnerToken !== owner) return
        activeOwnerToken = null
        onTorchChangedListener = null
        if (!callbackRegistered) return
        try {
            val manager = cameraManager ?: getCameraManager(context)
            manager.unregisterTorchCallback(torchCallback)
            callbackRegistered = false
        } catch (e: Exception) {
            Log.w(TAG, "unregisterTorchCallback failed; keeping registered=true", e)
        }
    }

    fun openSettings(context: Context) {
        launchSafe(context, Intent(Settings.ACTION_SETTINGS), "无法打开系统设置")
    }

    fun openClock(context: Context) {
        launchSafe(context, Intent(AlarmClock.ACTION_SHOW_ALARMS), "未找到时钟应用")
    }

    fun openCalendar(context: Context) {
        val intent = Intent(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_APP_CALENDAR) }
        val fallback = Intent(Intent.ACTION_VIEW).setData(CalendarContract.CONTENT_URI)
        launchSafeWithFallback(context, intent, fallback, "未找到日历应用")
    }

    fun openCamera(context: Context) {
        launchSafe(context, Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA), "未找到相机应用")
    }

    fun toggleFlashlight(context: Context): Boolean {
        return try {
            val manager = getCameraManager(context)
            val cameraId = backFlashCameraId ?: findBackFlashCameraId(manager)
            if (cameraId == null) {
                torchEnabled = false
                onTorchChangedListener?.invoke()
                Toast.makeText(context, "当前设备不支持后置闪光灯", Toast.LENGTH_SHORT).show()
                return false
            }
            backFlashCameraId = cameraId
            manager.setTorchMode(cameraId, !torchEnabled)
            true
        } catch (e: Exception) {
            Log.w(TAG, "toggleFlashlight failed", e)
            onTorchChangedListener?.invoke()
            Toast.makeText(context, "手电筒不可用或被相机占用", Toast.LENGTH_SHORT).show()
            false
        }
    }

    fun isTorchEnabled(): Boolean = torchEnabled

    private fun findBackFlashCameraId(manager: CameraManager): String? {
        return try {
            manager.cameraIdList.firstOrNull { id ->
                val chars = manager.getCameraCharacteristics(id)
                chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true &&
                    chars.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK
            }
        } catch (e: Exception) {
            Log.w(TAG, "findBackFlashCameraId failed", e)
            null
        }
    }

    private fun launchSafe(context: Context, intent: Intent, errorMsg: String) {
        try {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
        } catch (e: Exception) {
            Log.w(TAG, "launchSafe failed: $errorMsg", e)
            Toast.makeText(context, errorMsg, Toast.LENGTH_SHORT).show()
        }
    }

    private fun launchSafeWithFallback(
        context: Context,
        primary: Intent,
        fallback: Intent,
        errorMsg: String
    ) {
        try {
            primary.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(primary)
        } catch (_: Exception) {
            launchSafe(context, fallback, errorMsg)
        }
    }
}
