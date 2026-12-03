# WalkieNet — Android Walkie-Talkie

Panduan singkat untuk membangun file **APK Android** secara otomatis di **GitHub Actions**.

## 1. Cara Build APK Debug di GitHub (Langsung Siap Pakai)

Workflow sudah tersedia di `.github/workflows/build-apk.yml` dan otomatis berjalan saat:
- Push ke branch `main` atau `master`
- Pull Request ke `main` atau `master`
- Push tag versi (misalnya `v1.0.0`) untuk membuat **GitHub Release**
- Dijalankan manual lewat tab **Actions → Build Android APK → Run workflow**

Setelah workflow selesai:
1. Buka tab **Actions** pada repositori GitHub Anda.
2. Pilih workflow run terbaru yang berstatus hijau.
3. Unduh **WalkieNet-debug-apk** di bagian **Artifacts**, lalu ekstrak `WalkieNet-debug.apk` untuk diinstal di HP Android.

## 2. Opsional: Build APK Release Bertanda Tangan (Signed Release APK)

Jika ingin GitHub juga menghasilkan `WalkieNet-release.apk`, buat keystore dengan alias `upload` lalu simpan ke **Settings → Secrets and variables → Actions**:

```bash
keytool -genkeypair -v -keystore my-upload-key.jks -alias upload \
  -keyalg RSA -keysize 2048 -validity 10000
base64 -w 0 my-upload-key.jks
```

Tambahkan 3 Repository Secrets berikut di GitHub:
- `RELEASE_KEYSTORE_BASE64`: hasil base64 dari `my-upload-key.jks`
- `STORE_PASSWORD`: password keystore
- `KEY_PASSWORD`: password key alias `upload`

## 3. Cara Build Lokal

```bash
base64 -d debug.keystore.base64 > debug.keystore
chmod +x gradlew
./gradlew assembleDebug
```

Hasil APK lokal berada di `app/build/outputs/apk/debug/app-debug.apk`.
