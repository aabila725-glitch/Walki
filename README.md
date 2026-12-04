# WalkieNet — Android Walkie-Talkie

Panduan lengkap untuk membangun file **APK Android** baik lewat **GitHub Actions** maupun langsung di komputer (**Windows, Linux, macOS**).

## 1. Build APK Otomatis di GitHub (Paling Mudah)

Tidak perlu install Android Studio atau Android SDK di komputer Anda. Workflow di `.github/workflows/build-apk.yml` akan otomatis:
- Memverifikasi `app/google-services.json` & `firebase_applet_config.xml`
- Menyiapkan JDK 21 dan Android SDK (`platform-tools`, `platforms;android-36.1`, `build-tools;36.0.0`)
- Menyiapkan `debug.keystore` dari `debug.keystore.base64` (SHA-1 sudah terdaftar untuk Google Sign-In)
- Menjalankan unit test dan membangun APK (`WalkieNet-debug-apk`, plus `WalkieNet-release-apk` jika signing secret diisi)

Cara menjalankan di GitHub:
1. Push repositori ini ke GitHub (`main` / `master`), atau buka tab **Actions → Build Android APK → Run workflow**.
2. Centang opsi **Terbitkan APK ke GitHub Releases** jika ingin langsung mengunggah APK ke halaman Releases.
3. Setelah workflow selesai (hijau), buka bagian **Artifacts** (atau **Releases**) lalu unduh **WalkieNet-debug-apk**, ekstrak `WalkieNet-debug.apk`, dan instal di HP Android Anda.

## 2. Build APK di Komputer Lokal

Kebutuhan minimal: **Java JDK 17 atau JDK 21**.

### Linux / macOS / GitHub Codespaces
```bash
bash scripts/build-apk.sh
```
Script akan otomatis mengecek/memasang Android SDK bila belum ada, menyiapkan `debug.keystore`, dan menyimpan hasil ke:
- `dist-apk/WalkieNet-debug.apk`
- `app/build/outputs/apk/debug/app-debug.apk`

### Windows (CMD / PowerShell)
Pastikan Android SDK / Android Studio sudah terpasang (atau `ANDROID_HOME` sudah diset), lalu jalankan:
```bat
scripts\build-apk.bat
```
Hasil APK berada di `dist-apk\WalkieNet-debug.apk`.

## 3. Opsional: Build Release APK (Signed)

Siapkan keystore release dan cetak nilai GitHub Secrets sekaligus fingerprint SHA-1/SHA-256:
```bash
bash scripts/prepare-apk-signing-secrets.sh
```
> **Catatan Firebase Google Sign-In:** Untuk **Debug APK**, SHA-1 dari `debug.keystore` sudah terdaftar di `app/google-services.json`. Jika memakai keystore release baru, tambahkan SHA-1 keystore release tersebut di **Firebase Console → Project Settings → Android App**.

- **Untuk GitHub Actions**, simpan ke **Settings → Secrets and variables → Actions**:
  - `RELEASE_KEYSTORE_BASE64`
  - `STORE_PASSWORD`
  - `KEY_PASSWORD`
- **Untuk build lokal**:
  ```bash
  export STORE_PASSWORD="password_anda"
  export KEY_PASSWORD="password_anda"
  bash scripts/build-apk.sh release
  ```
  Hasil APK release tersimpan di `dist-apk/WalkieNet-release.apk`.

---

## 4. Build IPA iOS (iPhone & iPad)

Proyek iOS native berada di folder `ios/` (`WalkieNet.xcodeproj`, Swift + SwiftUI, `Info.plist`, `PrivacyInfo.xcprivacy`, `ExportOptions.plist.example`) dengan Bundle Identifier `com.aistudio.walkietalkie.voprkx` dan kompatibel penuh komunikasi suara dengan versi Android.

### A. Build Otomatis di GitHub Actions (Tanpa Mac)
Workflow `.github/workflows/build-ios.yml` memakai runner **`auto`** (otomatis mencoba `macos-15-intel` → `macos-15` → `macos-26` → `macos-latest` bila antrean penuh) dan menghasilkan:
- **Unsigned IPA (`WalkieNet-unsigned-ipa`)**: otomatis dibuat di setiap push / PR / `Run workflow` untuk verifikasi build Xcode (bisa di-sideload ke iPhone via Sideloadly / AltStore / SideStore).
- **Signed IPA (`WalkieNet-signed-ipa`)**: dibuat jika GitHub Secrets Apple Developer sudah diisi di **Settings → Secrets and variables → Actions**:
  - `IOS_CERTIFICATE_BASE64`: file sertifikat `.p12` dalam base64 satu baris
  - `IOS_CERTIFICATE_PASSWORD`: password ekspor file `.p12`
  - `IOS_PROVISIONING_PROFILE_BASE64`: file `.mobileprovision` dalam base64 satu baris
  - `APPLE_TEAM_ID`: 10 karakter Team ID Apple Developer
  - `IOS_BUNDLE_ID` *(opsional)*: jika provisioning profile memakai Bundle ID berbeda
- **Opsi `publish_release: true`** *(pada `Run workflow`)*: melampirkan file `.ipa` langsung ke **GitHub Releases** (tanpa bungkus `.zip`) beserta template `manifest.plist` untuk instalasi OTA.

Untuk menyiapkan nilai base64 & Team ID dengan aman tanpa salah format baris baru, jalankan:
```bash
bash scripts/prepare-ios-signing-secrets.sh path/ke/sertifikat.p12 path/ke/profil.mobileprovision
```

### B. Build IPA di Mac Lokal (Xcode Terpasang)
- **Unsigned IPA** (`dist-ipa/WalkieNet-unsigned.ipa`):
  ```bash
  bash scripts/build-ios.sh
  ```
- **Signed IPA** (`dist-ipa/WalkieNet-signed.ipa`):
  ```bash
  export APPLE_TEAM_ID="TEAM_ID_ANDA"
  bash scripts/build-ios.sh signed
  ```
  *(Opsional tambahkan `IOS_PROVISIONING_PROFILE_PATH=/path/ke/profil.mobileprovision` atau lihat contoh `ios/ExportOptions.plist.example` untuk signing manual.)*
