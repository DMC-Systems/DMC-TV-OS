# Selbst bauen

Gebaut wird unter Windows. Ohne Änderungen am Code brauchst du das nicht, nimm dann das fertige Paket aus den Releases.

## Werkzeuge

Lege einen Ordner `Tools` neben die Projektdateien oder setze die Umgebungsvariable `DMC_TOOLS` auf einen anderen Ordner.

| Werkzeug | Version | Ort in `Tools` |
| --- | --- | --- |
| [Eclipse Temurin JDK](https://adoptium.net) | 17 | `jdk17` |
| [Gradle](https://gradle.org/releases/) | 9.9.4 | `gradle` |
| [Android SDK](https://developer.android.com/studio#command-line-tools-only) | Platform 35, Build-Tools 36, NDK 28.2.13676358 | `android-sdk` |
| [Python](https://www.python.org) mit Pillow und cryptography | 3.13 | System |

## Eigener Signaturschlüssel

Der Schlüssel der offiziellen Apps ist nicht enthalten. Erzeuge einmalig einen eigenen und gib ihn nie weiter. Beide Dateien stehen in `.gitignore`.

1. Passwort als einzige Zeile in `System/Configuration/dmc-release.pass` speichern.
2. Schlüssel mit demselben Passwort erzeugen:

```powershell
& "$env:DMC_TOOLS\jdk17\bin\keytool.exe" -genkeypair -keystore System\Configuration\dmc-release.jks -alias dmc -keyalg RSA -keysize 4096 -validity 10000 -dname "CN=Mein DMC TV OS"
```

Apps mit deinem Schlüssel lassen sich nicht über die offiziellen Apps installieren. Entferne die offiziellen vorher.

## Bauen

1. [MindTheGapps 15 arm64](https://github.com/MindTheGapps/15.0.0-arm64/releases) laden. Daraus wird nur das Hilfsprogramm `toybox` verwendet.
2. `BUILD_ALL.bat PFAD\MindTheGapps-….zip` starten. Ergebnis: Apps in `Build\APK` und Add-on in `Build\Release\DMC-TV-OS-Addon-1.4.zip`.
3. Add-on nach `SD-Karte\Dateien\DMC-TV-OS-Addon.zip` kopieren und der [Anleitung](../SD-Karte/ANLEITUNG.md) folgen, oder die APKs mit `adb install -r` aufspielen. Den Ordner `SD-Karte\Dateien` ergänzt du mit den Dateien aus `System\Configuration\hekate`.

## RetroDMC

1. `python Scripts\retro_downloads.py` lädt Emulator-Kerne und Datenbanken nach `Downloads\retro` (über 200 MB).
2. `BUILD_RETRODMC.bat` baut `Build\APK\RetroDMC.apk`.
3. Mit `adb install -r Build\APK\RetroDMC.apk` installieren oder beim Add-on `--retro` angeben: `python Source\SystemIntegration\build_addon.py PFAD\MindTheGapps-….zip --retro`. Das Add-on leitet dann auch Port 445 für die Netzwerkfreigabe um.

Die Kerne kommen aus dem täglichen Build von libretro. Neuere Fassungen können sich anders verhalten. Lizenzen: [THIRD_PARTY.md](../THIRD_PARTY.md).

## Updates über WLAN

`python Scripts\build_update_service.py` erzeugt deinen eigenen Update-Schlüssel und den Dienst, `SETUP_WLAN_UPDATE.bat` richtet ihn per USB ein. Siehe [WLAN_UPDATE.md](WLAN_UPDATE.md). Das Release-Paket enthält diesen Dienst absichtlich nicht: Er hat Root-Rechte, und wer den Schlüssel hat, kontrolliert das Gerät.

## Module

- `Source/Common`: Design, Tastenbelegung, Fehlerprotokoll
- `Source/Launcher`: DMC TV OS mit Fernbedienungs-Server und GameMapper
- `Source/DMCStream`: DMC Stream
- `Source/DMCRemote`: Android-App der Fernbedienung, wird in den Launcher eingebettet
- `Source/TouchService`: Touch-Dienst `dmc_touchd` (C)
- `Source/UpdateService`: Dienst für WLAN-Updates (C und Java)
- `Source/RetroDMC`: RetroDMC mit eigener libretro-Laufzeit (C++)
- `Source/SystemIntegration`: Add-on für die Recovery
- `Source/TouchTest`: Testspiel für den Emulator
