<div align="center">

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="Assets/Logos/dmc_tv_os_on_dark.png">
  <img src="Assets/Logos/dmc_tv_os_on_light.png" alt="DMC TV OS" width="360">
</picture>

# DMC TV OS

**Streaming · Gaming · Entertainment für Nintendo Switch**

[Download](https://github.com/DMC-Systems/DMC-TV-OS/releases/tag/v1.4) · [Installation](SD-Karte/ANLEITUNG.md) · [Features](#oberfläche) · [Changelog](Documentation/CHANGELOG.md)

| Version | Plattform | Basis |
| :---: | :---: | :---: |
| 1.4 | Nintendo Switch V1 (HAC-001) | LineageOS 22.2 / Android 15 |

</div>

DMC TV OS macht aus einer **ungepatchten Nintendo Switch V1** ein Streaming- und Gaming-Gerät für den Fernseher. Es besteht aus einer eigenen Oberfläche und eigenen Apps auf Basis von LineageOS 22.2 (Android 15, [nx_tab](https://wiki.lineageos.org/devices/nx_tab/)) und startet über [Hekate](https://github.com/CTCaer/hekate) von der SD-Karte. Das System läuft komplett von der SD-Karte, der interne Speicher bleibt unberührt.

*English: A TV-style launcher and app set for LineageOS 22.2 on an unpatched Nintendo Switch V1. Interface and docs are in German.*

![Profilauswahl](Documentation/profile_vorschau.png)

## Installieren

1. `DMC-TV-OS-1.4.zip` aus den **Releases** laden und entpacken.
2. [ANLEITUNG.md](SD-Karte/ANLEITUNG.md) folgen: SD-Karte vorbereiten, in Hekate aufteilen, System per USB installieren.

Es gibt keine ISO. Hekate, LineageOS und Google Apps lädt das beiliegende Skript direkt von den offiziellen Quellen und prüft die Prüfsummen.

## Oberfläche

- Startbildschirm mit großen Kacheln, Favoriten, zuletzt verwendeten Apps und Suche
- Profilauswahl „Wer schaut?“ mit bis zu sechs Benutzern. Jeder hat eigene Favoriten und ein eigenes Design; Apps und Anmeldungen gelten für alle.
- Hintergrund, Akzentfarbe und Kachelgröße einstellbar
- Mediathek für Filme, Serien und Musik vom Gerät oder USB-Speicher
- Eigene Einstellungen für Netzwerk, Bluetooth, Bild, Ton, Controller und Apps
- Power-Menü mit Standby, Neustart und Herunterfahren
- Bildschirmtastatur für den Controller, die in allen Apps funktioniert
- Eigenes Logo und eigene Startanimation

Streaming-Apps wie Netflix, Disney+, Prime Video, YouTube, Twitch, Crunchyroll oder Spotify installierst du aus dem Google Play Store. Ob und in welcher Auflösung ein Dienst läuft, hängt vom Anbieter ab.

## DMC Stream

<img src="Assets/AppIcons/dmcstream.png" alt="DMC Stream" width="72" align="right">

DMC Stream ist ein eigener Browser für Filme, Serien und Anime, gemacht für den Fernseher. Drei große Kacheln führen direkt zu deinen Webseiten. Voreingestellt sind ARD, ZDF und Crunchyroll; jede Adresse lässt sich ändern. DMC Stream enthält selbst keine Filme oder Serien.

- Videos im Vollbild
- Werbe- und Trackerfilter mit Zähler
- Popup-Sperre
- Verlauf und Fortsetzen der letzten Sitzung
- Verwaltung von Cookies und Webseitendaten
- Bedienung mit Controller und Touch
- Automatisches Neuladen einer Seite, sobald das Internet wieder da ist

## DMC GameMapper

Mit dem GameMapper spielst du Android-Spiele, die nur Touch-Steuerung haben, mit dem Controller. Er wandelt Tasten und Sticks in echte Berührungen um, auch mehrere gleichzeitig.

- Editor direkt über dem laufenden Spiel, bedienbar mit Touch oder Controller
- Elemente für Tasten, Analogsticks, Steuerkreuz, Trigger, Wischbewegungen und Kamera
- Größe, Position, Empfindlichkeit und Deadzone einstellbar
- Eigene Profile pro Spiel, die beim Start automatisch geladen werden
- Profile importieren und exportieren
- Controller-Test und Kalibrierung der Sticks

| Tasten | Funktion |
| --- | --- |
| 3× R3 | Editor öffnen oder schließen |
| 3× L3 | Mapping ein- oder ausschalten |
| L3 + R3 zwei Sekunden halten | Profil wechseln |

Manche Spiele erlauben laut ihren Regeln nur Touch-Steuerung. Prüfe das vorher, sonst riskierst du eine Kontosperre.

[GameMapper-Anleitung](Documentation/DMC_GAMEMAPPER.md)

## RetroDMC

![RetroDMC Vorschau](Documentation/retrodmc_vorschau.jpg)

RetroDMC ist die Gaming-Zentrale im Stil von RetroPie. Android-Spiele und Retro-Konsolen liegen in einer gemeinsamen Oberfläche.

| Unterstützte Konsolen | Experimentell, meist mit niedriger Bildrate |
| --- | --- |
| NES, SNES, Nintendo 64, Game Boy, Game Boy Color, Game Boy Advance, Nintendo DS, PlayStation, PSP, Master System, Mega Drive, Dreamcast und Arcade | GameCube, Wii, Wii U, Nintendo 3DS und PlayStation 2 |

- Cover und Beschreibungen werden automatisch geladen
- Acht Speicherplätze pro Spiel mit Vorschaubild, dazu automatisches Speichern beim Beenden. Wii U speichert nur im Spiel selbst.
- Spielmenü während des Spielens mit L + R + Minus
- Homebrew Store mit 69 freien Spielen
- Spiele vom PC kopieren, per Windows-Explorer oder Browser
- Fünf Themes, eigene Themes möglich
- Favoriten, Suche und Spielstatistik
- Direkter Zugriff auf den GameMapper für Android-Spiele

Spiele und BIOS-Dateien sind nicht enthalten. RetroDMC liegt als Quellcode bei und muss selbst gebaut werden.

[RetroDMC-Anleitung](Documentation/RETRODMC.md)

## DMC Remote

<img src="Assets/AppIcons/dmcremote.png" alt="DMC Remote" width="72" align="right">

DMC Remote macht dein Smartphone zur Fernbedienung, ohne Cloud und ohne Konto. QR-Code am Fernseher scannen, fertig.

- Läuft auf dem iPhone im Browser, für Android gibt es zusätzlich eine App
- Steuerkreuz, Touchpad und Tastatur
- Installierte Apps direkt starten
- Standby, Aufwecken und Herunterfahren
- Funktioniert nur im eigenen Heimnetz und nur mit gekoppelten Geräten

[DMC Remote-Anleitung](Documentation/DMC_REMOTE.md)

## Controller

Getestet mit Joy-Cons an der Switch. Andere Controller, etwa der Pro Controller oder Bluetooth- und USB-Controller, sind vorgesehen, aber noch nicht getestet.

## Stand

Das System läuft auf einer Switch V1 (HAC-001). Dort wurde die Version 1.0 mit der Recovery installiert und später auf 1.4 aktualisiert. Das Paket aus den Releases ist eine Neuzusammenstellung derselben Apps. Es wurde am PC geprüft, aber noch nicht als Neuinstallation auf einer Switch. Bitte melde Fehler als Issue.

Die Emulatoren wurden bisher überwiegend im Android-Emulator am PC geprüft. Master System, Game Boy Color, Dreamcast und Arcade sind noch ungetestet.

Bekannte Grenzen:

- Kopierschutz nur auf Stufe Widevine L3, Streaming-Dienste begrenzen damit meist die Auflösung. Mehr unter [STREAMING_COMPATIBILITY.md](Documentation/STREAMING_COMPATIBILITY.md).
- Nach dem Ausschalten braucht die Switch V1 wieder den RCM Loader.
- LineageOS-Systemupdates entfernen das Add-on. Danach `DMC-TV-OS-Addon.zip` in der Recovery neu installieren.
- Der GameMapper-Touch-Dienst läuft in der SELinux-Domäne `su`, weil LineageOS keine eigene dafür hat.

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
