# DMC Remote

Fernbedienung für DMC TV OS im Browser des Smartphones. Der Webserver läuft in DMC TV OS selbst, ohne PC, Cloud oder Internet.

## Koppeln

1. Smartphone und Switch ins selbe WLAN bringen.
2. Am Fernseher **Einstellungen → Smartphone-Fernbedienung** öffnen.
3. QR-Code mit der Kamera scannen. Der Code enthält die Kopplung, ein Scan genügt. Alternativ `http://<IP>:8080` oder `http://dmctv.local:8080` öffnen und den sechsstelligen Code eintippen.

**iPhone und iPad:** Adresse in Safari öffnen → Teilen → **Zum Home-Bildschirm**. Die App vom Home-Bildschirm starten und erst dort mit dem Code koppeln, weil iOS die Daten von Safari und Home-Bildschirm-Apps trennt.

**Android:** Chrome → Menü ⋮ → **Zum Startbildschirm hinzufügen**. Ohne HTTPS öffnet Chrome das als normale Seite. Für Vollbild die App installieren: `http://<IP>:8080/DMC-Remote.apk`. Sie findet den Fernseher selbst und nutzt die Lautstärketasten des Smartphones.

## Bedienung

| Bereich | Funktion |
| --- | --- |
| Steuerkreuz | Richtungen und OK, Halten wiederholt |
| Touchpad | ein Finger bewegt, Tippen klickt, zwei Finger scrollen, zwei Finger tippen = Rechtsklick, rechter Rand scrollt |
| Apps | startet installierte Apps |
| Tastatursymbol | Texteingabe; leuchtet rot, wenn am Fernseher ein Textfeld aktiv ist |
| Ein/Aus | Standby, Aufwecken, Herunterfahren mit Rückfrage |

Oben steht, womit du verbunden bist. Orange **TESTUMGEBUNG** bedeutet Emulator auf dem PC, sonst steht dort der Gerätename der Switch.

## Technik

- Eingaben laufen über den Android-Bedienungshilfedienst „DMC Power-Menü und Fernbedienung“: Systemtasten, Gesten und Texteingabe über offizielle Schnittstellen. Android startet ihn beim Hochfahren. Er liest keine Bildschirminhalte.
- HTTP und WebSocket auf Port 8080 (belegt: bis 8085), nur IPv4. Quelltext: `Source/Launcher/src/main/java/de/dmc/tvos/remote`.
- Wiedergabetasten gehen an DMC Player und DMC Stream, sonst an die aktive Android-Mediensitzung.

## Sicherheit

- Verbindungen nur aus privaten Netzen. Fremde Webseiten und fremde Hostnamen werden abgewiesen. Keine Portfreigabe.
- Der Code gilt nur, solange er am Fernseher angezeigt wird, und danach noch höchstens fünf Minuten. Nach fünf Fehlversuchen gibt es einen neuen Code und eine Sperre ab 30 Sekunden.
- Von gekoppelten Geräten wird nur ein Hash gespeichert. Entfernen trennt sofort.
- Feste Befehlsliste, keine Shell, kein Dateizugriff.
- Die Verbindung ist HTTP und damit nur durch die WLAN-Verschlüsselung geschützt. Wer schon im WLAN ist, könnte mitlesen. Passwörter gib deshalb besser mit der Controller-Tastatur ein.

## Grenzen

- **Rechtsklick** ist langes Drücken an der Zeigerposition. Einen echten rechten Mausklick lässt Android für Apps nicht zu.
- **Menü** wirkt in DMC TV OS und DMC Stream. Andere Apps erhalten die Taste nicht.
- Smartphone-Versionen von Streaming-Apps reagieren oft schlecht auf das Steuerkreuz. Dort das Touchpad nehmen.
- Spulen hängt davon ab, ob die App diese Tasten unterstützt.
- Vibration gibt es auf Android; auf dem iPhone nur, wenn iOS es zulässt.
- **Aufwecken** geht nur aus dem Standby und nur am Strom. Nach dem Herunterfahren braucht die Switch V1 den RCM Loader.
