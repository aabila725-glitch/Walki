#!/usr/bin/env bash
set -euo pipefail

# Helper untuk menyiapkan keystore release Android & GitHub Secrets untuk Build APK Release:
# Pemakaian:
#   bash scripts/prepare-apk-signing-secrets.sh                 -> buat keystore baru (my-upload-key.jks)
#   bash scripts/prepare-apk-signing-secrets.sh <path/ke/key.jks> [alias] [storepass]

KEYSTORE_PATH="${1:-my-upload-key.jks}"
KEY_ALIAS="${2:-upload}"
STORE_PASS="${3:-}"

if [ ! -f "$KEYSTORE_PATH" ]; then
  echo "Keystore belum ada di: $KEYSTORE_PATH"
  echo "Membuat keystore release baru (alias: $KEY_ALIAS)..."
  if ! command -v keytool >/dev/null 2>&1; then
    echo "ERROR: keytool tidak ditemukan. Pastikan Java JDK 17/21 sudah terpasang."
    exit 1
  fi
  keytool -genkeypair -v -keystore "$KEYSTORE_PATH" \
    -alias "$KEY_ALIAS" -keyalg RSA -keysize 2048 -validity 10000
fi

encode_single_line() {
  local file_path="$1"
  if base64 --help 2>&1 | grep -q -- "-w"; then
    base64 -w 0 "$file_path"
  else
    base64 -i "$file_path" | tr -d '\r\n'
  fi
}

KEYSTORE_B64="$(encode_single_line "$KEYSTORE_PATH")"

echo "============================================================"
echo "1) GitHub Actions Secrets (Settings -> Secrets -> Actions):"
echo "============================================================"
echo "RELEASE_KEYSTORE_BASE64:"
echo "$KEYSTORE_B64"
echo
echo "STORE_PASSWORD: <password keystore yang Anda masukkan>"
echo "KEY_PASSWORD:   <password key alias '$KEY_ALIAS'>"
echo
echo "============================================================"
echo "2) Fingerprint untuk Firebase Console (Google Sign-In Release):"
echo "============================================================"
if [ -n "$STORE_PASS" ]; then
  keytool -list -v -keystore "$KEYSTORE_PATH" -alias "$KEY_ALIAS" -storepass "$STORE_PASS" | grep -E "SHA1:|SHA256:" || true
else
  echo "Jalankan perintah berikut untuk melihat SHA-1 & SHA-256 keystore release Anda,"
  echo "lalu tambahkan ke Firebase Console -> Project Settings -> Your apps (Android):"
  echo "  keytool -list -v -keystore \"$KEYSTORE_PATH\" -alias \"$KEY_ALIAS\" | grep -E \"SHA1:|SHA256:\""
fi
echo "============================================================"
