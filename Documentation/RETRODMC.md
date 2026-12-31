# RetroDMC 0.2

Gaming-Zentrale für DMC TV OS: Android-Spiele und Retro-Konsolen in einer Oberfläche im Stil von RetroPie. Start über die App-Übersicht.

## Erste Schritte

1. RetroDMC öffnen, **Plus → Netzwerkfreigabe → Freigabe** einschalten.
2. Am Windows-PC den angezeigten Pfad in die Adresszeile des Explorers eingeben, zum Beispiel `\\192.168.178.50\RetroDMC`. Benutzername und Passwort stehen auf der Switch.
3. ROMs in `ROMs` und dort in den Ordner der Konsole kopieren. Sie erscheinen von selbst, Cover und Beschreibung folgen.

Klappt der Explorer nicht, öffnet `http://ADRESSE:8085` den Web-Dateimanager mit derselben Anmeldung. Freie Spiele zum Ausprobieren: **Plus → Homebrew Store**.

## Bedienung

| Taste | Funktion |
| --- | --- |
| A, B | Öffnen, zurück |
| X | Optionen zum Spiel, im Hauptmenü Zufallsspiel |
| Y | Favorit, im Hauptmenü Suche |
| L, R | Nächster Anfangsbuchstabe |
| Minus | Suche und Filter |
| Plus | Menü |
| **L + R + Minus** | Spielmenü während eines Emulator-Spiels |

Andere Kombination: **Einstellungen → Controller**. L3, R3 (GameMapper) und ZL + L + R3 (reserviert) werden nirgends benutzt. Ohne Controller öffnen drei Finger auf dem Bildschirm oder Esc das Spielmenü.

- **DS und 3DS im Dock:** Rechter Stick bewegt einen Zeiger, R3 tippt.
- **Mehrspieler:** Wer zuerst drückt, ist Spieler 1. Plätze tauschen: Spielmenü → Controller und Tasten.
- **Android-Spiele:** Tasten legst du mit X → Key Mapper öffnen. Zurück zu RetroDMC: L3 und R3 zwei Sekunden halten → Zu RetroDMC wechseln.

## Konsolen

| Konsole | Emulator | Lizenz | Test im Android-Emulator |
| --- | --- | --- | --- |
| NES | FCEUmm | GPLv2 | Bild, Steuerung, Speichern, Fortsetzen |
| SNES | Snes9x | nicht kommerziell | Bild |
| N64 | Mupen64Plus-Next | GPLv2 | Bild |
| Game Boy | Gambatte | GPLv2 | Bild |
| Game Boy Color | Gambatte | GPLv2 | nicht getestet |
| GBA | mGBA | MPL 2.0 | Bild |
| DS | melonDS DS | GPLv3 | Bild |
| PlayStation | PCSX-ReARMed | GPLv2 | Bild |
| PSP | PPSSPP | GPLv2 | Bild |
| Mega Drive | Genesis Plus GX | nicht kommerziell | startet, Bild nicht kontrolliert |
| Master System | Genesis Plus GX | nicht kommerziell | nicht getestet |
| Dreamcast | Flycast | GPLv2 | nicht getestet |
| Arcade | FBNeo | nicht kommerziell | nicht getestet |
| GameCube, Wii (experimentell) | Dolphin | GPLv2 | Bild |
| Wii U (experimentell) | Cemu | MPL 2.0 | zwei freie Programme mit Bild |
| 3DS (experimentell) | Citra | GPLv2 | braucht OpenGL ES 3.2, nur auf der Switch prüfbar |
| PS2 (experimentell) | Play! | MIT | braucht OpenGL ES 3.2, nur auf der Switch prüfbar |

Die Emulatoren sind unveränderte Fassungen von buildbot.libretro.com, Quelltexte unter github.com/libretro. „Nicht kommerziell“ heißt: weitergeben ja, verkaufen nein. **Auf der echten Switch ist noch kein Emulator geprüft.** Bei PS2, GameCube, Wii, Wii U und 3DS ist mit niedriger Bildrate zu rechnen.

**BIOS** ist nirgends Pflicht. Empfohlene Dateien nennt **Einstellungen → Emulatoren → Konsole**, sie gehören nach `RetroDMC/BIOS`. ROMs aus 7z- und RAR-Archiven vorher entpacken, ZIP geht bei Modulkonsolen direkt. Arcade-Spiele müssen zur FBNeo-Version passen.

## Wii U

- Dateien nach `ROMs/WiiU`: `.wua`, `.rpx`, `title.tmd` mit Ordner, `.wud`, `.wux`.
- Verschlüsselte Abbilder (`.wud`, `.wux`) brauchen deine eigenen Schlüssel in `BIOS/Cemu/keys.txt`. RetroDMC liefert keine mit.
- **Minus + L3** wechselt zwischen Fernseh- und GamePad-Bild. Rechter Stick wird in Spielen als Stick benutzt, das GamePad tippst du auf dem Touchscreen.
- Schnellspeichern gibt es nicht, der Emulator unterstützt es nicht. Speichere im Spiel.
- Beim ersten Start eines Spiels ruckelt es, weil Shader übersetzt werden.
- Bildfilter gibt es hier nicht, Seitenverhältnis und Lautstärke schon.

## Spielstände

- Normale Spielstände liegen in `Saves/<Konsole>`, Schnellspeicherstände in `Saves/States`.
- Acht Plätze je Spiel mit Vorschaubild, dazu ein automatischer beim Beenden. Beim nächsten Start fragt RetroDMC, ob es dort weitergeht.
- Vor jedem Start wird ein geänderter Spielstand nach `Backups` gesichert, zehn Fassungen bleiben.
- Schnellspeicherstände können nach einem Emulator-Update unbrauchbar werden. Speichere wichtige Fortschritte zusätzlich im Spiel.

## Eigene Themes

Ordner oder ZIP mit `theme.json` nach `RetroDMC/Themes`. Vorlagen: `Source/RetroDMC/src/main/assets/themes`. Optional: `logos/<Kürzel>.png`, `backgrounds/<Kürzel>.jpg` (Kürzel: nes, snes, n64, gb, gbc, gba, nds, 3ds, gc, wii, ps1, ps2, psp, wiiu, ms, md, dc, arcade) und Schriften.

| Feld | Werte |
| --- | --- |
| `carousel` | `strip`, `wheel`, `column` |
| `list` | `detail`, `grid` |
| `animation` | `slide`, `zoom`, `fade` |
| `backdrop` | `art`, `grid`, `waves`, `dots`, `plain` |

## Technik

- Android-App mit eigener Laufzeit für libretro-Kerne (`Source/RetroDMC/src/main/jni/retro.cpp`). Jedes Spiel läuft in einem eigenen Prozess, ein Absturz beendet nur das Spiel.
- Eigener SMB-2.1-Server mit NTLMv2 und Pflicht-Signatur, eine Freigabe, ein Benutzer, nur private Adressen. Er signiert, verschlüsselt aber nicht. Windows spricht nur Port 445 an, `dmc_retro.rc` leitet ihn auf 4450 um.
- Spieldaten: libretro-database (CC BY-SA 4.0, liegt bei). Cover: libretro-thumbnails auf GitHub. Beschreibungen: Wikipedia (CC BY-SA 4.0). Übertragen werden nur Spiel- und Konsolennamen. Abschaltbar unter **Einstellungen → Allgemein**.
- Store: 69 Spiele vom Homebrew Hub mit offener Lizenz, jede Datei per SHA-256 geprüft. Neu erzeugen: `python Scripts/build_store.py`.
- Bauen: `BUILD_RETRODMC.bat`. Tests: `Tests/retro`. Für den Emulator: Gradle mit `-PretroAbi=x86_64`.

## Noch nicht enthalten

PC Remote Play, PS4 Remote Play, RetroAchievements und Online-Netplay sind noch nicht gebaut und tauchen deshalb in der App nicht auf. Die Leistungsanzeige zeigt nur, was Android der App liefert: FPS, CPU des Spiels, RAM, Akku, Verbrauch. GPU-Werte bleiben weg, weil das Auslesen als Ursache für den Hänger vom 24.12. in Frage kommt. Das Spielmenü gibt es nur in Emulator-Spielen, bei Android-Spielen übernimmt der GameMapper.
