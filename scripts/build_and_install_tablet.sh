#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT_DIR"

export JAVA_HOME="${JAVA_HOME:-/home/aditya/.jdk/jdk-21.0.13.1+2}"
export ANDROID_HOME="${ANDROID_HOME:-/home/aditya/Android/Sdk}"
export ANDROID_NDK_HOME="${ANDROID_NDK_HOME:-$ANDROID_HOME/ndk/27.3.13750724}"
export PATH="$JAVA_HOME/bin:$HOME/.cargo/bin:$ANDROID_HOME/platform-tools:$PATH"
GRADLE_BIN="${GRADLE_BIN:-/home/aditya/.gradle/local-dist/gradle-9.3.1/bin/gradle}"

if [ ! -x "$GRADLE_BIN" ]; then
    GRADLE_BIN="gradle"
fi

echo "==> [1/4] Building Rust JNI native libraries (arm64-v8a + x86_64)..."
(
    cd "$ROOT_DIR/rust-core"
    cargo ndk -t arm64-v8a -t x86_64 -o ../app/src/main/jniLibs build --release
)

echo "==> [2/4] Running unit tests and building debug APK..."
"$GRADLE_BIN" testDebugUnitTest assembleDebug --no-daemon --console=plain

APK_PATH="$ROOT_DIR/app/build/outputs/apk/debug/app-debug.apk"
echo "==> [3/4] Packaged APK: $APK_PATH ($(du -h "$APK_PATH" | cut -f1))"
unzip -l "$APK_PATH" | grep '\.so' || true

DEVICE_ID="${1:-${ADB_SERIAL:-4345952c}}"
if adb devices | awk '{print $1}' | grep -qx "$DEVICE_ID"; then
    echo "==> [4/4] Installing onto tablet $DEVICE_ID..."
    adb -s "$DEVICE_ID" install -r "$APK_PATH"
    echo "==> Install complete."
else
    echo "==> [4/4] Skipping install: device '$DEVICE_ID' not connected."
    adb devices -l
fi
