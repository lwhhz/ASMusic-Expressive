#!/usr/bin/env bash
# Build + install a debug APK. Defaults to the official expressive distribution; set VARIANT=classic only for legacy archive builds.
# Run from Git Bash / MSYS on Windows. Override the environment variables below if needed.
set -euo pipefail

PROJ="$(cd "$(dirname "$0")/.." && pwd)"
ANDROID_HOME="${ANDROID_HOME:-C:/Users/Administrator/AppData/Local/Android/Sdk}"
ANDROID_SDK_ROOT="$ANDROID_HOME"
JAVA_HOME="${JAVA_HOME:-C:/Users/Administrator/.jdks/jbr-21.0.11}"
GRADLE_BIN="${GRADLE_BIN:-$PROJ/gradlew}"
VARIANT="${VARIANT:-expressive}"

case "$VARIANT" in
  classic)
    TASK=":androidApp:assembleClassicDebug"
    APK_REL="androidApp/build/outputs/apk/classic/debug/androidApp-classic-debug.apk"
    COMPONENT="com.asmusic.app/com.kyant.backdrop.catalog.MainActivity"
    ;;
  expressive)
    TASK=":androidApp:assembleExpressiveDebug"
    APK_REL="androidApp/build/outputs/apk/expressive/debug/androidApp-expressive-debug.apk"
    COMPONENT="com.asmusic.app.expressive/com.kyant.backdrop.catalog.expressive.ExpressiveActivity"
    ;;
  *)
    echo "!! Unknown VARIANT=$VARIANT (expected classic or expressive)" >&2
    exit 1
    ;;
esac

export ANDROID_HOME ANDROID_SDK_ROOT JAVA_HOME

echo "==> Building $VARIANT debug APK"
"$GRADLE_BIN" -p "$PROJ" "$TASK" --console=plain

APK="$PROJ/$APK_REL"
if [ ! -f "$APK" ]; then
  echo "!! APK not found at $APK" >&2
  exit 1
fi
echo "==> APK: $APK"

if [ "${SKIP_INSTALL:-0}" = "1" ]; then
  echo "==> SKIP_INSTALL=1, done."
  exit 0
fi

ADB="$ANDROID_HOME/platform-tools/adb.exe"
echo "==> Installing to device"
"$ADB" install -r "$APK"
echo "==> Launching"
"$ADB" shell am start -n "$COMPONENT"
echo "==> Done"