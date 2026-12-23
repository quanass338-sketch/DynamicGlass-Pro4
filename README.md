# Dynamic Glass

A minimal Android 12–16 floating-island starter project, using a translucent ice-blue / violet glass look.

## Requirements
- Android Studio with Android SDK Platform 36
- JDK 17
- A physical Android device or emulator (Android 12–16)
- Allow "Display over other apps" for Dynamic Glass

## Build
1. Open this folder in Android Studio.
2. Let Gradle sync and install the requested SDK components.
3. Select Build > Build Bundle(s) / APK(s) > Build APK(s).
4. The debug APK is written to `app/build/outputs/apk/debug/app-debug.apk`.

Or from a terminal with Android SDK configured:
```bash
./gradlew assembleDebug
```

## First launch
1. Open Dynamic Glass.
2. Tap "Grant overlay permission" and enable "Allow display over other apps".
3. Optionally tap "Enable notification & media access" and enable Dynamic Glass in Android notification access settings to read notification/media metadata.
4. Return to the app and tap "Start Dynamic Glass".
5. Tap the island to expand/collapse it. Use the small action to dismiss it.

## Boot start
The app registers a `BOOT_COMPLETED` receiver and attempts to restart the overlay after reboot if the overlay permission was already granted. Android/OEM background-start rules vary; some devices may require enabling Auto-start / background activity in system settings. The app does not silently bypass those controls.

## Scope / limitations
- This is a working starter overlay, not a full replacement for Apple's Dynamic Island.
- Optional notification access can read active notification title/text and active media session metadata. Enable it from the app's "Enable notification & media access" button.
- Playback commands are sent to the active media session when the media app exposes a compatible MediaSession.
- Incoming-call UI and full notification history are not implemented. Notification access is sensitive; Android displays its own permission screen.
- Android requires explicit user-granted overlay permission. The overlay service runs as a foreground service with a persistent notification.
- Android 13+ notification permission is requested at runtime for the foreground-service notification.
- For release distribution, create a signed release build in Android Studio and test on each target OEM.

## Permissions
`SYSTEM_ALERT_WINDOW`, `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_SPECIAL_USE`, `POST_NOTIFICATIONS`, and `RECEIVE_BOOT_COMPLETED`.

## Pro 3 settings and call/notification display
- MainActivity provides width, opacity, animation-speed, and top/bottom placement settings.
- Notification listener stores the most recent notification title/text and a best-effort call-category indicator.
- Expanded island displays recent notification text, media metadata, battery level, and call-category notifications.
- Call detection is best-effort and depends on how each phone/dialer publishes call notifications. This is not a guaranteed incoming-call API or full call-screen replacement.
- Settings changes apply when the overlay is recreated; stop and start the overlay after changing position or width.
- Notification content is sensitive. Grant notification access only if you understand that the app can read posted notification contents.

## Pro 4 additions
- Media panel can display album art when the active media session exposes it.
- Media metadata includes track title/artist and duration; a progress track is drawn from the media session position.
- In the expanded media panel, tap the lower-left/right seek zones to seek backward/forward by 10 seconds, and tap the round control to play/pause.
- Swipe horizontally while expanded to switch between media, latest-notification/call-alert, and device-status panels.
- Album art and playback state depend on apps exposing MediaSession metadata. Some streaming apps or OEMs may not expose all fields.
- This remains a source project; build and test on target devices before distribution.
