@echo off
setlocal
cd /d "%~dp0"

set "SDK=%ANDROID_SDK_ROOT%"
if not defined SDK set "SDK=%ANDROID_HOME%"
if not defined SDK if exist "%LOCALAPPDATA%\Android\Sdk\platform-tools" set "SDK=%LOCALAPPDATA%\Android\Sdk"

if not defined SDK (
  echo Android SDK not found.
  echo Set ANDROID_SDK_ROOT or install Android Studio with the default SDK path.
  goto :fail
)
if not exist "%SDK%\platforms" (
  echo Android SDK is missing the platforms directory: %SDK%
  goto :fail
)

echo SDK: "%SDK%"
rem Pass the SDK path through environment variables: a path with non-Latin letters breaks in local.properties.
set "ANDROID_HOME=%SDK%"
set "ANDROID_SDK_ROOT=%SDK%"
rem Remove the old sdk.dir line but keep other settings such as signing.
if exist local.properties (
  findstr /v /b /c:"sdk.dir" local.properties > local.properties.tmp
  move /y local.properties.tmp local.properties >nul
)
set "APK=app-release.apk"
for %%K in (storePassword keyAlias keyPassword) do (
  findstr /b /c:"%%K=" local.properties >nul 2>&1 || set "APK=app-release-unsigned.apk"
)
if "%APK%"=="app-release-unsigned.apk" (
  echo WARNING: signing keys are missing in local.properties.
  echo The APK will be UNSIGNED and cannot be installed.
)
call gradlew.bat --stop
echo Building, please wait. Full output goes to build-log.txt
call gradlew.bat assembleRelease --no-daemon > build-log.txt 2>&1
if errorlevel 1 (
  type build-log.txt
  goto :fail
)

echo.
echo APK: app\build\outputs\apk\release\%APK%
pause
exit /b 0

:fail
echo.
echo BUILD FAILED. See the messages above or build-log.txt
pause
exit /b 1
