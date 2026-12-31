# Fehlerbehebung

| Problem | Lösung |
| --- | --- |
| Schwarzer Bildschirm nach dem RCM Loader | Karte ganz einstecken, Payload erneut senden, Payload-Platz am Loader prüfen. |
| „DMC TV OS“ fehlt | Unter **More Configs** nachsehen, nicht unter **Launch**. Auf der FAT32-Partition muss `bootloader/ini/android.ini` liegen. |
| Meldung oben links beim Bootlogo | Dateien unter `switchroot/` fehlen oder „Flash Android“ wurde ausgelassen. Teil B ab Schritt 5 wiederholen. |
| Recovery startet nicht | Lauter schon vor dem Antippen halten und erst beim Logo loslassen. |
| Touch geht in der Recovery nicht | Lautstärketasten wählen, Power bestätigt. |
| Add-on: „LineageOS ist noch nicht installiert“ | Reihenfolge einhalten: LineageOS, Google Apps, Add-on. |
| Add-on: „Zu wenig Platz“ | Add-on weglassen und `DMC/APK` normal installieren. Danach **Einstellungen → Anwendungen → DMC TV OS als Startbildschirm**. |
| Play Store fehlt | Google Apps müssen vor dem ersten Start installiert sein. In der Recovery Daten formatieren und Teil C wiederholen. |
| A und B sind vertauscht | **Einstellungen → Controller → Tasten neu anlernen** |
| In anderen Apps sind A und B vertauscht | Android ordnet Nintendo-Tasten nach Position zu. Unsere Belegung gilt nur für DMC TV OS, DMC Stream und die Controller-Tastatur. |
| Joy-Cons verbinden sich nicht | In Hekate **Dump Joy-Con BT** wiederholen, neu starten, sonst in den Bluetooth-Einstellungen koppeln. |
| WLAN mit 5 GHz geht nicht | 2,4 GHz nutzen oder am Router Kanal 40 oder niedriger wählen. |
| Standby reagiert nicht | „DMC Power-Menü und Fernbedienung“ in den Bedienungshilfen einschalten. |
| Fernbedienung lädt nicht | Smartphone und Switch müssen im selben WLAN sein, nicht im Gast-WLAN. Die IP-Adresse statt `dmctv.local` probieren. Im Router darf „WLAN-Geräte dürfen untereinander kommunizieren“ nicht ausgeschaltet sein. |
| Adresse ändert sich | Im Router der Switch immer dieselbe IPv4-Adresse zuweisen. |
| Android meldet „Eingeschränkte Einstellung“ beim Einschalten des Dienstes | Android-Einstellungen → Apps → DMC TV OS → Menü ⋮ → **Eingeschränkte Einstellungen zulassen**. |
| Aufwecken aus dem Standby geht nicht | Geht nur am Strom und mit **Im Standby erreichbar: Ein**. Sonst Power-Taste oder Controller. |
| Webseite in DMC Stream unvollständig | Werbefilter testweise ausschalten, dann Desktop-Ansicht oder Cookies von Drittanbietern einschalten. |
| Anmeldung über Google oder Apple öffnet kein Fenster | **Einstellungen → Popups nach eigener Eingabe erlauben**. Google sperrt die Anmeldung in eingebetteten Browsern teilweise selbst. |
| Hoher Akkuverbrauch im Standby | In `bootloader/ini/android.ini` die Zeile `alarms_disable=1` ergänzen. Benachrichtigungen wecken das Gerät dann nicht mehr. |
