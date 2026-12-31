# Troubleshooting

| Problem | Solution |
| --- | --- |
| Black screen after RCM loader | Insert the card fully, resend the payload and check the loader's payload slot. |
| DMC TV OS missing | Check More Configs rather than Launch; bootloader/ini/android.ini must be on the FAT32 partition. |
| Message at top left of boot logo | Files under switchroot/ are missing or Flash Android was skipped. Repeat partitioning/flash steps in the [installation guide](../README.md#installation). |
| Recovery does not start | Hold Volume Up before tapping and release when the logo appears. |
| Touch does not work in recovery | Navigate with volume buttons and confirm with Power. |
| Add-on: “LineageOS ist noch nicht installiert” | Install in order: LineageOS, Google Apps, add-on. |
| Add-on: “Zu wenig Platz” | Skip the add-on and install apps in DMC/APK normally. Then select DMC TV OS as the home app in Settings → Apps. |
| No Play Store | Google Apps must be installed before first boot. Format data in recovery and repeat the system installation. |
| A and B swapped | Settings → Controller → Relearn buttons (Tasten neu anlernen). |
| A and B swapped in other apps | Android maps Nintendo buttons by position. Our mapping applies to DMC TV OS, DMC Stream and the controller keyboard only. |
| Joy-Cons do not connect | Repeat Dump Joy-Con BT in Hekate and restart, or pair in Bluetooth settings. |
| 5 GHz Wi-Fi fails | Use 2.4 GHz or router channel 40 or below. |
| Standby does not respond | Enable the DMC Power Menu and Remote accessibility service (DMC Power-Menü und Fernbedienung). |
| Remote does not load | Both devices must be on the same non-guest Wi-Fi. Try the IP address instead of dmctv.local. Ensure local device-to-device communication is permitted. |
| IP address changes | Reserve the Switch's IPv4 address in your router. |
| Android reports a restricted setting when enabling the service | Check Android's accessibility and app settings for DMC TV OS. Enable the service only if you trust the installed build. |
| Cannot wake from standby | Requires power and Standby reachable enabled (Im Standby erreichbar: Ein). Otherwise use Power or the controller. |
| Incomplete DMC Stream website | Test with ad filtering off, then try desktop view or allow third-party cookies where necessary. |
| Google or Apple sign-in window does not open | Settings → Allow pop-ups after user input (Popups nach eigener Eingabe erlauben). Google sometimes blocks embedded-browser sign-in. |
| High battery drain in standby | Add alarms_disable=1 to bootloader/ini/android.ini. Notifications will no longer wake the device. |

Menu labels in v1.4 may be German.
