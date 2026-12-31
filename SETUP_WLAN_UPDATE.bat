@echo off
rem Einmalige Einrichtung per USB-Kabel: danach laufen Updates ueber WLAN. Apps, Anmeldungen und Einstellungen bleiben erhalten.
setlocal
call "%~dp0Scripts\gradle_env.bat" || (pause & exit /b 1)
echo Auf der Switch: Android-Einstellungen, System, Entwickleroptionen:
echo   1. USB-Debugging einschalten
echo   2. "Rooted debugging" einschalten
echo Dann per USB-Datenkabel verbinden.
python "%~dp0Scripts\wlan_update.py" setup %*
set "E=%errorlevel%"
if not defined DMC_NOPAUSE pause
exit /b %E%
