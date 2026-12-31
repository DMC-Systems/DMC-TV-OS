# Building from source

Builds are performed on Windows. If you have not modified the source, use the prebuilt release package.

## Tools

Create a Tools directory next to the project files, or set the DMC_TOOLS environment variable to another directory.

| Tool | Version | Location in Tools |
| --- | --- | --- |
| [Eclipse Temurin JDK](https://adoptium.net) | 17 | jdk17 |
| [Gradle](https://gradle.org/releases/) | 9.9.4 | gradle |
| [Android SDK](https://developer.android.com/studio#command-line-tools-only) | Platform 35, Build-Tools 36, NDK 28.2.13676358 | android-sdk |
| [Python](https://www.python.org) with Pillow and cryptography | 3.13 | System |

## Your own signing key

The official app signing key is not included. Generate your own once and never share it. Both files are in .gitignore.

1. Save your password as the only line in System/Configuration/dmc-release.pass.
2. Generate the key using the same password:

```powershell
& "$env:DMC_TOOLS\jdk17\bin\keytool.exe" -genkeypair -keystore System\Configuration\dmc-release.jks -alias dmc -keyalg RSA -keysize 4096 -validity 10000 -dname "CN=My DMC TV OS"
```

Apps signed with your key cannot be installed over official builds. Uninstall official apps first.

## Build

1. Download [MindTheGapps 15 arm64](https://github.com/MindTheGapps/15.0.0-arm64/releases). Only its toybox utility is used.
2. Run BUILD_ALL.bat PATH\MindTheGapps-….zip. Outputs: apps in Build\APK and add-on at Build\Release\DMC-TV-OS-Addon-1.4.zip.
3. Copy the add-on to SD-Karte\Dateien\DMC-TV-OS-Addon.zip and follow the [installation guide](../README.md#installation), or install APKs using adb install -r. Populate SD-Karte\Dateien with files from System\Configuration\hekate.

## RetroDMC

1. Run python Scripts\retro_downloads.py to download cores and databases to Downloads\retro (over 200 MB).
2. Run BUILD_RETRODMC.bat to build Build\APK\RetroDMC.apk.
3. Install with adb install -r Build\APK\RetroDMC.apk, or include it with python Source\SystemIntegration\build_addon.py PATH\MindTheGapps-….zip --retro. The add-on also forwards port 445 for network sharing.

Cores come from libretro daily builds. Newer builds may behave differently. See [third-party licenses](../THIRD_PARTY.md).

## Wi-Fi updates

python Scripts\build_update_service.py creates your own update key and service. SETUP_WLAN_UPDATE.bat installs it over USB. See [Wi-Fi updates](WIFI_UPDATE.md). The release intentionally excludes this service because it has root privileges and the key holder controls the device.

## Modules

- Source/Common: design, button mapping and error logging
- Source/Launcher: DMC TV OS, remote server and GameMapper
- Source/DMCStream: DMC Stream
- Source/DMCRemote: Android remote app embedded in the launcher
- Source/TouchService: dmc_touchd touch service (C)
- Source/UpdateService: Wi-Fi update service (C and Java)
- Source/RetroDMC: RetroDMC, custom libretro runtime (C++)
- Source/SystemIntegration: recovery add-on
- Source/TouchTest: emulator test game
