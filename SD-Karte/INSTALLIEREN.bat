@echo off
setlocal
set "ADB=%~dp0platform-tools\adb.exe"
if not exist "%ADB%" for /f "delims=" %%A in ('where adb 2^>nul') do set "ADB=%%A"
if not exist "%ADB%" (echo FEHLER: adb fehlt. Den Ordner platform-tools neben diese Datei legen, siehe ANLEITUNG.md Schritt 1. & pause & exit /b 1)
set "Z=%~dp0Pakete"
echo Die Switch muss in der LineageOS-Recovery sein und per USB-Datenkabel am PC haengen.
echo Vor JEDEM Paket dort "Apply update" und "Apply from ADB" waehlen.
echo.
call :send "1 LineageOS" "%Z%\1-LineageOS.zip" || exit /b 1
if exist "%Z%\2-GoogleApps.zip" (call :send "2 Google Apps" "%Z%\2-GoogleApps.zip" || exit /b 1)
call :send "3 DMC TV OS" "%Z%\3-DMC-TV-OS.zip" || exit /b 1
echo Alles uebertragen. Auf der Switch: Zurueck-Pfeil, dann "Reboot system now".
pause
exit /b 0
:send
echo --- Paket %~1
if not exist "%~2" (echo FEHLER: %~2 fehlt. Zuerst SD_KARTE_VORBEREITEN.bat starten. & pause & exit /b 1)
echo Auf der Switch "Apply update" und "Apply from ADB" waehlen, dann hier eine Taste druecken.
echo Bei "Signature verification failed" (nur Paket 2 und 3) auf der Switch "Yes" waehlen.
pause >nul
"%ADB%" wait-for-sideload
"%ADB%" sideload "%~2"
echo Ein Ende bei 47 Prozent mit "Success", "No error" oder "Undefined error: 0" ist normal. Es zaehlt die Meldung auf der Switch.
choice /c JN /m "Hat die Switch das Paket erfolgreich installiert"
if errorlevel 2 (echo Abgebrochen. Siehe ANLEITUNG.md, Abschnitt Probleme. & pause & exit /b 1)
exit /b 0
