# DynamicGlass Pro 5.0 — Branch Integration Notes

- Target branch: pro-5.0-dev
- Baseline: main (Pro 4.0 remains unchanged)
- Repository visibility: Public

## Integrated source

- GlassTheme.kt: four themes and centralized preference keys.
- NotificationStore.kt: thread-safe in-memory notification list, bounded to 15 entries, with listener updates and navigation.
- QuickActionsHelper.kt: settings, clock, calendar, camera, and rear-flashlight actions; torch callback ownership is guarded.
- IslandView.kt: glass rendering, animated Aurora theme, notification cards, media controls, quick actions, safe width clamping, and touch-target validation.
- MainActivity.kt: permission/status display, theme selection, width setting, service start/stop, and refresh handling.
- IslandService.kt: foreground overlay lifecycle, lock-screen visibility handling, configuration refresh, and resource cleanup.
- MediaBridge.kt: centralized MediaController ownership, callback-generation checks, metadata/art updates, playback capabilities, safe position arithmetic, and transport controls.
- NotificationAccessService.kt: notification synchronization and active media-session attachment.
- AndroidManifest.xml: foreground-service declarations, optional flash feature, and package-visibility queries for quick-action intents.

## Build and validation status

The repository includes an Android CI workflow using JDK 17, Gradle 8.13, and Android SDK Platform 36. A successful GitHub Actions run is required before calling this branch build-verified.

No physical-device test is claimed. In particular, Galaxy Z Flip5 cover-screen overlay behavior is controlled by Samsung One UI and is not guaranteed by a standard Android application overlay.

## Known limitations to validate

1. Test the foreground service under Android 14–16 and current OEM background restrictions.
2. Test notification access revocation/reconnection and media-session changes.
3. Test flashlight contention with the camera app.
4. Test width and position behavior across rotations, fold/unfold transitions, and display-density changes.
5. Verify the APK artifact from the actual CI run before distributing it.
