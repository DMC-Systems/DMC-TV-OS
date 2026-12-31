# Änderungen

## RetroDMC 0.2 (25.12.2026)

- Wii U als experimentelle Konsole (Cemu), dafür Vulkan-Ausgabe in der Emulator-Laufzeit
- Renderziel und Rückgabe-Bild für Vulkan-Kerne, OpenGL-Kerne unverändert

## 1.4 (25.12.2026)

- **RetroDMC 0.1:** Gaming-Zentrale mit Android-Spielen, 17 Konsolen, Netzwerkfreigabe, Homebrew Store, Themes und Statistik, siehe `RETRODMC.md`
- Launcher: RetroDMC in der App-Übersicht, angelernte Tasten gelten auch dort
- GameMapper lässt sich aus RetroDMC öffnen und führt dorthin zurück. In RetroDMC schaltet er den Mausmodus der Joy-Cons aus.
- WLAN-Update überträgt große Apps in Stücken und richtet die Rechte von RetroDMC ein
- System-Add-on 1.4 enthält RetroDMC

## 1.3 (24.12.2026)

- **Profile:** Nach dem Einschalten fragt DMC TV OS „Wer schaut?“. Bis zu sechs Benutzer mit eigenen Favoriten und eigenem Design, siehe `PROFILE.md`
- Hilfe zum Entfernen der Android-Code-Abfrage, Wisch-Sperrbildschirm wird übersprungen
- **Updates über WLAN** vom PC, einmalige Einrichtung per Kabel

## 1.2.2 (24.12.2026)

- GameMapper schaltet den Mausmodus der Joy-Cons während Mapping und Editor aus. Rechter Stick und ZR kommen dadurch im Spiel an.

## 1.2.1 (24.12.2026)

- Mausklicks der Joy-Cons brechen laufende Berührungen nicht mehr ab
- Lage des Touchscreens wird je Auflösung gespeichert, das Einschalten geht schneller

## 1.2 (24.12.2026)

- **DMC GameMapper:** Touch-Spiele mit dem Controller steuern, mit Multi-Touch, transparentem Editor und Profilen
- Neuer Bereich **Einstellungen → Gaming** mit Profilen, Controller-Test, Kalibrierung, Tastenkombinationen, Import, Export und Diagnose
- Neuer Touch-Dienst `dmc_touchd` im System-Add-on
- DMC Remote bedient auch den Mapping-Editor
- Der DMC-Systemdienst wertet jetzt Controller-Tasten aus und erkennt die App im Vordergrund. Bildschirminhalte liest er weiterhin nicht.
- Lange Einstellungslisten laufen nicht mehr über die Kopfzeile

## 1.1 (24.12.2026)

- **DMC Remote:** Smartphone-Fernbedienung als Web-App direkt aus DMC TV OS, dazu eine Android-App
- Neuer Bereich **Einstellungen → Smartphone-Fernbedienung** mit QR-Code, Kopplungscode und Geräteliste
- Der bisherige Dienst „DMC Power-Menü“ heißt jetzt „DMC Power-Menü und Fernbedienung“ und führt Tasten, Zeiger und Texteingabe aus
- DMC Stream: Wiedergabe, Pause und Spulen per Fernbedienung, Zeiger beschleunigt bei schnellem Tippen
- Die Home-Taste schließt offene Menüs im Launcher

## 1.0 (23.12.2026)

- DMC-TV-Launcher: Home, Apps, Mediathek, Einstellungen, Suche, Favoriten, Power-Menü, Controller-Test
- Controller-Tastatur für alle Apps
- Anlernen der Nintendo-Tasten beim ersten Start
- DMC Stream für Android mit integriertem Browser, Zeigersteuerung, Werbefilter, Popup-Sperre und Verlauf
- Logo, Icons, Bootlogo, Startanimation
- System-Add-on für die LineageOS-Recovery
- Booteintrag „DMC TV OS“ für Hekate 6.5.6
