#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT_DIR"

BUILD_TYPE="${1:-debug}"

decode_base64_file() {
  local src="$1"
  local dst="$2"
  local cleaned
  cleaned="$(tr -d '[:space:]' < "$src")"
  if printf '%s' "$cleaned" | base64 --decode > "$dst" 2>/dev/null; then
    return 0
  elif printf '%s' "$cleaned" | base64 -d > "$dst" 2>/dev/null; then
    return 0
  else
    printf '%s' "$cleaned" | base64 -D > "$dst"
  fi
}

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
elif [ -z "${ANDROID_HOME:-}" ] && [ -n "${ANDROID_SDK_ROOT:-}" ]; then
  export ANDROID_HOME="$ANDROID_SDK_ROOT"
elif [ -n "${ANDROID_HOME:-}" ] && [ -z "${ANDROID_SDK_ROOT:-}" ]; then
  export ANDROID_SDK_ROOT="$ANDROID_HOME"
fi

# 3. Verifikasi konfigurasi Firebase
if [ ! -f "$ROOT_DIR/app/google-services.json" ]; then
  echo "PERINGATAN: app/google-services.json tidak ditemukan. Fitur Google Sign-In & Firestore membutuhkan file ini."
fi

# 4. Siapkan debug.keystore jika belum ada (SHA-1 cocok dengan google-services.json)
if [ ! -f "$ROOT_DIR/debug.keystore" ]; then
  if [ -f "$ROOT_DIR/debug.keystore.base64" ]; then
    decode_base64_file "$ROOT_DIR/debug.keystore.base64" "$ROOT_DIR/debug.keystore"
  else
    keytool -genkeypair -v -keystore "$ROOT_DIR/debug.keystore" \
      -storepass android -alias androiddebugkey -keypass android \
      -keyalg RSA -keysize 2048 -validity 10000 \
      -dname "CN=Android Debug,O=Android,C=US"
  fi
fi

# 5. Pilih Gradle 9.x dari sistem terlebih dahulu agar bekerja baik offline/CI maupun lokal
if command -v gradle >/dev/null 2>&1 && gradle --version 2>/dev/null | grep -qE "Gradle 9\."; then
  GRADLE_CMD="gradle"
elif [ -f "$ROOT_DIR/gradlew" ] && [ -f "$ROOT_DIR/gradle/wrapper/gradle-wrapper.jar" ]; then
  chmod +x "$ROOT_DIR/gradlew"
  GRADLE_CMD="$ROOT_DIR/gradlew"
elif command -v gradle >/dev/null 2>&1; then
  GRADLE_CMD="gradle"
else
  echo "ERROR: gradlew dan gradle tidak ditemukan. Install Gradle 9.3.1 atau sertakan gradlew + gradle-wrapper.jar."
  exit 1
fi

mkdir -p "$ROOT_DIR/dist-apk"

if [ "$BUILD_TYPE" = "release" ]; then
  RESOLVED_KEYSTORE="${KEYSTORE_PATH:-$ROOT_DIR/my-upload-key.jks}"
  if [ ! -f "$RESOLVED_KEYSTORE" ]; then
    echo "ERROR: Keystore release tidak ditemukan di: $RESOLVED_KEYSTORE"
    echo "Jalankan 'bash scripts/prepare-apk-signing-secrets.sh' untuk membuatnya."
    exit 1
  fi
  if [ -z "${STORE_PASSWORD:-}" ] || [ -z "${KEY_PASSWORD:-}" ]; then
    echo "ERROR: Untuk build release, set STORE_PASSWORD dan KEY_PASSWORD (opsional KEYSTORE_PATH)."
    exit 1
  fi
  "$GRADLE_CMD" :app:assembleRelease --no-daemon
  cp "$ROOT_DIR/app/build/outputs/apk/release/app-release.apk" "$ROOT_DIR/dist-apk/WalkieNet-release.apk"
  echo "APK Release selesai dibuat:"
  echo "  - $ROOT_DIR/app/build/outputs/apk/release/app-release.apk"
  echo "  - $ROOT_DIR/dist-apk/WalkieNet-release.apk"
else
  "$GRADLE_CMD" :app:assembleDebug --no-daemon
  cp "$ROOT_DIR/app/build/outputs/apk/debug/app-debug.apk" "$ROOT_DIR/dist-apk/WalkieNet-debug.apk"
  echo "APK Debug selesai dibuat:"
  echo "  - $ROOT_DIR/app/build/outputs/apk/debug/app-debug.apk"
  echo "  - $ROOT_DIR/dist-apk/WalkieNet-debug.apk"
fi
