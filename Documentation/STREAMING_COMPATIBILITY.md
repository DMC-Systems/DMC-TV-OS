# Streaming-Kompatibilität

Stand 23.12.2026. Wir haben die Dienste nicht systematisch auf der Switch getestet. Netflix lief dort, zeitweise mit Rucklern. „Bericht“ heißt: Ein anderer Nutzer hat es öffentlich beschrieben. „Offen“ heißt: Dafür habe ich keinen Beleg.

## Rahmenbedingungen

- **Widevine:** Laut Fehlerbericht läuft nur Stufe L3. Dienste begrenzen damit meist die Auflösung, oft auf SD. Das lässt sich nicht legal umgehen.
- **Zertifizierung:** Die Switch ist kein von Google zertifiziertes Gerät. Der Play Store kann Apps ausblenden, und Apps mit strenger Play-Integrity-Prüfung können den Start verweigern. DMC TV OS umgeht das bewusst nicht.
- **HDCP:** Der Bericht nennt „HDCP None“. Einzelne Dienste können deshalb die Ausgabe über HDMI sperren.
- **Tablet-Version:** Die Apps kommen als Tablet-Apps. Nicht jede ist vollständig mit dem Controller bedienbar. Im Dock hilft dann eine USB-Maus.
- **Quelle:** [LineageOS-Issue 1329](https://github.com/LineageOS/issues/issues/1329) (nx_tab, LineageOS 22.2, Switch OLED, ohne Root)

## Dienste

Die Paketnamen sind gegen den deutschen Google Play Store geprüft.

| Dienst | Im Play Store | Wiedergabe auf Switch | Alternative bei Problemen |
| --- | --- | --- | --- |
| Netflix | ja | Bericht: flüssig, L3 | netflix.com im Browser (offen) |
| Prime Video | ja | Bericht: flüssig, L3 | primevideo.com (offen) |
| YouTube | ja | Bericht: flüssig | youtube.com |
| Twitch | ja | Bericht: flüssig | twitch.tv |
| Crunchyroll | ja | Bericht: ruckelte, behoben durch neuen SD-Scheduler. Die Korrektur wurde am 14.12.2026 in LineageOS 22.2 übernommen, unser Paket ist vom 20.12.2026 | crunchyroll.com (Seite lädt im Emulator, Wiedergabe ungetestet) |
| Disney+ | ja | offen | disneyplus.com (offen) |
| HBO Max | ja | offen | hbomax.com (offen) |
| Apple TV | ja | offen | tv.apple.com (offen) |
| Paramount+ | ja | offen | paramountplus.com (offen) |
| Joyn | ja | offen | joyn.de (offen) |
| RTL+ | ja | offen | plus.rtl.de (offen) |
| ARD Mediathek | ja | offen | ardmediathek.de (Seite lädt im Emulator) |
| ZDFmediathek | ja | offen | zdf.de (Seite lädt im Emulator) |
| Spotify | ja | offen | open.spotify.com (offen) |
| YouTube Music | ja | offen | music.youtube.com (offen) |
| Kodi, VLC, Plex, Jellyfin | ja | offen | – |

Anmeldung, Ton, Auflösung, Controller-Bedienung und Dock-Betrieb sind für alle Dienste offen.
