@echo off
chcp 65001 >nul
set "BASE=%~dp0.."
if not exist Q:\ subst Q: "%BASE%"
set "ANDROID_HOME=Q:\.sdk"
set "ANDROID_SDK_ROOT=Q:\.sdk"
set "ANDROID_AVD_HOME=Q:\.avd"
echo Starting Qayd Android Emulator (qayd_avd)...
start "" "Q:\.sdk\emulator\emulator.exe" -avd qayd_avd -netdelay none -netspeed full
echo Waiting for emulator to boot...
"Q:\.sdk\platform-tools\adb.exe" wait-for-device
:waitboot
for /f "delims=" %%i in ('"Q:\.sdk\platform-tools\adb.exe" shell getprop sys.boot_completed 2^>nul') do set BOOT=%%i
if not "%BOOT%"=="1" (
  timeout /t 2 /nobreak >nul
  goto waitboot
)
echo Installing Qayd-Android-v2.1.0.apk...
"Q:\.sdk\platform-tools\adb.exe" install -r "Q:\qayd-android\dist\Qayd-Android-v2.1.0.apk"
echo Launching Qayd...
"Q:\.sdk\platform-tools\adb.exe" shell am start -n com.qayd.android/.ui.MainActivity
echo Done! Qayd is running on the emulator.
pause
