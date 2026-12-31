"""Ende-zu-Ende-Test des DMC GameMapper im Emulator: virtueller Controller -> GameMapper -> Touch-Dienst -> Testspiel (Source/TouchTest).
Aufruf: python Tests/mapper_e2e.py [Teil ...]   Teile: play kinds editor robust system remote   (ohne Angabe: alle ausser remote und Neustart)"""
import json, os, re, subprocess, sys, time
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from vpad import Mouse, Pad
ADB = os.path.join(os.environ.get("DMC_TOOLS", os.path.join(os.path.dirname(os.path.dirname(os.path.abspath(__file__))), "Tools")), "android-sdk", "platform-tools", "adb.exe"); L = "de.dmc.tvos.launcher"; T = "de.dmc.touchtest"; res = []
SHOTS = os.environ.get("DMC_SHOTS")
def run(*a): return subprocess.run([ADB, "-e", *a], capture_output=True, text=True, encoding="utf-8", errors="replace").stdout
def sh(c): return run("shell", c)
def check(n, ok, extra=""): res.append(bool(ok)); print(("OK     " if ok else "FEHLER ") + n, extra, flush=True)
def shot(n):
    if SHOTS: subprocess.run([ADB, "-e", "exec-out", "screencap -p"], stdout=open(os.path.join(SHOTS, n + ".png"), "wb"))
def clear(): time.sleep(.25); sh("logcat -c")  # erst ankommen lassen, was noch unterwegs ist
def log(): time.sleep(.25); return [l for l in sh("logcat -d -v raw -s DMCTT:*").splitlines() if not l.startswith("---")]
def touches(l=None):
    """[(Art, Finger, {id: (x, y)})] in Promille der Bildflaeche"""
    return [(m[1], int(m[2]), {int(a): (int(b), int(c)) for a, b, c in re.findall(r"(\d+):(-?\d+),(-?\d+)", m[3])}) for m in (re.match(r"touch (\w+) (\d+) t\d+ l\d+ (.*)", x) for x in (l or log())) if m]
def held(t):
    s = set()
    for a, i, _ in t:
        if a == "down": s.add(i)
        elif a == "up": s.discard(i)
        elif a == "cancel": s.clear()
    return s
def windows(): return [x for x in ("Editor", "Status", "Hinweis", "DMC GameMapper", "Tasten") if x in sh("dumpsys window windows | grep -oE 'DMC (GameMapper Editor|GameMapper|Status|Hinweis|Tasten)'")]
def active(): return "Status" in windows()
def editor(): return "Editor" in windows()
def near(a, b, d=12): return abs(a[0] - b[0]) <= d and abs(a[1] - b[1]) <= d
def el(kind, inp, x, y, **k): return {"kind": kind, "input": inp, "x": x, "y": y, "x2": x, "y2": y, **k}
def profiles(*ps, prefs=None):
    """Legt Profile direkt an (Emulator mit Root) und startet den Dienst neu."""
    sh(f"am force-stop {L}"); d = f"/data/data/{L}/files/gamemapper"
    own = sh(f"stat -c %U /data/data/{L}").strip(); sh(f"mkdir -p {d}; rm -f {d}/*")
    for i, (name, app, els, extra) in enumerate(ps):
        p = {"id": f"00000000-0000-4000-8000-{i:012d}", "name": name, "app": app, "width": 1280, "height": 720, "elements": els, **extra}
        open(f"_p.json", "w", encoding="utf-8").write(json.dumps(p)); run("push", "_p.json", f"{d}/{p['id']}.json"); os.remove("_p.json")
    x = "<?xml version='1.0' encoding='utf-8' standalone='yes' ?><map><boolean name=\"seeded\" value=\"true\" />" + "".join(f'<{t} name="{k}" value="{v}" />' for k, (t, v) in (prefs or {}).items()) + "</map>"
    open("_x.xml", "w").write(x); run("push", "_x.xml", f"/data/data/{L}/shared_prefs/gamemapper.xml"); os.remove("_x.xml")
    sh(f"chown -R {own}:{own} {d} /data/data/{L}/shared_prefs/gamemapper.xml; chmod 700 {d}; chmod 600 {d}/*; restorecon -R /data/data/{L}; settings put secure enabled_accessibility_services ''; settings put secure enabled_accessibility_services {L}/de.dmc.tvos.PowerService"); time.sleep(1.5)
def game(fresh=True):
    if fresh: sh(f"am force-stop {T}")
    sh(f"am start -n {T}/.MainActivity"); time.sleep(1.6 if fresh else 1)
ARENA = [el("STICK", "LS", .15, .72, radius=.15), el("STICK", "RS", .86, .68, radius=.15, option=True), el("BUTTON", "R1", .85, .9), el("BUTTON", "R2", .755, .81, threshold=.5), el("BUTTON", "L1", .69, .91)]

def play():
    profiles(("Arena", T, ARENA, {})); game(); p = Pad(ADB)
    try:
        clear(); p.triple("L3"); check("L3 dreimal schaltet ein, Hinweis und Symbol sichtbar", {"Status", "Hinweis"} <= set(windows())); shot("play_on"); clear()
        p.axis(x=1); time.sleep(.1); p.axis(ry=-1); time.sleep(.1); p.down("R1"); time.sleep(.15); shot("play_three")
        t = touches(); last = t[-1][2] if t else {}
        check("Drei Finger gleichzeitig (bewegen, zielen, Aktion)", len(last) == 3 and len(held(t)) == 3, last)
        check("Stick setzt in der Mitte an und zieht zum Rand", t and near(t[0][2][t[0][1]], (150, 720)) and any(near(v, (150 + 84, 720)) for v in last.values()), t[0] if t else "")
        check("Position von Zielstick und Taste stimmt", any(near(v, (860, 680 - 150)) for v in last.values()) and any(near(v, (850, 900)) for v in last.values()))
        p.up("R1"); time.sleep(.15); check("Taste loslassen hebt nur diesen Finger", len(held(touches())) == 2)
        p.axis(ry=0); p.axis(x=0); time.sleep(.2); l = log(); check("Loslassen beendet alle Beruehrungen, kein Abbruch durch Android", not held(touches(l)) and not any(a == "cancel" for a, _, _ in touches(l)))
        check("Spiel erhaelt waehrenddessen keine Controller-Eingaben", not any(x.startswith(("key", "stick")) for x in l), [x for x in l if x.startswith(("key", "stick"))][:4])
        clear(); p.axis(l2=0, r2=.3); time.sleep(.1); a = len(held(touches())); p.axis(r2=.8); time.sleep(.1); b = len(held(touches())); p.axis(r2=0); time.sleep(.1); check("Trigger-Schwelle 50 %", (a, b, len(held(touches()))) == (0, 1, 0), (a, b))
        clear(); p.down("L1"); time.sleep(.8); a = held(touches()); p.up("L1"); time.sleep(.1); check("Gedrueckt halten", a and not held(touches()))
        clear(); p.tap("L1", .005); t = touches(); check("Sehr kurzer Druck kommt an", [x[0] for x in t if x[0] != "move"] == ["down", "up"])
        import math; clear()
        for i in range(120): p.axis(x=math.cos(i / 8), y=math.sin(i / 8)); time.sleep(.008)
        p.axis(x=0, y=0); time.sleep(.2); t = touches(); r = [math.hypot((q[0] - 150) * 1.7778, q[1] - 720) for a, i, d in t if a == "move" for q in d.values()]
        check("Kreisbewegung fluessig, Radius konstant, alle Diagonalen", len(r) > 20 and 140 < min(r[1:]) and max(r) < 158 and not held(t), f"{len(r)} Bewegungen, Radius {min(r[1:]):.0f} bis {max(r):.0f}")
        clear(); p.triple("L3"); check("L3 dreimal schaltet aus", not active()); clear(); p.axis(x=1); p.tap("R1"); p.axis(x=0); time.sleep(.2); l = log(); check("Danach gehen Tasten und Sticks wieder direkt an die App", not touches(l) and any("BUTTON_R1" in x for x in l) and any(x.startswith("stick") for x in l))
        latency(p)
    finally: p.close()

def latency(p):
    """Zeit vom Kernel-Ereignis des Controllers bis zum Kernel-Ereignis des virtuellen Touchscreens und bis zur App."""
    p.triple("L3"); time.sleep(.6); ev = re.findall(r"(/dev/input/event\d+)\s+name:\s+\"(?:DMC GameMapper Touch|.*Virtual Pro)", sh("getevent -pl"))
    g = subprocess.Popen([ADB, "-e", "shell", "-tt", "timeout 6 getevent -t"], stdout=subprocess.PIPE, stdin=subprocess.DEVNULL, text=True); time.sleep(.5); clear()
    for _ in range(40): p.down("L1"); time.sleep(.05); p.up("L1"); time.sleep(.04)
    out = g.communicate()[0]; keys = []; tch = []
    for m in re.finditer(r"\[\s*([\d.]+)\] (/dev/input/event\d+): (\w+) (\w+) (\w+)", out):
        if m[2] in ev and m[3] == "0001" and m[4] == "0136" and m[5] == "00000001": keys.append(float(m[1]))
        if m[2] in ev and m[3] == "0001" and m[4] == "014a" and m[5] == "00000001": tch.append(float(m[1]))
    d = sorted((min((t for t in tch if t >= k), default=9e9) - k) * 1000 for k in keys); app = sorted(int(x.split(" l")[1].split()[0]) for x in log() if x.startswith("touch down"))
    check("Verzoegerung", len(d) >= 38 and d[len(d) // 2] < 12, f"Controller bis virtueller Touch: Median {d[len(d) // 2]:.1f} ms, 95 % {d[int(len(d) * .95)]:.1f} ms; weiter bis zur App: Median {app[len(app) // 2]} ms" if d else "keine Daten")
    p.triple("L3")

def lone():
    profiles(("Arena", T, ARENA, {})); game(); p = Pad(ADB); latency(p); p.close()

def kinds():
    profiles(("Arten", T, [el("DPAD", "DPAD", .2, .7, radius=.1), el("SWIPE", "N", .4, .5, x2=.7, y2=.5, ms=150), el("CAMERA", "RS", .7, .4, radius=.2, sens=1.0), el("BUTTON", "S", .5, .9), el("BUTTON", "E", .6, .9)], {"note": ""}), ); game(); p = Pad(ADB)
    try:
        p.triple("L3"); clear(); p.axis(hx=1, hy=-1); time.sleep(.15); t = touches(); q = list(t[-1][2].values())[0] if t else (0, 0); p.axis(hx=0, hy=0); time.sleep(.1); check("Steuerkreuz diagonal", near(q, (200 + 40, 700 - 71)) and not held(touches()), q)
        clear(); p.tap("N"); time.sleep(.3); t = touches(); xs = [list(d.values())[0][0] for _, _, d in t]; check("Wischgeste von Start bis Ende, genau einmal", t and near((xs[0], 500), (400, 500)) and abs(xs[-1] - 700) < 12 and xs == sorted(xs) and [a for a, _, _ in t if a == "down"] == ["down"] and not held(t), f"{len(t)} Ereignisse")
        clear(); p.axis(rx=1); time.sleep(1); p.axis(rx=0); time.sleep(.1); t = touches(); n = sum(a == "down" for a, _, _ in t); check("Kamera zieht und fasst nach", n >= 2 and not held(t) and all(560 < q[0] < 840 for _, _, d in t for q in d.values()), f"{n} Ansaetze")
        clear(); p.down("S"); p.down("E"); time.sleep(.1); t = touches(); check("Nintendo-Lage: B unten, A rechts", t and near(t[0][2][t[0][1]], (500, 900)) and len(held(t)) == 2); p.up("S", "E")
    finally: p.close()
    for kind in ("ps5", "xbox", "usb"):
        p = Pad(ADB, kind)
        try:
            if not active(): p.triple("L3")
            time.sleep(.3); clear(); p.down("S"); time.sleep(.1); t = touches(); p.up("S"); a, b = p.ax[0]; p.send(3, 16, 1); time.sleep(.1); t2 = touches(); p.send(3, 16, 0); time.sleep(.1)
            check(f"Controller-Typ {kind}: untere Taste und Kreuz", t and near(t[0][2][t[0][1]], (500, 900)) and any(near(q, (256, 700)) for _, _, d in t2 for q in d.values()) and not held(touches()), t[:1])
        finally: p.close()

def new_element(p, n):
    p.tap("W"); time.sleep(.25); [p.dpad("down") for _ in range(n)]; p.tap("E"); time.sleep(.25)
def saved(): return [json.loads(x) for x in sh(f"for f in /data/data/{L}/files/gamemapper/*.json; do cat $f; echo; done").splitlines() if x.strip()]
def edit():
    profiles(); game(); p = Pad(ADB)
    try:
        clear(); p.triple("R3"); check("R3 dreimal oeffnet den Editor", editor()); new_element(p, 2); new_element(p, 0); p.tap("R1"); time.sleep(.2); p.axis(x=1, y=1); time.sleep(.4); p.axis(x=0, y=0); time.sleep(.1); [p.dpad("left") for _ in range(3)]; shot("edit")
        p.tap("START"); time.sleep(.3); s = saved()
        check("Nur mit Controller angelegt, Taste erkannt, gespeichert", len(s) == 1 and [(e["kind"], e["input"]) for e in s[0]["elements"]] == [("STICK", "LS"), ("BUTTON", "R1")] and s[0]["app"] == T, [(e["kind"], e["input"], e["x"], e["y"]) for e in s[0]["elements"]] if s else ""); e1 = s[0]["elements"][1]
        p.tap("SELECT"); p.tap("START"); time.sleep(.3); a = len(saved()[0]["elements"]), saved()[0]["elements"][1:]; [p.tap("SELECT") for _ in range(4)]; p.tap("START"); time.sleep(.3); b = len(saved()[0]["elements"]); check("Rueckgaengig", a[0] == 2 and a[1][0]["x"] != e1["x"] and b < 2, (a[0], b))
        l = log(); check("Spiel laeuft weiter: keine Pause, kein Fokusverlust, keine Eingaben", not any(x in ("pause", "focus false") for x in l) and not touches(l) and not any("BUTTON_" in x and "THUMBR" not in x or x.startswith("stick") for x in l), [x for x in l if "THUMBR" not in x and "CENTER" not in x][:5])
        if not saved()[0]["elements"]: new_element(p, 2)
        # Touch: Stick verschieben (steht bei 20 %, 70 %)
        sh("input swipe 256 504 500 400 400"); time.sleep(.3); p.tap("START"); time.sleep(.3); e = saved()[0]["elements"][0]; check("Element per Touch verschoben", near((e["x"] * 1000, e["y"] * 1000), (391, 556), 20), (e["x"], e["y"]))
        p.triple("R3"); time.sleep(.3); check("R3 dreimal schliesst den Editor", not editor() and "DMC GameMapper" not in windows())
        clear(); p.triple("L3"); time.sleep(.3); clear(); p.axis(x=1); time.sleep(.1); p.axis(x=0); time.sleep(.1); t = touches(); check("Neues Profil wirkt sofort an der verschobenen Stelle", t and near(t[0][2][t[0][1]], (391, 556), 20), t[:1])
        p.triple("R3"); time.sleep(.3); clear(); p.axis(x=1); time.sleep(.3); p.axis(x=0); time.sleep(.1); check("Editor waehrend aktivem Mapping: keine Spieleingaben", editor() and not touches()); p.tap("S"); time.sleep(.4); shot("edit_ask"); p.dpad("down"); p.tap("E"); time.sleep(1); check("Verwerfen schliesst, Mapping laeuft weiter", active() and not editor())
        clear(); p.down("L3", "R3"); time.sleep(1.5); a = "DMC GameMapper" in windows(); time.sleep(.8); b = "DMC GameMapper" in windows(); p.up("L3", "R3"); time.sleep(.3); shot("profiles"); check("L3 und R3 zwei Sekunden halten oeffnet die Profilauswahl", not a and b); p.tap("S"); time.sleep(.6); check("Zurueck schliesst sie, Mapping laeuft weiter", active() and "GameMapper" not in "".join(windows()))
        for _ in range(2): p.tap("R3")
        time.sleep(.9); p.tap("R3"); time.sleep(.3); check("Zwei Druecke und Pause loesen nichts aus", not editor())
    finally: p.close()

def robust():
    profiles(("Arena", T, ARENA, {}), ("Zweites", T, [el("BUTTON", "R1", .3, .3)], {})); game(); p = Pad(ADB)
    p.triple("L3"); clear(); p.axis(x=1); p.down("R1"); time.sleep(.2); a = held(touches()); p.close(); time.sleep(.3); check("Controller getrennt: Finger sofort losgelassen", len(a) == 2 and not held(touches()), a)
    p = Pad(ADB)
    try:
        clear(); p.down("R1"); time.sleep(.1); check("Wieder verbunden: Mapping laeuft ohne Zutun weiter", len(held(touches())) == 1); p.up("R1"); time.sleep(.1)
        clear(); p.axis(x=1); time.sleep(.15); sh("input keyevent HOME"); time.sleep(1.2); check("App-Wechsel: Finger losgelassen, Mapping aus", not held(touches()) and not active(), touches()[-1:]); p.axis(x=0)
        game(False); time.sleep(.5); check("Zurueck im Spiel: Profil und Mapping wieder da", active())
        clear(); p.axis(x=1); time.sleep(.1); p.triple("L3"); check("Ausschalten bei gehaltenem Stick laesst los", not held(touches()) and not active()); p.axis(x=0)
        # Schneller Profilwechsel
        p.down("L3", "R3"); time.sleep(2.2); p.up("L3", "R3"); time.sleep(.3); p.dpad("down"); p.tap("E"); time.sleep(.8); clear(); p.down("R1"); time.sleep(.15); t = touches(); p.up("R1"); check("Profilwechsel wirkt sofort", t and near(t[0][2][t[0][1]], (300, 300)), t[:1])
        p.down("L3", "R3"); time.sleep(2.2); p.up("L3", "R3"); time.sleep(.3); p.dpad("up"); p.tap("E"); time.sleep(.8)
        clear(); p.axis(x=1); time.sleep(.1); sh("pkill dmc_touchd"); time.sleep(.3); a = held(touches()); p.axis(x=0); time.sleep(6.5); p.axis(x=1); time.sleep(.1); p.axis(x=0); time.sleep(2.5)
        if not active(): p.triple("L3"); time.sleep(.5)
        clear(); p.down("R1"); time.sleep(.15); t = held(touches()); p.up("R1"); check("Touch-Dienst stirbt: keine haengenden Finger, danach wieder nutzbar", not a and len(t) == 1, (a, t))
        clear(); p.axis(x=1); p.down("R1"); time.sleep(.1); sh(f"kill -9 $(pidof {L})"); time.sleep(.4); check("Systemdienst stirbt: Finger losgelassen", not held(touches())); p.up("R1"); p.axis(x=0)
    finally: p.close()

def system():
    profiles(("Arena", T, ARENA, {}), prefs={"autoOn": ("boolean", "true"), "labels": ("boolean", "true")}); game(); p = Pad(ADB)
    try:
        check("Automatik: Profil beim App-Start geladen und aktiviert", active()); shot("labels")
        for w, h, d in ((1920, 1080, 280), (1600, 1200, 260), (1280, 720, 213)):
            p.axis(x=1); sh(f"wm size {w}x{h}; wm density {d}"); time.sleep(1.8); p.axis(x=0); time.sleep(.1); clear(); p.down("R1"); time.sleep(.15); t = touches(); p.up("R1"); time.sleep(.1)
            # Am Rand verankert: Abstand vom rechten Rand in Bildhoehen gleich
            x = 1000 - .15 * (16 / 9) * h / w * 1000; check(f"Aufloesung {w} x {h}: Position passt, nichts haengt", t and near(t[0][2][t[0][1]], (x, 900)) and not held(touches()), t[:1])
        shot("labels2")
    finally: sh("wm size reset; wm density reset"); p.close()

def mouse():
    """Der Joy-Con-Dienst der Switch bewegt mit dem rechten Stick eine Maus und klickt mit ZR."""
    profiles(("Arena", T, ARENA, {})); game(); p = Pad(ADB)
    def scene(q):
        clear(); p.axis(x=1); time.sleep(.15)
        for i in range(8): p.axis(rx=.8, ry=-.5); q.move(12, -8); time.sleep(.02)
        p.axis(r2=1); q.send(1, 272, 1); time.sleep(.15); a = touches(); q.send(1, 272, 0); p.axis(r2=0); time.sleep(.1); p.axis(rx=0, ry=0); time.sleep(.1); b = touches(); p.axis(x=0); time.sleep(.1); return a, b, touches()
    try:
        q = Mouse(ADB, "Andere Maus"); p.triple("L3"); time.sleep(.3); a, b, c = scene(q); print("       Gegenprobe mit fremder Maus:", [x[0] for x in a if x[0] == "cancel"] and "Android bricht Beruehrungen ab" or "kein Abbruch", len(held(a)), "Finger"); p.triple("L3"); q.close()
        q = Mouse(ADB); clear(); q.move(5, 5); q.click(); check("Ohne Mapping arbeitet die Maus normal", any(x[0] == "down" for x in touches()))
        p.triple("L3"); time.sleep(.3); a, b, c = scene(q)
        check("Laufen, zielen und ZR gleichzeitig: drei Finger, kein Abbruch", len(held(a)) == 3 and not any(x[0] == "cancel" for x in c), a[-1:]); check("Nach ZR laeuft die Figur weiter", len(held(b)) == 1 and near(list(b[-1][2].values())[0], (234, 720)), b[-1:]); check("Danach haengt nichts", not held(c))
        q.close(); q = Mouse(ADB); time.sleep(1.2); a, b, c = scene(q); check("Auch nach neu verbundenen Joy-Cons", len(held(a)) == 3 and not any(x[0] == "cancel" for x in c))
        p.triple("L3"); clear(); q.click(); check("Nach dem Ausschalten ist die Maus wieder frei", any(x[0] == "down" for x in touches())); q.close()
    finally: p.close()

def remote():
    """DMC Remote bedient den Editor. Braucht den Testschluessel aus remote_e2e.py."""
    import asyncio, tempfile, websockets
    profiles(); game(); run("forward", "tcp:18080", "tcp:8080"); p = Pad(ADB); h = "127.0.0.1:18080"
    async def go():
        async with websockets.connect(f"ws://{h}/ws", origin=f"http://{h}") as w:
            async def s(**o): await w.send(json.dumps(o)); await asyncio.sleep(.3)
            async def k(x): await s(t="key", k=x)
            await s(t="hello", token=open(os.path.join(tempfile.gettempdir(), "dmc_remote_test.token")).read(), name="Test"); check("DMC Remote verbunden", json.loads(await w.recv())["t"] == "welcome")
            p.triple("R3"); clear(); await k("ok"); [await k("down") for _ in range(2)]; await k("ok"); await k("right"); await k("right"); shot("remote")
            await k("menu"); [await k("right") for _ in range(3)]; await k("ok"); await asyncio.sleep(.4); shot("remote_name")
            await s(t="text", **{"del": 40, "s": ""}); await s(t="text", **{"del": 0, "s": "Vom Handy"}); await k("enter"); await asyncio.sleep(.4); q = saved()
            check("Steuerkreuz und Tastatur der Fernbedienung: Element angelegt, Profil benannt", len(q) == 1 and q[0]["name"] == "Vom Handy" and q[0]["elements"][0]["kind"] == "STICK" and q[0]["elements"][0]["x"] > .2, [(x["name"], len(x["elements"])) for x in q])
            # Touchpad: Zeiger in der Mitte beginnt, auf den Stick ziehen und klicken geht an den Editor statt ans Spiel
            await s(t="move", x=300, y=-300); await s(t="click", b=1); await asyncio.sleep(.3); check("Zeiger und Klick treffen den Editor, nicht das Spiel", editor() and not touches())
            n = 0
            while editor() and n < 4: await k("back"); await asyncio.sleep(.3); n += 1
            await asyncio.sleep(.2); check("Zurueck schliesst den Editor", not editor(), windows())
            clear(); await s(t="move", x=-200, y=200); await s(t="click", b=1); t = touches(); check("Danach klickt die Fernbedienung wieder ins Spiel", [a for a, _, _ in t] == ["down", "up"], t)
            p.triple("L3"); time.sleep(.3); clear(); p.axis(x=1); await k("volup"); await k("voldown"); t = touches(); check("Lautstaerke der Fernbedienung stoert das Mapping nicht", len(held(t)) == 1); p.axis(x=0); time.sleep(.2); clear(); await s(t="click", b=1); p.down("L1"); time.sleep(.1); p.up("L1"); check("Klick bei aktivem Mapping, nichts haengt", not held(touches()))
            await k("home"); await asyncio.sleep(1); check("Home der Fernbedienung beendet das Mapping", not active() and "launcher" in sh("dumpsys window | grep mCurrentFocus"))
    try: asyncio.run(go())
    finally: p.close()

if __name__ == "__main__":
    if "emulator" not in run("get-serialno"): sys.exit("Kein Emulator.")
    sh(f"rm -f /data/data/{L}/files/fehler.log"); q = Pad(ADB)
    if "Vendor_057e_Product_2008.kl" not in sh("dumpsys input"): q.close(); sys.exit("Tastenlayout der Switch fehlt im Emulator: adb remount, dann Vendor_057e_Product_2008.kl und .idc aus dem LineageOS-Abbild nach /vendor/usr kopieren.")
    q.close()
    for n in sys.argv[1:] or ["play", "kinds", "editor", "robust", "system"]: print(f"--- {n}"); {"play": play, "latency": lone, "kinds": kinds, "editor": edit, "robust": robust, "system": system, "remote": remote, "mouse": mouse}[n]()
    e = sh(f"cat /data/data/{L}/files/fehler.log 2>/dev/null"); check("Kein Fehler im Protokoll", not e, e[:1500])
    print(f"\n{sum(res)} von {len(res)} bestanden"); sys.exit(not all(res))
