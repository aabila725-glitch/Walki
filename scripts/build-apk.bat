@echo off
setlocal enabledelayedexpansion

set ROOT_DIR=%~dp0..
cd /d "%ROOT_DIR%"

if not exist debug.keystore (
    if exist debug.keystore.base64 (
        echo Menyiapkan debug.keystore dari debug.keystore.base64...
        powershell -NoProfile -Command "[IO.File]::WriteAllBytes('debug.keystore', [Convert]::FromBase64String((Get-Content -Raw 'debug.keystore.base64').Trim()))"
    ) else (
        echo Membuat debug.keystore baru...
        keytool -genkeypair -v -keystore debug.keystore -storepass android -alias androiddebugkey -keypass android -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=Android Debug,O=Android,C=US"
    )
)

if not defined ANDROID_HOME (
    if exist "%LOCALAPPDATA%\Android\Sdk" (
        set "ANDROID_HOME=%LOCALAPPDATA%\Android\Sdk"
        set "ANDROID_SDK_ROOT=%LOCALAPPDATA%\Android\Sdk"
    ) else (
        echo ERROR: ANDROID_HOME belum diatur. Install Android Studio / Android SDK atau gunakan GitHub Actions.
        exit /b 1
    )
)

call gradlew.bat :app:assembleDebug
if errorlevel 1 exit /b 1

echo.
echo APK Debug selesai dibuat:
echo %CD%\app\build\outputs\apk\debug\app-debug.apk
