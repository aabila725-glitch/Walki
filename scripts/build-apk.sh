#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT_DIR"

BUILD_TYPE="${1:-debug}"

# 1. Pastikan Java 17+ tersedia
if ! command -v java >/dev/null 2>&1; then
  echo "ERROR: Java (JDK 17 atau JDK 21) belum terpasang. Install JDK terlebih dahulu."
  exit 1
fi

# 2. Pastikan Android SDK tersedia (pasang otomatis jika belum ada)
if [ -z "${ANDROID_HOME:-}" ] && [ -z "${ANDROID_SDK_ROOT:-}" ]; then
  if [ -d "$HOME/android-sdk" ]; then
    export ANDROID_HOME="$HOME/android-sdk"
    export ANDROID_SDK_ROOT="$HOME/android-sdk"
  elif [ -d "/opt/android/sdk" ]; then
    export ANDROID_HOME="/opt/android/sdk"
    export ANDROID_SDK_ROOT="/opt/android/sdk"
  elif [ -d "/usr/local/lib/android/sdk" ]; then
    export ANDROID_HOME="/usr/local/lib/android/sdk"
    export ANDROID_SDK_ROOT="/usr/local/lib/android/sdk"
  elif [ -d "$HOME/Library/Android/sdk" ]; then
    export ANDROID_HOME="$HOME/Library/Android/sdk"
    export ANDROID_SDK_ROOT="$HOME/Library/Android/sdk"
  else
    echo "Android SDK tidak ditemukan. Memasang Android SDK otomatis..."
    bash "$ROOT_DIR/scripts/setup-android-sdk.sh"
    export ANDROID_HOME="$HOME/android-sdk"
    export ANDROID_SDK_ROOT="$HOME/android-sdk"
  fi
fi

# 3. Siapkan debug.keystore jika belum ada
if [ ! -f "$ROOT_DIR/debug.keystore" ]; then
  if [ -f "$ROOT_DIR/debug.keystore.base64" ]; then
    base64 -d "$ROOT_DIR/debug.keystore.base64" > "$ROOT_DIR/debug.keystore"
  else
    keytool -genkeypair -v -keystore "$ROOT_DIR/debug.keystore" \
      -storepass android -alias androiddebugkey -keypass android \
      -keyalg RSA -keysize 2048 -validity 10000 \
      -dname "CN=Android Debug,O=Android,C=US"
  fi
fi

if [ -f "$ROOT_DIR/gradlew" ] && [ -f "$ROOT_DIR/gradle/wrapper/gradle-wrapper.jar" ]; then
  chmod +x "$ROOT_DIR/gradlew"
  GRADLE_CMD="$ROOT_DIR/gradlew"
elif command -v gradle >/dev/null 2>&1; then
  GRADLE_CMD="gradle"
else
  echo "ERROR: gradlew dan gradle tidak ditemukan. Install Gradle 9.3.1 atau sertakan gradlew + gradle-wrapper.jar."
  exit 1
fi

if [ "$BUILD_TYPE" = "release" ]; then
  if [ -z "${STORE_PASSWORD:-}" ] || [ -z "${KEY_PASSWORD:-}" ]; then
    echo "ERROR: Untuk build release, set STORE_PASSWORD, KEY_PASSWORD, dan KEYSTORE_PATH (atau taruh my-upload-key.jks di root)."
    exit 1
  fi
  "$GRADLE_CMD" :app:assembleRelease
  echo "APK Release selesai dibuat: $ROOT_DIR/app/build/outputs/apk/release/app-release.apk"
else
  "$GRADLE_CMD" :app:assembleDebug
  echo "APK Debug selesai dibuat: $ROOT_DIR/app/build/outputs/apk/debug/app-debug.apk"
fi
