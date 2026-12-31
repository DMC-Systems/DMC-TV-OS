# DMC TV OS auf einer SD-Karte installieren

DMC TV OS wird nicht wie eine PC-ISO auf die Karte geschrieben. Die Karte bekommt zuerst die Startdateien, dann teilt Hekate sie auf der Switch auf, und zum Schluss installierst du das System per USB vom PC.

**Es wird nur die SD-Karte beschrieben. Alles auf der Karte geht verloren, also vorher sichern.** Wähle in Hekate nie eine eMMC-Option, dann bleibt der interne Speicher der Switch unberührt. Du handelst auf eigenes Risiko.

## Du brauchst

- Nintendo Switch V1, **ungepatcht** (RCM-fähig). Seriennummer prüfen: [Switch Serial Checker](https://suchmememanyskill.github.io/guides/switchserials/). Andere Modelle sind mit DMC TV OS nicht getestet.
- RCM Loader oder RCM-Jig mit PC
- schnelle microSD-Karte, empfohlen 64 GB oder mehr
- USB-**Datenkabel** USB-A (PC) auf USB-C (Switch). USB-C auf USB-C hat bei uns nicht funktioniert.
- Windows 10 oder 11 mit 4 GB freiem Speicher
- angesteckte Joy-Cons, die schon einmal am normalen Switch-System gekoppelt waren, und mindestens 50 % Akku

## 1. Dateien am PC vorbereiten

1. `DMC-TV-OS-1.4.zip` aus den Releases vollständig entpacken.
2. `SD_KARTE_VORBEREITEN.bat` starten. Das Skript lädt rund 1,5 GB von den offiziellen Quellen (Hekate, LineageOS 22.2, Google Apps), prüft die Prüfsummen und legt drei Ordner an: `SD-Karte-Inhalt`, `RCM-Payload` und `Pakete`. Es formatiert nichts. Der LineageOS-Server ist manchmal langsam. Nach einem Abbruch startest du das Skript einfach noch einmal, es macht dort weiter.
   - Ohne Google Apps und Play Store: in PowerShell `.\SD_KARTE_VORBEREITEN.bat -OhneGoogle`
3. Die [Android Platform-Tools von Google](https://developer.android.com/tools/releases/platform-tools) laden und so entpacken, dass `platform-tools\adb.exe` neben `INSTALLIEREN.bat` liegt.

## 2. SD-Karte befüllen

1. Karte als **FAT32** formatieren (exFAT vermeiden). **Prüfe zweimal, dass der Laufwerksbuchstabe zur Karte gehört.** Bis 32 GB geht das im Explorer. Größere Karten: Terminal als Administrator öffnen und mit dem Buchstaben deiner Karte statt `F` eingeben:

   ```powershell
   cmd /c "format F: /FS:FAT32 /A:32K /Q"
   ```

   Aktuelle Windows-11-Versionen können das. Meldet Windows, die Karte sei zu groß, nimm ein FAT32-Programm wie [Rufus](https://rufus.ie) (Startart „Nicht startfähig“, Dateisystem FAT32).
2. Den **Inhalt** von `SD-Karte-Inhalt` direkt auf die Karte kopieren. Auf der obersten Ebene liegen dann `bootloader`, `switchroot`, `DMC` und `payload.bin`.
3. Karte sicher entfernen.
4. `RCM-Payload\payload.bin` auf den RCM Loader kopieren, falls er noch kein Hekate ab Version 6.1.0 startet.

## 3. Karte in Hekate aufteilen

1. Switch ganz ausschalten, Karte einsetzen, in den RCM-Modus gehen, Payload starten.
2. **Tools → Partition SD Card**. Hekate sichert die kopierten Dateien selbst und spielt sie zurück.
3. **Android** auf den gewünschten Platz stellen (bei 64 GB etwa 48 GB, mindestens 16 GB), emuMMC und Linux auf 0. Der Rest bleibt FAT32.
4. **Next Step → Start**, Wartezeit abwarten, mit der Power-Taste bestätigen. Bei der Abfrage **Dynamic: Android 13+** wählen.
5. **Flash Android** wählen. Den Neustart in die Recovery mit **No** ablehnen.
6. Im Hauptmenü **Nyx Settings → Dump Joy-Con BT**. Es sollten 2 von 2 Joy-Cons gefunden werden.

## 4. System installieren

1. **More Configs** öffnen, **Lauter gedrückt halten** und **DMC TV OS** antippen. Erst beim Logo loslassen. Die LineageOS-Recovery startet. Reagiert der Touchscreen dort nicht: Lautstärketasten wählen, Power bestätigt.
2. **Factory reset → Format data / factory reset** und bestätigen.
3. Switch per USB verbinden und am PC `INSTALLIEREN.bat` starten.
4. Vor jedem Paket auf der Switch **Apply update → Apply from ADB** wählen. Reihenfolge: LineageOS, Google Apps, DMC TV OS. Bei Paket 2 und 3 erscheint „Signature verification failed“, das ist bei Zusatzpaketen normal: **Yes**.
5. Erst wenn **alle** Pakete installiert sind: **Reboot system now**.

## 5. Erster Start

1. Der erste Start kann bis zu 15 Minuten dauern. Danach Android einrichten (Sprache, WLAN, Konto).
2. DMC TV OS erscheint. Nacheinander A, B, X und Y drücken, damit die Nintendo-Tasten richtig zugeordnet werden.
3. **Einstellungen → Controller → Controller-Tastatur** einrichten.
4. **Einstellungen → Smartphone-Fernbedienung** einschalten, wenn du sie nutzen willst.
5. Streaming-Apps unter **Apps** aus dem Play Store installieren.

Nach jedem vollständigen Ausschalten braucht die Switch V1 wieder den RCM Loader. Nutze im Alltag Standby. Soll Hekate DMC TV OS nach 3 Sekunden selbst starten, ersetze auf der Karte `bootloader\hekate_ipl.ini` durch `DMC\hekate_ipl_autostart.ini` (umbenennen).

## Probleme

| Problem | Lösung |
| --- | --- |
| Schwarzer Bildschirm nach dem RCM Loader | Karte ganz einstecken, Payload erneut senden |
| „DMC TV OS“ fehlt in Hekate | Unter **More Configs** nachsehen. Auf der Karte muss `bootloader/ini/android.ini` liegen |
| PC findet die Switch nicht | Anderes Datenkabel (USB-A auf USB-C), direkt in die Switch statt ins Dock. Im Geräte-Manager bei „Android“ den [Google-USB-Treiber](https://developer.android.com/studio/run/win-usb) wählen |
| Übertragung endet bei 47 % | Normal, wenn die Switch Erfolg meldet |
| „LineageOS ist noch nicht installiert“ | Reihenfolge einhalten |
| „Benoetigt Android 15 (SDK 35)“ | Falsche LineageOS-Version. DMC TV OS 1.4 passt nur zu 22.2 |
| Play Store fehlt | Google Apps müssen vor dem ersten Start installiert sein. Ab Schritt 4 wiederholen |

## Von Hand statt mit dem Skript

Für Linux, macOS oder falls das Skript nicht läuft:

1. [Hekate 6.5.6](https://github.com/CTCaer/hekate/releases/tag/v6.5.6): Ordner `bootloader` aus der ZIP auf die Karte, `hekate_ctcaer_6.5.6.bin` als `payload.bin` für den RCM Loader.
2. [LineageOS 22.2 für nx_tab](https://download.lineageos.org/devices/nx_tab/builds): `boot.img`, `recovery.img`, `nx-plat.dtimg` nach `switchroot/install/`, dazu `bl31.bin`, `bl33.bin`, `boot.scr` nach `switchroot/android/`.
3. Aus dem Ordner `Dateien`: `android.ini` nach `bootloader/ini/`, `hekate_ipl.ini` nach `bootloader/`, beide `.bmp` nach `switchroot/android/`.
4. [MindTheGapps 15 arm64](https://github.com/MindTheGapps/15.0.0-arm64/releases) laden.
5. In Schritt 4 statt `INSTALLIEREN.bat` je Paket `adb sideload DATEI.zip` ausführen: LineageOS, MindTheGapps, `Dateien/DMC-TV-OS-Addon.zip`.

Grundlage ist die [offizielle LineageOS-Anleitung](https://wiki.lineageos.org/devices/nx_tab/install/variant1/).
