# DMC GameMapper

Steuert Touch-Spiele mit dem Controller. Der GameMapper gehört zum System und ist in jeder App erreichbar, eine eigene App gibt es nicht.

## Schnellstart

1. Spiel öffnen, **R3 dreimal** drücken. Der Editor liegt durchsichtig über dem laufenden Spiel.
2. **Y** fügt ein Element hinzu. Bei Tasten drückst du danach einfach die gewünschte Taste.
3. Element auf den Knopf des Spiels schieben, mit **+** speichern, mit **B** schließen.
4. **L3 dreimal** schaltet das Mapping ein und aus.

| Kombination | Funktion |
| --- | --- |
| R3 dreimal kurz | Editor öffnen und schließen |
| L3 dreimal kurz | Mapping ein und aus |
| L3 und R3 zwei Sekunden halten | Profilauswahl |

R3 und L3 heißt: Stick hineindrücken. Tasten, Haltedauer und Tempo änderst du unter **Einstellungen → Gaming → Tastenkombinationen**.

## Editor

| | Controller (Nintendo) | Touch |
| --- | --- | --- |
| Element wählen | L und R | antippen |
| Verschieben | linker Stick, fein mit dem Steuerkreuz | ziehen |
| Größe oder Radius | rechter Stick | roter Punkt oder zwei Finger |
| Eigenschaften | A, dann ▲ ▼ und ◀ ▶ | Liste am Rand |
| Neues Element | Y | + Element |
| Werkzeugleiste | X | antippen |
| Speichern, Rückgängig, Schließen | +, −, B | Werkzeugleiste |

Mit DMC Remote bedienst du den Editor über Steuerkreuz, OK, Zurück, Menü (Werkzeugleiste) und Touchpad. Profilnamen lassen sich mit der Smartphone-Tastatur tippen.

## Elemente

- **Button:** tippt oder hält, solange du die Taste drückst. Die Größe dient nur der Übersicht, berührt wird die Mitte.
- **Trigger:** wie Button, mit einstellbarer Schwelle.
- **Analogstick:** setzt in der Mitte an und zieht bis zum Radius. „Richtung beim Loslassen halten“ verhindert, dass ein Zielstick beim Zurückfedern die Richtung verliert. Ziehst du langsam zur Mitte, brichst du wie gewohnt ab.
- **Steuerkreuz:** ein gemeinsamer Joystick oder vier Tasten. „In vier Buttons aufteilen“ macht jede Richtung frei verschiebbar.
- **Wischgeste:** Start- und Endpunkt, Dauer, Distanz. Ein Druck ergibt genau eine Bewegung.
- **Kamera:** zieht den Finger, solange der Stick ausgelenkt ist, und fasst am Rand nach.

„Nur für diesen Controller“ speichert Belegung, Deadzone und Empfindlichkeit getrennt für das angeschlossene Modell.

## Profile

Verwaltung unter **Einstellungen → Gaming → Profile verwalten**: neu, laden, umbenennen, App zuweisen, duplizieren, Standard, exportieren, löschen. Exporte liegen in `Downloads/DMC GameMapper`. Importierte Profile überschreiben nichts.

Startet eine App mit eigenem Profil, wird es geladen. **Mapping beim Start der App einschalten** aktiviert es zusätzlich sofort. Beim Verlassen der App endet das Mapping, bei der Rückkehr läuft es weiter.

Positionen sind Anteile des Bildes. Bei anderem Seitenverhältnis bleiben Elemente am Rand verankert. Alternativen im Editor unter **Profil → Bei anderem Seitenverhältnis**.

## Brawl Stars

Die mitgelieferte Vorlage ist **ungetestet**, ihre Positionen sind geschätzt. Linker Stick bewegt, rechter Stick zielt und schießt beim Loslassen, R Gadget, ZR Super, L Hypercharge. Schiebe die Elemente im Editor auf die echten Knöpfe.

**Risiko:** Laut [Everyeye](https://www.everyeye.it/notizie/giocare-brawl-stars-controller-ps5-ps4-713665.html) lässt Supercell nur Touch-Steuerung zu und kann Konten sperren. Eine offizielle Aussage dazu wurde nicht gefunden. Der GameMapper verbirgt sich nicht und ändert nichts am Spiel.

## Grenzen

- Berührst du den Bildschirm, während das Mapping Finger hält, bricht Android eine der beiden Eingaben ab. Taste loslassen und neu drücken.
- Während das Mapping aktiv ist, erreichen Controller-Tasten das Spiel nicht. HOME und Lautstärke gehen immer. Zum Tippen mit der Controller-Tastatur das Mapping kurz ausschalten.
- Beim Dreifachdruck kommen die drei Stick-Drücke bei ausgeschaltetem Mapping auch in der App an. Lege auf L3 und R3 im Profil besser nichts Wichtiges.
- **Mausmodus der Joy-Cons:** LineageOS bewegt mit dem rechten Stick eine Maus, ZR klickt. In diesem Modus erhält kein Spiel den rechten Stick. Der GameMapper schaltet ihn bei aktivem Mapping und im Editor aus und danach wieder ein.
- Höchstens zehn Finger gleichzeitig, 48 Elemente je Profil.
- Den Anschluss leitet DMC TV OS ab, weil Android ihn nicht nennt. Joy-Cons und Pro Controller meldet der Joy-Con-Dienst immer gleich.
- Unbekannte Controller können Achsen vertauscht melden. Prüfe sie im Controller-Test.
- „Tasten im Spiel einblenden“ kostet etwas Grafikleistung und ist deshalb aus.
- Nach einem LineageOS-Update fehlt der Touch-Dienst, dann das Add-on in der Recovery neu installieren.

## Technik

Controller → Android (Tastenlayout des Geräts) → DMC-Systemdienst → `dmc_touchd` → Linux uinput → Android → Spiel.

DMC TV OS ist selbst Android. Es gibt also keine Laufzeitumgebung zwischen Linux und Spiel, und Wayland oder X11 spielen keine Rolle. Die Overlays sind Fenster des Systemdienstes und nehmen dem Spiel nie den Fokus.

- **Warum ein eigener Touch-Dienst?** Android bricht Touch-Gesten einer Bedienungshilfe bei jeder erfassten Stick-Bewegung ab. Das zeigt der Systemcode von Android 15. Deshalb erzeugt ein 10 KB großes Programm einen echten virtuellen Touchscreen mit zehn Fingern.
- **Rechte:** Es läuft als Benutzer `nobody` mit Zugriff auf `/dev/uinput`, aber in der SELinux-Domäne `su`, weil LineageOS keine eigene Domäne dafür mitbringt. Es wertet keine Eingaben aus, nimmt nur Verbindungen des DMC-Launchers an und schaltet den Mausmodus der Joy-Cons über `persist.vendor.joycond.rsmouse`.
- **Sicherheit gegen hängende Finger:** Endet die Verbindung, lässt der Dienst alles los. Dasselbe passiert bei App-Wechsel, Controller-Trennung, Standby und Auflösungswechsel.
- **Ausrichtung:** Einmal je Auflösung misst DMC TV OS mit drei unsichtbaren Berührungen in einem eigenen Fenster, wo der Touchscreen liegt.
- Quelltext: `Source/Launcher/.../mapper`, `Source/TouchService`, Testspiel `Source/TouchTest`.
