@echo off
rem Spielt ein Update ueber WLAN auf die Switch. Optional: UPDATE_WLAN.bat --host 192.168.178.50
setlocal
call "%~dp0Scripts\gradle_env.bat" || (pause & exit /b 1)
python "%~dp0Scripts\wlan_update.py" update %*
set "E=%errorlevel%"
if not defined DMC_NOPAUSE pause
exit /b %E%
