#!/usr/bin/env bash
# Native Termux/ARM64 build entry point for DynamicGlass Pro 5.0.
# Does not install packages or modify project configuration.
set -euo pipefail

ROOT="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT"

fail() {
  printf 'ERROR: %s\n' "$*" >&2
  exit 1
}

note() {
  printf '\n== %s ==\n' "$*"
}

ARCH="$(uname -m)"
[ "$ARCH" = "aarch64" ] || fail "Expected Android ARM64/aarch64; detected: $ARCH"

[ -n "${PREFIX:-}" ] || fail "This script must run inside Termux (PREFIX is not set)."

command -v java >/dev/null 2>&1 || fail "Java is missing. Install it with: pkg install openjdk-21"
command -v curl >/dev/null 2>&1 || fail "curl is missing. Install it with: pkg install curl"
command -v unzip >/dev/null 2>&1 || fail "unzip is missing. Install it with: pkg install unzip"
command -v sha256sum >/dev/null 2>&1 || fail "sha256sum is missing. Install it with: pkg install coreutils"

note "Java runtime"
java -version 2>&1 | head -n 3

ANDROID_HOME="${ANDROID_HOME:-$HOME/android-sdk}"
export ANDROID_HOME
export ANDROID_SDK_ROOT="${ANDROID_SDK_ROOT:-$ANDROID_HOME}"

[ -f "$ANDROID_HOME/platforms/android-36/android.jar" ] || fail "Android SDK Platform 36 is missing. Install platforms;android-36 under $ANDROID_HOME."
[ -d "$ANDROID_HOME/build-tools/36.0.0" ] || fail "Android Build Tools 36.0.0 are missing under $ANDROID_HOME."

AAPT2=""
if [ -n "${AAPT2:-}" ] && [ -x "$AAPT2" ]; then
  :
elif [ -x "$PREFIX/bin/aapt2" ]; then
  AAPT2="$PREFIX/bin/aapt2"
elif command -v aapt2 >/dev/null 2>&1; then
  AAPT2="$(command -v aapt2)"
else
  fail "Native ARM64 aapt2 is missing. Install the Termux package: pkg install aapt2"
fi

note "AAPT2 architecture/runtime check"
"$AAPT2" version >/dev/null 2>&1 || fail "AAPT2 cannot execute on this device: $AAPT2. Use a Termux/Bionic ARM64 build, not the Google Linux x86_64 binary."
printf 'Using AAPT2: %s\n' "$AAPT2"

ZIPALIGN="$ANDROID_HOME/build-tools/36.0.0/zipalign"
APKSIGNER="$ANDROID_HOME/build-tools/36.0.0/apksigner"
[ -x "$ZIPALIGN" ] || fail "zipalign is missing or not executable: $ZIPALIGN"
[ -f "$APKSIGNER" ] || fail "apksigner is missing: $APKSIGNER"
set +e
"$ZIPALIGN" -h >/dev/null 2>&1
ZIPALIGN_STATUS=$?
set -e
[ "$ZIPALIGN_STATUS" -le 1 ] || fail "zipalign cannot execute on this ARM64 Termux environment (exit $ZIPALIGN_STATUS). Replace it with a compatible Termux/Bionic ARM64 build."
"$APKSIGNER" version >/dev/null 2>&1 || fail "apksigner cannot run with the current Java runtime."

note "SDK and build configuration"
printf 'ANDROID_HOME=%s\n' "$ANDROID_HOME"
printf 'Compile SDK: android-36\nBuild Tools: 36.0.0\n'
printf 'Gradle: 8.13 (pinned by the repository bootstrap wrapper)\n'
printf 'AGP: 8.13.2\nKotlin Gradle Plugin: 2.2.21\n'
printf 'AAPT2 override: %s\n' "$AAPT2"

if [ "$#" -eq 0 ]; then
  set -- assembleDebug
fi

note "Building DynamicGlass"
printf 'Tasks/flags:'
printf ' %q' "$@"
printf '\n'

# AGP normally downloads an x86_64 AAPT2 from Maven. Override it with the
# native Termux binary without changing the repository's shared gradle.properties.
sh "$ROOT/gradlew" -Pandroid.aapt2FromMavenOverride="$AAPT2" "$@"

APK="$ROOT/app/build/outputs/apk/debug/app-debug.apk"
if [ -s "$APK" ]; then
  note "Build result"
  ls -lh "$APK"
  sha256sum "$APK"
  printf 'APK: %s\n' "$APK"
else
  printf 'Build tasks completed, but the expected Debug APK was not found at %s\n' "$APK" >&2
fi
