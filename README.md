<div align="center">

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="Assets/Logos/dmc_tv_os_on_dark.png">
  <img src="Assets/Logos/dmc_tv_os_on_light.png" alt="DMC TV OS" width="360">
</picture>

# DMC TV OS

**Streaming · Gaming · Entertainment für Nintendo Switch**

[Download](https://github.com/DMC-Systems/DMC-TV-OS/releases/tag/v1.4) · [Installation](SD-Karte/ANLEITUNG.md) · [Features](#enthalten) · [Changelog](Documentation/CHANGELOG.md)

| Version | Plattform | Basis |
| :---: | :---: | :---: |
| 1.4 | Nintendo Switch V1 (HAC-001) | LineageOS 22.2 / Android 15 |

</div>

DMC TV OS macht aus einer **ungepatchten Nintendo Switch V1** ein Streaming-Gerät für den Fernseher. Es besteht aus einer eigenen Oberfläche und eigenen Apps auf Basis von LineageOS 22.2 (Android 15, [nx_tab](https://wiki.lineageos.org/devices/nx_tab/)) und startet über [Hekate](https://github.com/CTCaer/hekate) von der SD-Karte. Der interne Speicher bleibt unberührt.

*English: A TV-style launcher and app set for LineageOS 22.2 on an unpatched Nintendo Switch V1. Interface and docs are in German.*

![Profilauswahl](Documentation/profile_vorschau.png)

## Installieren

1. `DMC-TV-OS-1.4.zip` aus den **Releases** laden und entpacken.
2. [ANLEITUNG.md](SD-Karte/ANLEITUNG.md) folgen: SD-Karte vorbereiten, in Hekate aufteilen, System per USB installieren.

Es gibt keine ISO. Hekate, LineageOS und Google Apps lädt das beiliegende Skript direkt von den offiziellen Quellen und prüft die Prüfsummen.

## Enthalten

- **DMC-TV-Launcher:** Startbildschirm für Controller und Touch, Profile, Suche, Controller-Tastatur
- **DMC Stream:** Browser mit Zeigersteuerung und Werbefilter
- **[DMC Remote](Documentation/DMC_REMOTE.md):** Smartphone als Fernbedienung
- **[DMC GameMapper](Documentation/DMC_GAMEMAPPER.md):** Touch-Spiele mit dem Controller
- **[RetroDMC](Documentation/RETRODMC.md):** Oberfläche für Emulatoren, nur als Quellcode zum Selbstbauen. Spiele, BIOS-Dateien und Schlüssel sind nicht dabei.

## Stand

Das System läuft auf einer Switch V1 (HAC-001). Dort wurde die Version 1.0 mit der Recovery installiert und später auf 1.4 aktualisiert. Das Paket aus den Releases ist eine Neuzusammenstellung derselben Apps. Es wurde am PC geprüft, aber noch nicht als Neuinstallation auf einer Switch. Bitte melde Fehler als Issue.

Bekannte Grenzen:

- Kopierschutz nur auf Stufe Widevine L3, Streaming-Dienste begrenzen damit meist die Auflösung. Mehr unter [STREAMING_COMPATIBILITY.md](Documentation/STREAMING_COMPATIBILITY.md).
- Nach dem Ausschalten braucht die Switch V1 wieder den RCM Loader.
- LineageOS-Systemupdates entfernen das Add-on. Danach `DMC-TV-OS-Addon.zip` in der Recovery neu installieren.
- Der GameMapper-Touch-Dienst läuft in der SELinux-Domäne `su`, weil LineageOS keine eigene dafür hat.

## Gaming mit RetroDMC

![RetroDMC Vorschau](Documentation/retrodmc_vorschau.jpg)

RetroDMC vereint Android-Spiele und klassische Konsolen in einer controllerfreundlichen Oberfläche. Das Modul wird als Quellcode bereitgestellt; der eigenständige Build ist in der [RetroDMC-Dokumentation](Documentation/RETRODMC.md) beschrieben. Die dort aufgeführten Emulatoren wurden noch nicht auf echter Switch-Hardware verifiziert.

## Dokumentation

| Bereich | Anleitung |
| --- | --- |
| Installation | [SD-Karte einrichten](SD-Karte/ANLEITUNG.md) |
| Profile | [Benutzerprofile](Documentation/PROFILE.md) |
| Fernbedienung | [DMC Remote](Documentation/DMC_REMOTE.md) |
| Gaming | [GameMapper](Documentation/DMC_GAMEMAPPER.md) · [RetroDMC](Documentation/RETRODMC.md) |
| Updates | [WLAN-Update](Documentation/WLAN_UPDATE.md) |
| Streaming | [Kompatibilität](Documentation/STREAMING_COMPATIBILITY.md) |
| Entwicklung | [Build Guide](Documentation/BUILD_GUIDE.md) |
| Hilfe | [Troubleshooting](Documentation/TROUBLESHOOTING.md) |

## Selbst bauen

Siehe [BUILD_GUIDE.md](Documentation/BUILD_GUIDE.md).

## Rechtliches

Kein Produkt von Nintendo, Google, LineageOS, Switchroot oder den genannten Streaming-Diensten und nicht mit ihnen verbunden. Alle Marken gehören ihren Inhabern. DMC TV OS enthält keine Spiele, keine Schlüssel und umgeht keinen Kopierschutz der Streaming-Dienste. Fremde Bestandteile: [THIRD_PARTY.md](THIRD_PARTY.md). Nutzung auf eigenes Risiko.
