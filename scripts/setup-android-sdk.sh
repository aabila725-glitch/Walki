#!/usr/bin/env bash
set -euo pipefail

SDK_ROOT="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-$HOME/android-sdk}}"
OS_NAME="$(uname -s)"

case "$OS_NAME" in
  Linux*)  TOOLS_URL="https://dl.google.com/android/repository/commandlinetools-linux-11076708_latest.zip" ;;
  Darwin*) TOOLS_URL="https://dl.google.com/android/repository/commandlinetools-mac-11076708_latest.zip" ;;
  *)
    echo "OS tidak didukung oleh script ini ($OS_NAME). Gunakan Android Studio atau GitHub Actions."
    exit 1
    ;;
esac

mkdir -p "$SDK_ROOT"
SDKMANAGER=""
if [ -x "$SDK_ROOT/cmdline-tools/latest/bin/sdkmanager" ]; then
  SDKMANAGER="$SDK_ROOT/cmdline-tools/latest/bin/sdkmanager"
elif [ -d "$SDK_ROOT/cmdline-tools" ]; then
  SDKMANAGER="$(find "$SDK_ROOT/cmdline-tools" -name sdkmanager -type f 2>/dev/null | head -n 1 || true)"
fi

if [ -z "$SDKMANAGER" ]; then
  echo "Mengunduh Android Command-line Tools ke $SDK_ROOT ..."
  mkdir -p "$SDK_ROOT/cmdline-tools"
  TMP_ZIP="$(mktemp)"
  TMP_DIR="$(mktemp -d)"
  curl -fsSL "$TOOLS_URL" -o "$TMP_ZIP"
  unzip -q "$TMP_ZIP" -d "$TMP_DIR"
  rm -rf "$SDK_ROOT/cmdline-tools/latest"
  mv "$TMP_DIR/cmdline-tools" "$SDK_ROOT/cmdline-tools/latest"
  rm -rf "$TMP_ZIP" "$TMP_DIR"
  SDKMANAGER="$SDK_ROOT/cmdline-tools/latest/bin/sdkmanager"
fi

set +o pipefail
yes | "$SDKMANAGER" --sdk_root="$SDK_ROOT" --licenses > /dev/null 2>&1 || true
set -o pipefail

"$SDKMANAGER" --sdk_root="$SDK_ROOT" \
  "platform-tools" \
  "platforms;android-36.1" \
  "build-tools;36.0.0"

echo ""
echo "Android SDK siap di: $SDK_ROOT"
echo "Tambahkan ke environment shell Anda sebelum menjalankan ./gradlew:"
echo "  export ANDROID_HOME=\"$SDK_ROOT\""
echo "  export ANDROID_SDK_ROOT=\"$SDK_ROOT\""
echo "  export PATH=\"\$ANDROID_HOME/cmdline-tools/latest/bin:\$ANDROID_HOME/platform-tools:\$PATH\""
