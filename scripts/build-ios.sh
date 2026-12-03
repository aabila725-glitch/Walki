#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
IOS_DIR="$ROOT_DIR/ios"
OUT_DIR="$ROOT_DIR/dist-ipa"

BUILD_MODE="${1:-unsigned}"
RUN_TESTS="${RUN_TESTS:-false}"
EXPORT_METHOD="${EXPORT_METHOD:-ad-hoc}"

if [ "$(uname -s)" != "Darwin" ]; then
  echo "ERROR: Build iOS (.ipa) membutuhkan macOS dengan Xcode terpasang."
  echo "Di Windows/Linux, gunakan GitHub Actions: tab Actions -> Build iOS IPA -> Run workflow."
  exit 1
fi

if ! command -v xcodebuild >/dev/null 2>&1; then
  echo "ERROR: Xcode Command Line Tools (xcodebuild) tidak ditemukan. Install Xcode dari Mac App Store lalu jalankan:"
  echo "  sudo xcode-select -s /Applications/Xcode.app/Contents/Developer"
  exit 1
fi

if [ ! -f "$IOS_DIR/WalkieNet.xcodeproj/project.pbxproj" ]; then
  echo "ERROR: Xcode project tidak ditemukan di $IOS_DIR/WalkieNet.xcodeproj"
  exit 1
fi

echo "== WalkieNet iOS Build =="
xcodebuild -version
swift --version

cd "$IOS_DIR"

# Install CocoaPods hanya jika Podfile mendeklarasikan pod aktif
if [ -f "Podfile" ] && grep -qE '^\s*pod\s+' Podfile; then
  if ! command -v pod >/dev/null 2>&1; then
    echo "ERROR: Podfile menggunakan CocoaPods, tetapi 'pod' belum terpasang (install: brew install cocoapods)."
    exit 1
  fi
  pod install --repo-update || pod install
fi

if [ -d "WalkieNet.xcworkspace" ]; then
  XCODE_CONTAINER_FLAG="-workspace"
  XCODE_CONTAINER_NAME="WalkieNet.xcworkspace"
else
  XCODE_CONTAINER_FLAG="-project"
  XCODE_CONTAINER_NAME="WalkieNet.xcodeproj"
fi

if [ "$RUN_TESTS" = "true" ] || [ "${2:-}" = "--test" ]; then
  SIM_ID="$(xcrun simctl list devices available | grep -E 'iPhone (16|15|14)' | head -n 1 | grep -oE '[A-F0-9-]{36}' || true)"
  if [ -z "$SIM_ID" ]; then
    SIM_ID="$(xcrun simctl list devices available | grep 'iPhone' | head -n 1 | grep -oE '[A-F0-9-]{36}' || true)"
  fi
  if [ -n "$SIM_ID" ]; then
    echo "Menjalankan iOS Unit Tests di Simulator ($SIM_ID)..."
    xcodebuild "$XCODE_CONTAINER_FLAG" "$XCODE_CONTAINER_NAME" \
      -scheme WalkieNet \
      -sdk iphonesimulator \
      -destination "id=$SIM_ID" \
      CODE_SIGNING_ALLOWED=NO \
      test
  else
    echo "INFO: Simulator iPhone tidak ditemukan; unit test dilewati."
  fi
fi

mkdir -p "$OUT_DIR"

if [ "$BUILD_MODE" = "signed" ]; then
  TEAM_ID="${APPLE_TEAM_ID:-}"
  SIGNING_STYLE="${IOS_SIGNING_STYLE:-automatic}"
  BUNDLE_ID="${IOS_BUNDLE_ID:-com.aistudio.walkietalkie.voprkx}"
  PROFILE_NAME="${IOS_PROVISIONING_PROFILE_NAME:-}"
  SIGNING_IDENTITY="${IOS_SIGNING_IDENTITY:-Apple Distribution}"

  if [ -z "$TEAM_ID" ]; then
    echo "ERROR: Untuk signed build, set APPLE_TEAM_ID (contoh: export APPLE_TEAM_ID='ABCDE12345')."
    echo "Untuk manual signing juga bisa set: IOS_PROVISIONING_PROFILE_NAME, IOS_SIGNING_IDENTITY, EXPORT_METHOD."
    exit 1
  fi

  TMP_DIR="$(mktemp -d)"
  trap 'rm -rf "$TMP_DIR"' EXIT

  if [ -n "${IOS_PROVISIONING_PROFILE_PATH:-}" ] && [ -f "${IOS_PROVISIONING_PROFILE_PATH}" ]; then
    SECURITY_PLIST="$TMP_DIR/profile.plist"
    security cms -D -i "$IOS_PROVISIONING_PROFILE_PATH" > "$SECURITY_PLIST"
    PROFILE_UUID="$(/usr/libexec/PlistBuddy -c 'Print :UUID' "$SECURITY_PLIST")"
    PROFILE_NAME="${PROFILE_NAME:-$(/usr/libexec/PlistBuddy -c 'Print :Name' "$SECURITY_PLIST")}"
    mkdir -p "$HOME/Library/MobileDevice/Provisioning Profiles"
    cp "$IOS_PROVISIONING_PROFILE_PATH" "$HOME/Library/MobileDevice/Provisioning Profiles/${PROFILE_UUID}.mobileprovision"
    SIGNING_STYLE="manual"
  fi

  rm -rf build-signed
  if [ "$SIGNING_STYLE" = "manual" ] && [ -n "$PROFILE_NAME" ]; then
    cat > "$TMP_DIR/ExportOptions.plist" <<EOF
<?xml version="1.0" encoding="UTF-8"?>
<!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
<plist version="1.0">
<dict>
  <key>method</key>
  <string>${EXPORT_METHOD}</string>
  <key>teamID</key>
  <string>${TEAM_ID}</string>
  <key>signingStyle</key>
  <string>manual</string>
  <key>signingCertificate</key>
  <string>${SIGNING_IDENTITY}</string>
  <key>provisioningProfiles</key>
  <dict>
    <key>${BUNDLE_ID}</key>
    <string>${PROFILE_NAME}</string>
  </dict>
</dict>
</plist>
EOF
    xcodebuild "$XCODE_CONTAINER_FLAG" "$XCODE_CONTAINER_NAME" \
      -scheme WalkieNet \
      -configuration Release \
      -sdk iphoneos \
      -archivePath build-signed/WalkieNet.xcarchive \
      PRODUCT_BUNDLE_IDENTIFIER="$BUNDLE_ID" \
      DEVELOPMENT_TEAM="$TEAM_ID" \
      CODE_SIGN_STYLE=Manual \
      CODE_SIGN_IDENTITY="$SIGNING_IDENTITY" \
      PROVISIONING_PROFILE_SPECIFIER="$PROFILE_NAME" \
      clean archive
  else
    cat > "$TMP_DIR/ExportOptions.plist" <<EOF
<?xml version="1.0" encoding="UTF-8"?>
<!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
<plist version="1.0">
<dict>
  <key>method</key>
  <string>${EXPORT_METHOD}</string>
  <key>teamID</key>
  <string>${TEAM_ID}</string>
  <key>signingStyle</key>
  <string>automatic</string>
</dict>
</plist>
EOF
    xcodebuild "$XCODE_CONTAINER_FLAG" "$XCODE_CONTAINER_NAME" \
      -scheme WalkieNet \
      -configuration Release \
      -sdk iphoneos \
      -archivePath build-signed/WalkieNet.xcarchive \
      PRODUCT_BUNDLE_IDENTIFIER="$BUNDLE_ID" \
      DEVELOPMENT_TEAM="$TEAM_ID" \
      CODE_SIGN_STYLE=Automatic \
      -allowProvisioningUpdates \
      clean archive
  fi

  xcodebuild -exportArchive \
    -archivePath build-signed/WalkieNet.xcarchive \
    -exportOptionsPlist "$TMP_DIR/ExportOptions.plist" \
    -exportPath build-signed/export

  EXPORTED_IPA="$(find build-signed/export -name '*.ipa' | head -n 1 || true)"
  if [ -z "$EXPORTED_IPA" ]; then
    echo "ERROR: File signed IPA tidak dihasilkan oleh xcodebuild -exportArchive."
    exit 1
  fi

  cp "$EXPORTED_IPA" "$OUT_DIR/WalkieNet-signed.ipa"
  echo "Signed IPA selesai dibuat: $OUT_DIR/WalkieNet-signed.ipa"
else
  rm -rf build-unsigned
  xcodebuild "$XCODE_CONTAINER_FLAG" "$XCODE_CONTAINER_NAME" \
    -scheme WalkieNet \
    -configuration Release \
    -sdk iphoneos \
    -destination 'generic/platform=iOS' \
    -derivedDataPath build-unsigned \
    CODE_SIGN_STYLE=Manual \
    DEVELOPMENT_TEAM="" \
    PROVISIONING_PROFILE_SPECIFIER="" \
    CODE_SIGNING_ALLOWED=NO \
    CODE_SIGNING_REQUIRED=NO \
    CODE_SIGN_IDENTITY="" \
    clean build

  APP_PATH="$(find build-unsigned -name 'WalkieNet.app' -type d | head -n 1 || true)"
  if [ -z "$APP_PATH" ] || [ ! -s "$APP_PATH/WalkieNet" ]; then
    echo "ERROR: WalkieNet.app atau binary WalkieNet tidak ditemukan / kosong."
    exit 1
  fi

  rm -rf build-unsigned/Payload
  mkdir -p build-unsigned/Payload
  cp -R "$APP_PATH" build-unsigned/Payload/WalkieNet.app
  (cd build-unsigned && zip -qry "$OUT_DIR/WalkieNet-unsigned.ipa" Payload)
  echo "Unsigned IPA selesai dibuat: $OUT_DIR/WalkieNet-unsigned.ipa"
  echo "Catatan: Untuk instal di iPhone non-jailbreak, sideload via Sideloadly/AltStore/SideStore atau jalankan build mode 'signed'."
fi
