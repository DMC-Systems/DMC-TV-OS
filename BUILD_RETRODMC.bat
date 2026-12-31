@echo off
rem Baut RetroDMC mit allen Emulatoren. Ergebnis: Build\APK\RetroDMC.apk
setlocal
call "%~dp0Scripts\gradle_env.bat" || (pause & exit /b 1)
python "%~dp0Scripts\build_retro.py" "%DMC_TOOLS%" "%~dp0Downloads" || goto :fail
cd /d "%~dp0Source"
call "%DMC_TOOLS%\gradle\bin\gradle.bat" --console=plain :RetroDMC:testDebugUnitTest :RetroDMC:lintRelease :RetroDMC:assembleRelease || goto :fail
copy /y "RetroDMC\build\outputs\apk\release\RetroDMC-release.apk" "%~dp0Build\APK\RetroDMC.apk" >nul || goto :fail
echo Fertig: Build\APK\RetroDMC.apk
if not defined DMC_NOPAUSE pause
exit /b 0
:fail
echo BUILD FEHLGESCHLAGEN
if not defined DMC_NOPAUSE pause
exit /b 1
