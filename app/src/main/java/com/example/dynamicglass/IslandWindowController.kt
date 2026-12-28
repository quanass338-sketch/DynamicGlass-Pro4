package com.example.dynamicglass

import android.content.Context
import android.graphics.PixelFormat
import android.os.Build
import android.view.Gravity
import android.view.WindowManager

/**
 * Owns the AccessibilityService-backed island window from registration through
 * attach, recovery, position updates and teardown. It never falls back to a
 * regular application overlay.
 */
internal class IslandWindowController {
    @Volatile
    var view: IslandView? = null
        private set

    @Volatile
    var phase: IslandWindowPhase = IslandWindowPhase.DETACHED
        private set

    private var windowManager: WindowManager? = null
    private var owner: DynamicGlassAccessibilityService? = null
    private var params: WindowManager.LayoutParams? = null

    @Synchronized
    fun register(service: DynamicGlassAccessibilityService) {
        if (owner !== service && view != null) removeWindowInternal()
        owner = service
        windowManager = service.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        phase = IslandWindowLifecycle.afterRegister(view?.isAttachedToWindow == true)
    }

    @Synchronized
    fun attach(service: DynamicGlassAccessibilityService) {
        if (view?.isAttachedToWindow == true && owner === service) return

        if (owner !== service) {
            register(service)
        } else {
            removeWindowInternal()
        }

        val wm = service.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        windowManager = wm
        owner = service
        phase = IslandWindowLifecycle.afterRegister(false)

        val island = IslandView(service)
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED,
            PixelFormat.TRANSLUCENT
        ).apply {
            setTitle("DynamicGlass Pro 5.0 Accessibility Island")
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = (service.getSharedPreferences(GlassTheme.PREFS_NAME, Context.MODE_PRIVATE)
                .getInt("island_offset_y_dp", 0).coerceIn(0, 36) *
                service.resources.displayMetrics.density).toInt()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }

        // Publish the View only after addView succeeds. A failed attach leaves a
        // registered controller that can safely retry on the next lifecycle event.
        wm.addView(island, lp)
        params = lp
        view = island
        phase = IslandWindowLifecycle.afterAttach()
    }

    @Synchronized
    fun ensureAttached() {
        val service = owner ?: return
        if (!IslandWindowLifecycle.shouldAttach(
                hasOwner = true,
                isViewAttached = view?.isAttachedToWindow == true
            )
        ) return

        // A stale, detached View must not be reused as if it were a live window.
        removeWindowInternal()
        attach(service)
    }

    @Synchronized
    fun updatePosition() {
        val service = owner ?: return
        val wm = windowManager ?: return
        val lp = params ?: return
        val island = view ?: return
        lp.gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
        lp.y = (service.getSharedPreferences(GlassTheme.PREFS_NAME, Context.MODE_PRIVATE)
            .getInt("island_offset_y_dp", 0).coerceIn(0, 36) *
            service.resources.displayMetrics.density).toInt()
        runCatching { wm.updateViewLayout(island, lp) }
    }

    fun expandNotificationShade(): Boolean =
        owner?.expandNotificationShade() ?: false

    @Synchronized
    fun removeWindow() {
        removeWindowInternal()
    }

    @Synchronized
    fun detach() {
        removeWindowInternal()
        windowManager = null
        owner = null
        phase = IslandWindowLifecycle.afterDetach()
    }

    private fun removeWindowInternal() {
        val island = view
        if (island != null) {
            island.pauseAnimation()
            runCatching { windowManager?.removeView(island) }
        }
        view = null
        params = null
        phase = IslandWindowLifecycle.afterRemove(hasOwner = owner != null)
    }
}
