@echo off
rem Gemeinsame Pfade fuer alle Build-Skripte. Liegen die Werkzeuge woanders, nur DMC_TOOLS anpassen.
if not defined DMC_TOOLS for %%D in ("%~dp0..\Tools") do set "DMC_TOOLS=%%~fD"
set "JAVA_HOME=%DMC_TOOLS%\jdk17"
set "GRADLE_USER_HOME=%DMC_TOOLS%\gradle-home"
set "ANDROID_USER_HOME=%DMC_TOOLS%\android-home"
set "ANDROID_HOME=%DMC_TOOLS%\android-sdk"
set "ADB=%ANDROID_HOME%\platform-tools\adb.exe"
if not exist "%JAVA_HOME%\bin\java.exe" (echo FEHLER: Java nicht gefunden: %JAVA_HOME% & exit /b 1)
exit /b 0
