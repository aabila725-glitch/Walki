@echo off
setlocal enabledelayedexpansion

set ROOT_DIR=%~dp0..
cd /d "%ROOT_DIR%"

set BUILD_TYPE=%~1
if "%BUILD_TYPE%"=="" set BUILD_TYPE=debug

if not exist app\google-services.json (
    echo PERINGATAN: app\google-services.json belum ada. Fitur Firebase Auth/Firestore membutuhkan file ini.
)

if not exist debug.keystore (
    if exist debug.keystore.base64 (
        echo Menyiapkan debug.keystore dari debug.keystore.base64...
        powershell -NoProfile -Command "$raw = (Get-Content -Raw 'debug.keystore.base64') -replace '\s',''; [IO.File]::WriteAllBytes('debug.keystore', [Convert]::FromBase64String($raw))"
    ) else (
        echo Membuat debug.keystore baru...
        keytool -genkeypair -v -keystore debug.keystore -storepass android -alias androiddebugkey -keypass android -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=Android Debug,O=Android,C=US"
    )
)

if not defined ANDROID_HOME (
    if defined ANDROID_SDK_ROOT (
        set "ANDROID_HOME=%ANDROID_SDK_ROOT%"
    ) else if exist "%LOCALAPPDATA%\Android\Sdk" (
        set "ANDROID_HOME=%LOCALAPPDATA%\Android\Sdk"
        set "ANDROID_SDK_ROOT=%LOCALAPPDATA%\Android\Sdk"
    ) else (
        echo ERROR: ANDROID_HOME belum diatur. Install Android Studio / Android SDK atau gunakan GitHub Actions.
        exit /b 1
    )
)
if not defined ANDROID_SDK_ROOT set "ANDROID_SDK_ROOT=%ANDROID_HOME%"

set "GRADLE_CMD=gradlew.bat"
if not exist gradlew.bat (
    where gradle >nul 2>nul
    if errorlevel 1 (
        echo ERROR: gradlew.bat dan gradle tidak ditemukan.
        exit /b 1
    )
    set "GRADLE_CMD=gradle"
)

if not exist dist-apk mkdir dist-apk

if /I "%BUILD_TYPE%"=="release" (
    if "%STORE_PASSWORD%"=="" (
        echo ERROR: Set STORE_PASSWORD dan KEY_PASSWORD sebelum build release.
        exit /b 1
    )
    if "%KEY_PASSWORD%"=="" (
        echo ERROR: Set STORE_PASSWORD dan KEY_PASSWORD sebelum build release.
        exit /b 1
    )
    call "%GRADLE_CMD%" :app:assembleRelease --no-daemon
    if errorlevel 1 exit /b 1
    copy /Y app\build\outputs\apk\release\app-release.apk dist-apk\WalkieNet-release.apk >nul
    echo.
    echo APK Release selesai dibuat:
    echo   %CD%\dist-apk\WalkieNet-release.apk
) else (
    call "%GRADLE_CMD%" :app:assembleDebug --no-daemon
    if errorlevel 1 exit /b 1
    copy /Y app\build\outputs\apk\debug\app-debug.apk dist-apk\WalkieNet-debug.apk >nul
    echo.
    echo APK Debug selesai dibuat:
    echo   %CD%\dist-apk\WalkieNet-debug.apk
)
