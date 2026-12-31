@echo off
rem Aufruf: BUILD_ALL.bat PFAD\MindTheGapps-15.0.0-arm64-....zip
setlocal
call "%~dp0Scripts\gradle_env.bat" || (pause & exit /b 1)
if not exist "%~1" (echo FEHLER: MindTheGapps-ZIP angeben, siehe Documentation\BUILD_GUIDE.md & goto :fail)
if not exist "%~dp0System\Configuration\dmc-release.jks" (echo FEHLER: Signaturschluessel fehlt, siehe Documentation\BUILD_GUIDE.md & goto :fail)
set "GAPPS=%~f1"
if not exist "%~dp0Build\APK" mkdir "%~dp0Build\APK"
cd /d "%~dp0Source"
call "%DMC_TOOLS%\gradle\bin\gradle.bat" --console=plain :Common:testDebugUnitTest :DMCStream:testDebugUnitTest :Launcher:testDebugUnitTest :Launcher:assembleRelease :DMCStream:assembleRelease || goto :fail
copy /y "Launcher\build\outputs\apk\release\Launcher-release.apk" "%~dp0Build\APK\DMC-TV-Launcher.apk" >nul || goto :fail
copy /y "DMCRemote\build\outputs\apk\release\DMCRemote-release.apk" "%~dp0Build\APK\DMC Remote.apk" >nul || goto :fail
copy /y "DMCStream\build\outputs\apk\release\DMCStream-release.apk" "%~dp0Build\APK\DMC-Stream.apk" >nul || goto :fail
cd /d "%~dp0"
python Scripts\build_touch_service.py "%DMC_TOOLS%" || goto :fail
python Source\SystemIntegration\build_addon.py "%GAPPS%" || goto :fail
if not defined DMC_NOPAUSE pause
exit /b 0
:fail
echo BUILD FEHLGESCHLAGEN
if not defined DMC_NOPAUSE pause
exit /b 1
