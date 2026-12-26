# DynamicGlass Pro 6.0 — Development Roadmap

## Branch baseline

- Development branch: `pro-6.0-dev`
- Stable integration baseline: `main` after the Pro 5.0 merge
- Pro 5.0 merge commit: `3059dc8885e88fed3e3571a2897ef56071f53ba37b4584bcd92ae997b46c82f9`
- Rule: do not rewrite or destabilize the Pro 5.0 baseline; all 6.0 work stays on this branch until validated.

## Product direction

Pro 6.0 is an evolution of the compact, camera-aware black capsule, not a notification-card replacement. Keep the core experience local and usable without an internet connection. Network access must not be required for rendering, notification handling, media controls, gesture recognition, or local activity state.

Public DynamicSpot feature comparison used as an external capability benchmark (not an implementation source):
- Floating notification previews and notification actions/replies.
- Media playback controls and visual feedback.
- Live activity-style surfaces, including navigation and recording/timer status.
- Charging/battery alerts and lock-screen activity presentation.
- App-specific shortcuts and configurable behavior.

## Prioritized development phases

### 6.0-A — Stabilize the 5.0 runtime (first)

- Establish regression tests for capsule expand/collapse, touch hit regions, top-edge notification-shade swipe, and gesture cancellation.
- Recheck screen-off/screen-on and lock-screen lifecycle; recreate detached windows instead of reviving stale View references.
- Audit service/window ownership and permission fallbacks. Avoid duplicate overlays and persistent permission indicators where the platform permits a compliant alternative.
- Add lifecycle tests for notification/media listener disconnects, stale callbacks, and service shutdown.
- Keep animation work paused when hidden or detached; avoid continuous polling and unnecessary invalidation.

### 6.0-B — Activity pipeline

- Introduce a small, typed local activity model with stable IDs, source package, priority, timestamps, expiry, and supported actions.
- Separate source adapters from capsule rendering. Initial adapters: MediaSession, supported notification actions, call state, battery state, and timer state.
- Define deterministic priority and coexistence rules so one activity cannot permanently suppress another.
- Preserve notification privacy: only display fields available through granted Android APIs and user-visible notification content.

### 6.0-C — Capsule interaction and animation

- Centralize capsule states and transitions (collapsed, expanded, activity-focused, detail, dismissing).
- Make gestures mutually exclusive and cancel-safe; no accidental click after a recognized swipe.
- Use measured camera/safe-area geometry and clamped width/height for different aspect ratios and foldable displays.
- Add transition tests and reduce animation work while idle.

### 6.0-D — Live activity adapters

- Add opt-in, package-scoped adapters for navigation and recording/activity notifications where Android exposes reliable user-visible data.
- Do not scrape arbitrary app internals, bypass app permissions, or claim universal compatibility.
- Keep all parsing and state handling on-device and offline.

### 6.0-E — Release readiness

- Add signed Release builds using GitHub Actions secrets only; never commit keystores or signing passwords.
- Pin the production signing certificate fingerprint in the app only after the real release certificate is established.
- Publish APK, SHA-256, and signing-certificate evidence together.
- Require CI success and physical-device regression checks before declaring 6.0 stable.

## Acceptance gates

- CI: unit tests and Debug APK build pass on the exact branch head.
- Interaction: expand/collapse, notification-shade swipe, media actions, and cancel paths pass automated tests.
- Lifecycle: screen-off/on, lock/unlock, service restart, and listener disconnects do not leave stale or duplicate UI.
- Offline: core capsule functions work with network disabled.
- Power: no busy polling while idle; animation/invalidation stops when hidden or detached.
- Device validation: test on the target phone and at least one different display size before a stable release.

## Working constraints

- Compare each development increment against DynamicSpot's publicly documented behavior before implementation.
- Do not read competitor README files or copy proprietary code/assets.
- Do not claim a feature is verified unless its test or device behavior was actually checked.
- Do not add a network dependency to core runtime behavior.
