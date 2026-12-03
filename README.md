# WalkieNet — Android Walkie-Talkie

Panduan lengkap untuk membangun file **APK Android** baik lewat **GitHub Actions** maupun langsung di komputer (**Windows, Linux, macOS**).

## 1. Build APK Otomatis di GitHub (Paling Mudah)

Tidak perlu install Android Studio atau Android SDK di komputer Anda. Workflow di `.github/workflows/build-apk.yml` akan otomatis:
- Menyiapkan JDK 21 dan Android SDK (`platform-tools`, `platforms;android-36.1`, `build-tools;36.0.0`)
- Menyiapkan `debug.keystore` dari `debug.keystore.base64`
- Menjalankan unit test dan membangun APK

Cara menjalankan di GitHub:
1. Push repositori ini ke GitHub (`main` / `master`), atau buka tab **Actions → Build Android APK → Run workflow**.
2. Setelah workflow selesai (hijau), buka bagian **Artifacts** lalu unduh **WalkieNet-debug-apk**.
3. Ekstrak `WalkieNet-debug.apk` dan instal di HP Android Anda.

## 2. Build APK di Komputer Lokal

Kebutuhan minimal: **Java JDK 17 atau JDK 21**.

### Linux / macOS / GitHub Codespaces
```bash
bash scripts/build-apk.sh
```
Script akan otomatis mengecek/memasang Android SDK bila belum ada, menyiapkan `debug.keystore`, dan membuat `app/build/outputs/apk/debug/app-debug.apk`.

### Windows (CMD / PowerShell)
Pastikan Android SDK / Android Studio sudah terpasang (atau `ANDROID_HOME` sudah diset), lalu jalankan:
```bat
scripts\build-apk.bat
```
Atau langsung lewat Gradle wrapper:
```bat
gradlew.bat :app:assembleDebug
```
Hasil APK berada di `app\build\outputs\apk\debug\app-debug.apk`.

## 3. Opsional: Build Release APK (Signed)

Buat keystore release dengan alias `upload`:
```bash
keytool -genkeypair -v -keystore my-upload-key.jks -alias upload \
  -keyalg RSA -keysize 2048 -validity 10000
```

- **Untuk GitHub Actions**, encode ke base64 (`base64 -w 0 my-upload-key.jks`) lalu simpan ke **Settings → Secrets and variables → Actions**:
  - `RELEASE_KEYSTORE_BASE64`
  - `STORE_PASSWORD`
  - `KEY_PASSWORD`
- **Untuk build lokal**:
  ```bash
  export STORE_PASSWORD="password_anda"
  export KEY_PASSWORD="password_anda"
  bash scripts/build-apk.sh release
  ```

---

## 4. Build IPA iOS (iPhone & iPad) lewat GitHub Actions

Proyek iOS berada di folder `ios/` (`WalkieNet.xcodeproj`, `Podfile`, Swift + SwiftUI) dengan Bundle Identifier `com.aistudio.walkietalkie.voprkx` dan kompatibel penuh komunikasi suara dengan versi Android.

Workflow di `.github/workflows/build-ios.yml` berjalan di `macos-latest` dan menghasilkan:
- **Unsigned IPA (`WalkieNet-unsigned-ipa`)**: otomatis dibuat setiap push/PR/dispatch untuk verifikasi build Xcode.
- **Signed IPA (`WalkieNet-signed-ipa`)**: dibuat jika GitHub Secrets Apple berikut sudah diisi di **Settings → Secrets and variables → Actions**:
  - `IOS_CERTIFICATE_BASE64`: file sertifikat `.p12` yang di-encode ke base64 (`base64 -i cert.p12 | tr -d '\n'`)
  - `IOS_CERTIFICATE_PASSWORD`: password file `.p12`
  - `IOS_PROVISIONING_PROFILE_BASE64`: file `.mobileprovision` yang di-encode ke base64
  - `APPLE_TEAM_ID`: 10 karakter Team ID Apple Developer
  - `IOS_BUNDLE_ID` *(opsional)*: jika profil provisioning Anda memakai Bundle ID berbeda dari `com.aistudio.walkietalkie.voprkx`

