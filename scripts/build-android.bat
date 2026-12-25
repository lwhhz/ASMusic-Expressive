@echo off
REM Build + install a debug APK. Defaults to the official expressive distribution; set VARIANT=classic only for legacy archive builds.
setlocal
set "PROJ=%~dp0.."
if "%ANDROID_HOME%"=="" set "ANDROID_HOME=%LOCALAPPDATA%\Android\Sdk"
if "%JAVA_HOME%"=="" set "JAVA_HOME=%USERPROFILE%\.jdks\jbr-21.0.11"
set "ANDROID_SDK_ROOT=%ANDROID_HOME%"
if "%VARIANT%"=="" set "VARIANT=expressive"

if /I "%VARIANT%"=="classic" (
  set "TASK=:androidApp:assembleClassicDebug"
  set "APK=%PROJ%\androidApp\build\outputs\apk\classic\debug\androidApp-classic-debug.apk"
  set "COMPONENT=com.asmusic.app/com.kyant.backdrop.catalog.MainActivity"
) else if /I "%VARIANT%"=="expressive" (
  set "TASK=:androidApp:assembleExpressiveDebug"
  set "APK=%PROJ%\androidApp\build\outputs\apk\expressive\debug\androidApp-expressive-debug.apk"
  set "COMPONENT=com.asmusic.app.expressive/com.kyant.backdrop.catalog.expressive.ExpressiveActivity"
) else (
  echo !! Unknown VARIANT=%VARIANT% ^(expected classic or expressive^)
  exit /b 1
)

echo ==^> Building %VARIANT% debug APK
call "%PROJ%\gradlew.bat" -p "%PROJ%" %TASK% --console=plain
if errorlevel 1 exit /b 1

if not exist "%APK%" (
  echo !! APK not found: %APK%
  exit /b 1
)
echo ==^> APK: %APK%

if "%SKIP_INSTALL%"=="1" exit /b 0

echo ==^> Installing to device
"%ANDROID_HOME%\platform-tools\adb.exe" install -r "%APK%"
if errorlevel 1 exit /b 1
echo ==^> Launching
"%ANDROID_HOME%\platform-tools\adb.exe" shell am start -n "%COMPONENT%"
echo ==^> Done
endlocal