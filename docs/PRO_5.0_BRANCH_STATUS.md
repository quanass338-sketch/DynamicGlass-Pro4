# DynamicGlass Pro 5.0 — Branch Integration Notes

- Target branch: pro-5.0-dev
- Baseline: main (Pro 4.0 remains unchanged)
- Repository visibility: Public

## Integrated source

- GlassTheme.kt: four themes and centralized preference keys.
- NotificationStore.kt: thread-safe in-memory notification list, bounded to 15 entries, grouped adjacently by source package and recency, with listener updates, navigation, local hide and undo.
- QuickActionsHelper.kt: settings, clock, calendar, camera, and rear-flashlight actions; torch callback ownership is guarded.
- IslandView.kt: glass rendering, animated Aurora theme, notification cards, media controls, quick actions, safe width clamping, and touch-target validation.
- MainActivity.kt: permission/status display, theme selection, width setting, service start/stop, and refresh handling.
- IslandService.kt: foreground overlay lifecycle, lock-screen visibility handling, configuration refresh, and resource cleanup.
- MediaBridge.kt: centralized MediaController ownership, callback-generation checks, metadata/art updates, playback capabilities, safe position arithmetic, and transport controls.
- NotificationAccessService.kt: notification synchronization, active media-session attachment, extraction of up to two notification action buttons (including supported RemoteInput text-reply actions), and bounded 48×48 app small-icon snapshots for the capsule preview.
- BatteryStatusStore.kt: live battery percentage, charging state, temperature, voltage, best-effort power estimate, and OS-provided charge-time estimate.
- OtpDetector.kt: conservative offline OTP extraction that requires an explicit verification-code keyword.
- CallStateStore.kt: Android TelephonyCallback-based incoming/active/idle call-state observer; it does not read caller IDs, phone numbers, contacts, or call audio.
- IslandView.kt: notification detail mode is scoped to the selected notification key. Switching selection, removing/replacing the selected notice, receiving an OTP in its place, or activating the countdown exits detail mode and resets body pagination; same-key non-OTP refreshes preserve the detail view.
- IslandView.kt: an in-flight notification transition now tracks its incoming notification key. If a queue update removes or replaces that selection, the stale animation is cancelled and its visual snapshot is cleared; normal same-key content refreshes continue without interruption.
- NotificationStore.kt and IslandView.kt: queue navigation now returns outgoing/incoming items atomically, and the rendered notification row reads selected item, total count, and app-group position from one synchronized snapshot. This avoids mixing values from different queue revisions when notifications arrive during a transition.
- NotificationStore.kt and IslandView.kt: OTP codes are kept in the in-memory notification model and can be copied from the expanded capsule.
- IslandService.kt: lifecycle-safe battery broadcast and call-state observer registration/cleanup.
- IslandView.kt: battery state shown in the compact capsule and expanded capsule when higher-priority media/notification content is absent; incoming/active calls auto-expand the black capsule and collapse it when the call ends.
- AndroidManifest.xml: foreground-service declarations, optional flash feature, and package-visibility queries for quick-action intents.

## Build and validation status

The repository includes an Android CI workflow using JDK 17, Gradle 8.13, and Android SDK Platform 36. The earlier capsule UI commit passed GitHub Actions. The live-battery and notification RemoteInput integrations require their corresponding CI results before they can be called build-verified.

No physical-device test is claimed. In particular, Galaxy Z Flip5 cover-screen overlay behavior is controlled by Samsung One UI and is not guaranteed by a standard Android application overlay.

## Pro 5.0 implementation status

- Phase 1 baseline: black compact capsule, horizontal expanded capsule, notification preview/navigation, and MediaSession transport controls are present.
- Phase 2 progress: local notification swipe-to-hide and undo (does not dismiss the Android system notification), live battery/charging status, conservative OTP detection with one-tap copy, call-state detection with automatic capsule expansion, and up to two notification action pills are integrated. Call-state detection requires the user to grant READ_PHONE_STATE in app settings.
- Phase 3 progress: supported RemoteInput actions are exposed as reply pills; a focused reply dialog supports free-form text or predefined choices and sends results through the originating PendingIntent. Compatibility varies by notification app and must be validated on-device. Media playback UI now includes scaled album artwork, a live progress indicator, and tap-to-seek when the MediaSession exposes ACTION_SEEK_TO. Notification previews also render a small app icon when the notification supplies one, with a text-initial fallback. The notification queue keeps each app's notices adjacent, ordered by the latest activity of each app group, and shows the current position within that app group. Expanded notification previews now slide horizontally on swipe and previous/next controls; the short transition is cancelled when the view detaches. Incoming or refreshed notifications preserve the currently selected item by notification key when it still exists, preventing the preview from jumping back to the newest item on every queue update. The expanded capsule can switch a notification preview into a taller capsule-shaped detail mode showing app/time, title, and body on separate lines; tapping the preview again collapses it. This is an in-memory view state and does not change or dismiss the system notification. Long notification bodies are wrapped to the available capsule width and paged two lines at a time with vertical swipes inside the detail region; these gestures do not trigger the hide-preview action. The vertical paging hit area and wrapping width now share the same trailing-control reservation, preventing swipes from starting in the action/page-control area or leaving the visible text edge outside the gesture region.
- Countdown timer: configurable from the main screen, monotonic elapsedRealtime-based live timing, compact/expanded capsule display, pause/resume and reset controls. Timer state and its wall-clock deadline are persisted; it is restored after process recreation and device reboot. An inexact allow-while-idle AlarmManager event triggers a completion notification without requiring exact-alarm access. Delivery can be delayed by Doze/OEM power management; notifications require POST_NOTIFICATIONS on Android 13+ and may be disabled by the user.
- Capsule morph transition: compact-to-expanded and expanded-to-compact transitions animate width and height over 260 ms with a coordinated content cross-fade; the drawing is clipped to the black capsule bounds during the transition. This is a view-level animation and does not change Android system notification behavior.
- Notification transition: switching between queued notices uses a 220 ms two-layer transition. The previously selected notice is retained as a lightweight outgoing visual snapshot while the newly selected notice slides in and fades up; the snapshot is released when the transition ends or the view detaches. The system notification itself is not changed. The outgoing layer retains the source app icon when available, and tap actions are temporarily gated during the transition so a tap cannot accidentally activate a control belonging to a changing notice; horizontal swipes can still interrupt the animation.
- Activity priority scheduler: resolves compact-capsule content in the order call, countdown, active media, OTP, notification, paused media, battery, idle. During a call, the expanded primary row switches to call status and media transport/seek hit targets are suppressed; the notification/timer secondary row remains available.
- Not yet implemented: system-level notification dismissal/undo, OTP delete/undo, caller identity and accept/reject controls (not exposed by the minimal call-state permission), stopwatch, navigation/progress adapters, idle widgets, backup/restore, and notification filtering controls.
- Device verification remains outstanding on Galaxy Z Flip5 inner and cover displays.

## Known limitations to validate

1. Test the foreground service under Android 14–16 and current OEM background restrictions.
2. Test notification access revocation/reconnection and media-session changes.
3. Test flashlight contention with the camera app.
4. Test width and position behavior across rotations, fold/unfold transitions, and display-density changes.
5. Verify the APK artifact from the actual CI run before distributing it.
