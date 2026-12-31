@echo off
rem Laedt alles Noetige und stellt den Ordner SD-Karte-Inhalt zusammen. Formatiert nichts.
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0sd_karte.ps1" %*
if not defined DMC_NOPAUSE pause
