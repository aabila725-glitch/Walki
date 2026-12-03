#!/usr/bin/env bash
set -euo pipefail

# Helper untuk menyiapkan nilai GitHub Secrets build iOS (.p12 & .mobileprovision)
# Jalankan di macOS, Linux, atau Git Bash:
#   bash scripts/prepare-ios-signing-secrets.sh <path-cert.p12> <path-profile.mobileprovision>

P12_PATH="${1:-}"
PROFILE_PATH="${2:-}"

if [ -z "$P12_PATH" ] || [ -z "$PROFILE_PATH" ]; then
  echo "Pemakaian:"
  echo "  bash scripts/prepare-ios-signing-secrets.sh <sertifikat.p12> <profil.mobileprovision>"
  echo
  echo "Output yang dihasilkan siap ditempel ke GitHub:"
  echo "  Settings -> Secrets and variables -> Actions -> New repository secret"
  echo "    1. IOS_CERTIFICATE_BASE64"
  echo "    2. IOS_CERTIFICATE_PASSWORD"
  echo "    3. IOS_PROVISIONING_PROFILE_BASE64"
  echo "    4. APPLE_TEAM_ID"
  echo "    5. IOS_BUNDLE_ID (opsional)"
  exit 1
fi

if [ ! -f "$P12_PATH" ]; then
  echo "ERROR: File sertifikat .p12 tidak ditemukan: $P12_PATH"
  exit 1
fi

if [ ! -f "$PROFILE_PATH" ]; then
  echo "ERROR: File provisioning profile tidak ditemukan: $PROFILE_PATH"
  exit 1
fi

encode_single_line() {
  local file_path="$1"
  if base64 --help 2>&1 | grep -q -- "-w"; then
    base64 -w 0 "$file_path"
  else
    base64 -i "$file_path" | tr -d '\r\n'
  fi
}

CERT_B64="$(encode_single_line "$P12_PATH")"
PROFILE_B64="$(encode_single_line "$PROFILE_PATH")"

TEAM_ID=""
BUNDLE_ID=""

if [ "$(uname -s)" = "Darwin" ] && command -v security >/dev/null 2>&1; then
  TMP_PLIST="$(mktemp)"
  trap 'rm -f "$TMP_PLIST"' EXIT
  if security cms -D -i "$PROFILE_PATH" > "$TMP_PLIST" 2>/dev/null; then
    TEAM_ID="$(/usr/libexec/PlistBuddy -c 'Print :TeamIdentifier:0' "$TMP_PLIST" 2>/dev/null || true)"
    APP_ID="$(/usr/libexec/PlistBuddy -c 'Print :Entitlements:application-identifier' "$TMP_PLIST" 2>/dev/null || true)"
    if [ -n "$APP_ID" ] && [[ "$APP_ID" != *"*"* ]]; then
      BUNDLE_ID="${APP_ID#*.}"
    fi
  fi
elif command -v python3 >/dev/null 2>&1; then
  PARSED="$(python3 - "$PROFILE_PATH" <<'PY' || true
import plistlib, re, sys
raw = open(sys.argv[1], "rb").read()
m = re.search(rb"<\?xml.*?</plist>", raw, re.DOTALL)
if m:
    pl = plistlib.loads(m.group(0))
    team = (pl.get("TeamIdentifier") or [""])[0]
    app_id = (pl.get("Entitlements") or {}).get("application-identifier", "")
    bundle = app_id.split(".", 1)[1] if "." in app_id and "*" not in app_id else ""
    print(f"{team}|{bundle}")
PY
)"
  TEAM_ID="${PARSED%%|*}"
  BUNDLE_ID="${PARSED#*|}"
fi

echo "============================================================"
echo "GitHub Repository Secrets siap disalin:"
echo "============================================================"
echo
echo "1) APPLE_TEAM_ID:"
echo "${TEAM_ID:-<isi manual 10 karakter Team ID dari developer.apple.com>}"
echo
if [ -n "$BUNDLE_ID" ]; then
  echo "2) IOS_BUNDLE_ID (terdeteksi dari profile; opsional jika sama):"
  echo "$BUNDLE_ID"
  echo
fi
echo "3) IOS_CERTIFICATE_PASSWORD:"
echo "<masukkan password saat mengekspor file .p12 di Keychain Access>"
echo
echo "4) IOS_CERTIFICATE_BASE64:"
echo "$CERT_B64"
echo
echo "5) IOS_PROVISIONING_PROFILE_BASE64:"
echo "$PROFILE_B64"
echo "============================================================"
