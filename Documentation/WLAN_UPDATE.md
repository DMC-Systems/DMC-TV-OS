# Updates über WLAN

Der PC spielt neue Versionen über das Heimnetz auf die Switch, ohne Kabel, Debugging-Schalter und Abfragen. Apps, Anmeldungen und Einstellungen bleiben erhalten.

## Einmalig einrichten (letztes Mal Kabel)

1. Android-Einstellungen → **System → Entwickleroptionen**: **USB-Debugging** und **Rooted debugging** einschalten.
2. Switch per USB-Datenkabel verbinden, am PC `SETUP_WLAN_UPDATE.bat` starten.
3. Fragt die Switch, Haken bei „Von diesem Computer immer zulassen“ setzen und zulassen. Das kann zweimal kommen.
4. Die Switch startet neu. Erscheint Hekate, **DMC TV OS** wählen.
5. Kabel abziehen, beide Schalter wieder ausschalten.

Klappt das Kabel nicht: **Debugging über WLAN** einschalten, „Gerät mit einem Kopplungscode koppeln“, dann `adb pair ADRESSE:PORT CODE`, `adb connect` und `wlan_update.py setup --serial ADRESSE:PORT`. Nach dem Umschalten auf Root ändert sich der Port, dann neu verbinden und die Einrichtung wiederholen.

## Update

`UPDATE_WLAN.bat` starten. Die Switch muss an und im selben Netz sein. Im Standby ist sie nur am Strom erreichbar.

Das Tool vergleicht Prüfsummen und überträgt nur, was sich geändert hat. Neu gestartet wird nur, wenn sich Systemdateien ändern. Danach prüft es alles noch einmal.

| Befehl | Zweck |
| --- | --- |
| `python Scripts\wlan_update.py status` | Versionen, Akku, ausstehende Änderungen |
| `python Scripts\wlan_update.py update` | Update aufspielen |
| `python Scripts\wlan_update.py update --host 192.168.178.50` | Adresse vorgeben |
| `python Scripts\wlan_update.py log` | Ergebnis des letzten Updates |
| `python Scripts\wlan_update.py run "Befehl"` | Befehl mit Root-Rechten ausführen, zur Fehlersuche |

Ohne `--host` nimmt das Tool die letzte Adresse, dann `dmctv.local`, dann sucht es im eigenen Netz.

## Sicherheit

- Der Dienst `dmc_updated` hat Root-Rechte und lauscht auf Port 8099, nur für private IPv4-Adressen.
- Jeder Auftrag ist mit `System/Configuration/dmc-update.key` signiert und an eine einmalige Zufallszahl gebunden. Ohne diesen Schlüssel nimmt die Switch nichts an.
- **Wer die Schlüsseldatei hat und im selben Netz ist, hat volle Kontrolle über die Switch.** Gib sie nicht weiter. Geht sie verloren, richtest du per Kabel neu ein.
- Die Übertragung ist gegen Veränderung geschützt, aber nicht verschlüsselt.
- Ab Launcher 1.3 lässt sich der Dienst ausschalten: **Einstellungen → Updates → Updates über WLAN**.
- Er hängt nicht vom Launcher ab. Auch ein fehlerhafter Launcher lässt sich deshalb über WLAN ersetzen.

## Probleme

| Meldung | Lösung |
| --- | --- |
| Switch nicht gefunden | Switch aufwecken, WLAN prüfen, Adresse aus **Einstellungen → Smartphone-Fernbedienung** mit `--host` angeben |
| Schlüssel wird abgelehnt | Einrichtung per Kabel wiederholen |
| Verbindung brach ab | `wlan_update.py log` und `status`. Halb übertragene Updates werden nie ausgeführt |
| Nach einem LineageOS-Systemupdate nicht mehr erreichbar | Dabei wird die Partition `product` ersetzt. Add-on über die Recovery installieren oder die Einrichtung wiederholen |

Test im Emulator: `python Tests\wlan_update_e2e.py emulator-5600 reboot`
