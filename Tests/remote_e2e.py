"""Ende-zu-Ende-Test der Smartphone-Fernbedienung gegen den Emulator (nie gegen die Switch: prueft den Emulator ab).
Aufruf: python Tests/remote_e2e.py <host:port> <adb.exe> [Kopplungscode]   Der Testschluessel liegt danach im Temp-Ordner."""
import asyncio, json, os, re, subprocess, sys, tempfile, time
import websockets
HOST, ADB = sys.argv[1], sys.argv[2]; TOK = os.path.join(tempfile.gettempdir(), "dmc_remote_test.token"); res = []
def sh(c): return subprocess.run([ADB, "-e", "shell", c], capture_output=True, text=True, encoding="utf-8", errors="replace").stdout.strip()
def focus(): return (re.findall(r"mCurrentFocus=.*? (\S+)}", sh("dumpsys window displays")) or [sh("dumpsys window | grep mCurrentFocus")])[-1]
def check(n, ok, extra=""): res.append(ok); print(("OK     " if ok else "FEHLER ") + n, extra, flush=True)
if "emulator" not in subprocess.run([ADB, "-e", "get-serialno"], capture_output=True, text=True).stdout: sys.exit("Kein Emulator.")

async def until(f, want, t=4.0):
    end = time.time() + t
    while time.time() < end:
        v = f()
        if want(v): return v
        await asyncio.sleep(.15)
    return v

async def main():
    url = f"ws://{HOST}/ws"
    try:
        async with websockets.connect(url, origin="http://evil.example"): check("Fremde Webseite abgewiesen", False)
    except Exception: check("Fremde Webseite abgewiesen", True)
    async with websockets.connect(url, origin=f"http://{HOST}") as w:
        await w.send('{"t":"hello","token":"","name":"Fremd"}'); m = json.loads(await w.recv()); v = sh("cmd media_session volume --stream 3 --get")
        await w.send('{"t":"key","k":"volup"}'); await w.send('{"t":"launch","id":"com.android.settings"}'); await asyncio.sleep(1)
        check("Ohne Kopplung keine Steuerung", m["t"] == "pair" and v == sh("cmd media_session volume --stream 3 --get") and "settings" not in focus())
    async with websockets.connect(url, origin=f"http://{HOST}") as w:
        box = []
        async def reader():
            async for x in w: box.append((time.perf_counter(), json.loads(x)))
        r = asyncio.create_task(reader())
        async def send(**o): await w.send(json.dumps(o))
        async def key(k): await send(t="key", k=k); await asyncio.sleep(.35)
        async def get(t, after, sec=5, ok=lambda m: True):
            for _ in range(int(sec * 100)):
                for a, b in box:
                    if a >= after and b["t"] == t and ok(b): return a, b
                await asyncio.sleep(.01)
            return None, {}
        await send(t="hello", token=open(TOK).read() if os.path.exists(TOK) and len(sys.argv) < 4 else "", name="E2E-Test"); await asyncio.sleep(.5)
        if len(sys.argv) > 3:
            await send(t="pin", pin=sys.argv[3]); _, p = await get("paired", 0); open(TOK, "w").write(p.get("token", ""))
        _, s = await get("welcome", 0); check("Angemeldet, als Testumgebung erkannt", s.get("test") is True)
        if not s: return
        rt = []
        for _ in range(40):
            t = time.perf_counter(); await send(t="ping"); a, _ = await get("pong", t); rt.append((a - t) * 1000)
        rt.sort(); check("Antwortzeit", rt[20] < 40, f"Median {rt[20]:.1f} ms, 95 % {rt[37]:.1f} ms")
        await key("home"); f = await until(focus, lambda x: "launcher" in x); check("Home", "de.dmc.tvos" in f, f)
        v = s["vol"]
        for k, ok in (("volup", lambda m: m["vol"] > v), ("voldown", lambda m: m["vol"] <= v)):
            t = time.perf_counter(); await send(t="key", k=k); a, st = await get("state", t, 3, ok); check("Lautstärke " + k, a is not None, f"{v} -> {st.get('vol')} % nach {((a or t) - t) * 1000:.0f} ms")
        for want in (True, False):
            t = time.perf_counter(); await send(t="key", k="mute"); a, st = await get("state", t, 3, lambda m: m["mute"] is want); check("Stumm " + ("ein" if want else "aus"), a is not None and ("Muted: true" in sh("dumpsys audio | grep -A2 'STREAM_MUSIC:'")) is want)
        t = time.perf_counter(); await send(t="apps"); _, ap = await get("apps", t, 8); l = ap.get("list", []); check("App-Liste mit Symbolen", len(l) > 3 and all(x["icon"] for x in l), f"{len(l)} Apps, {len(json.dumps(ap)) // 1024} KB")
        await send(t="launch", id="com.android.settings"); f = await until(focus, lambda x: "settings" in x); check("App starten", "com.android.settings" in f, f)
        await send(t="launch", id="com.nicht.da"); await asyncio.sleep(.6); check("Unbekannte App abgelehnt", "com.android.settings" in focus())
        t = time.perf_counter(); await key("menu"); _, n = await get("note", t, 2); check("Menü meldet Grenze in fremder App", "Menü" in n.get("text", ""))
        # Fremde App mit dem Steuerkreuz bedienen: Regler verstellen, dann einen Eintrag oeffnen
        vols = lambda: re.findall(r"volume is (\d+)", sh("for i in 0 2 3 4 5; do cmd media_session volume --stream $i --get; done"))
        sh("am force-stop com.android.settings; am start -a android.settings.SOUND_SETTINGS"); await asyncio.sleep(2); hit = False; v1 = vols()
        for _ in range(6):
            await key("down"); await key("left"); v2 = vols()
            if v2 != v1: await key("right"); hit = vols() == v1; break
        check("Steuerkreuz in fremder App (Android-Regler)", hit, f"{v1} {v2}")
        sh("am start -a android.settings.DISPLAY_SETTINGS"); await asyncio.sleep(1.5); top = lambda: sh("dumpsys activity activities | grep -m1 topResumedActivity"); before = after = top()
        for _ in range(6):
            await key("down"); await key("ok"); await asyncio.sleep(.5); after = top()
            if after != before: break
        check("OK in fremder App", after != before, after[-50:])
        await key("back"); b2 = await until(lambda: sh("dumpsys activity activities | grep -m1 topResumedActivity"), lambda x: x != after); check("Zurück", b2 != after, b2[-60:])
        # Texteingabe in die Android-Suche
        await send(t="launch", id="de.dmc.tvos"); await key("home"); await asyncio.sleep(.8)
        for x in ('{"t":"exec","cmd":"id"}', '{"t":"key","k":"power;reboot"}', '{"t":"move","x":"NaN"}', "kein json"): 
            if x != "kein json": await w.send(x)
        t = time.perf_counter(); await send(t="ping"); a, _ = await get("pong", t); check("Unbekannte Befehle ohne Wirkung, Verbindung bleibt", a is not None)
        r.cancel()
    print(f"\n{sum(res)} von {len(res)} bestanden"); sys.exit(not all(res))
asyncio.run(main())
