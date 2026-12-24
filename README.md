# DynamicGlass Pro 5.0

Android 12–16 floating-island overlay with glass themes, multi-notification browsing, active media-session controls, and quick actions.

## Features

- Four visual themes: Ice Blue, Violet, Aurora (animated), and Dark.
- Expandable/collapsible island with screen-width-aware sizing.
- Notification listener integration with a bounded 15-item in-memory list.
- MediaSession integration for title, artist, playback state, play/pause, previous/next, and seek controls where supported by the media app.
- Quick actions for system settings, clock, calendar, camera, and rear flashlight.
- Top/bottom placement and configurable base width.
- Foreground service notification and screen-lock animation pause.
- GitHub Actions debug APK build.

## Requirements

- Android Studio with Android SDK Platform 36
- JDK 17
- Android 12 or later (minSdk 31)
- User-granted "Display over other apps" permission

## Build

Use the checked-in launcher from the repository root:

```bash
./gradlew assembleDebug
```

On Windows, use `gradlew.bat assembleDebug`. The first invocation bootstraps Gradle 8.13 from the official distribution, verifies its published SHA-256 checksum, and generates the standard Gradle Wrapper files (including `gradle-wrapper.jar`). Subsequent invocations use the generated standard wrapper. Run `./gradlew --version` once before opening the project in Android Studio so the wrapper JAR exists for IDE sync. The debug APK is written to `app/build/outputs/apk/debug/app-debug.apk`.

The GitHub Actions workflow builds through `./gradlew` and uploads the artifact named `DynamicGlass-debug-apk`.

## First launch

1. Open Dynamic Glass.
2. Grant overlay permission.
3. Enable notification access if notification cards and media-session controls are required.
4. Return to the app and start the island service.
5. Expand the island to browse notifications, control compatible media sessions, or use quick actions.

Notification access is optional and sensitive. Android displays its own system permission screen; the app cannot grant this access itself.

## Platform limitations

- Standard Android application overlays are not guaranteed to appear on the Galaxy Z Flip5 cover screen. Samsung One UI controls cover-screen app behavior.
- Media controls depend on the active app exposing a compatible MediaSession and supported playback actions.
- Camera and flashlight operations can fail when hardware is unavailable or another app is using the camera.
- Android/OEM background-start restrictions may block boot-time service startup. The app does not bypass those restrictions.
- This repository integration has not been validated on a physical Galaxy Z Flip5. Test permissions, folding transitions, lock-screen behavior, and battery impact on-device before release.
