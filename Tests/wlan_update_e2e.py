"""Ende-zu-Ende-Test der Updates ueber WLAN im Emulator (nie gegen die Switch).
Vorbereitung: Emulator mit -writable-system, "adb remount", "adb emu redir add tcp:8099:8099", dann: python Scripts/wlan_update.py setup --serial emulator-5600 --host 127.0.0.1
Aufruf: python Tests/wlan_update_e2e.py <adb-Seriennummer> [reboot]"""
import json, os, socket, struct, subprocess, sys, time
R = os.path.dirname(os.path.dirname(os.path.abspath(__file__))); sys.path.insert(0, os.path.join(R, "Scripts")); sys.stdout.reconfigure(encoding="utf-8")
import wlan_update as W
H = "127.0.0.1"; S = sys.argv[1]; assert S.startswith("emulator-"); res = []
def adb(*c): return subprocess.run([W.ADB, "-s", S, *c], capture_output=True, text=True, encoding="utf-8", errors="replace").stdout
def sh(c): return adb("shell", c)
def check(n, ok, extra=""): res.append(bool(ok)); print(("OK     " if ok else "FEHLER ") + n, extra if not ok else "", flush=True)
def fails(f):
    try: f(); return ""
    except W.Error as e: return str(e)
def raw(head, sig=None, data=b"", replay=None, cut=False):
    with socket.create_connection((H, W.PORT), 5) as s:
        s.settimeout(25); r = s.makefile("rb"); n = bytes.fromhex(r.readline().split()[2].decode()); used = sig or W.sign(W.PROTO + (replay or n) + head)
        s.sendall(struct.pack(">I", len(head)) + head + struct.pack(">I", len(used)) + used + data)
        if cut: s.shutdown(socket.SHUT_WR)
        return n, used, r.read().decode("utf-8", "replace")
J = lambda script, files=(), **k: json.dumps({"files": list(files), "script": script, **k}).encode()
adb("root"); time.sleep(3); assert "uid=0" in sh("id"), "adb root fehlt"
T = "/data/local/tmp/e2e_marke"; sh(f"rm -f {T}*")

c, l = W.job(H, "id; echo ä; exit 3", show=None); check("Signierter Auftrag laeuft als root, Exitcode und Umlaute kommen an", c == 3 and "uid=0" in l[0] and l[1] == "ä", (c, l))
from cryptography.hazmat.primitives import hashes; from cryptography.hazmat.primitives.asymmetric import ec
h = J(f"touch {T}1"); bad = ec.generate_private_key(ec.SECP256R1()).sign(W.PROTO + h, ec.ECDSA(hashes.SHA256()))
o = {raw(h, bad)[2].strip() for _ in range(5)}; check("Fremder Schluessel wird abgelehnt", o == {"DENIED"}, o)
check("Zehn Auftraege hintereinander, keine Antwort geht verloren", all(W.job(H, f"echo {i}", show=None) == (0, [str(i)]) for i in range(10)))
n, sig, o = raw(J("true")); check("Aufgezeichneter Auftrag laesst sich nicht wiederholen", "END 0" in o and raw(J("true"), sig)[2].strip() == "DENIED")
check("Signatur zu alter Zufallszahl wird abgelehnt", raw(h, replay=n)[2].strip() == "DENIED")
check("Muell statt Signatur wird abgelehnt", raw(h, b"x" * 70)[2].strip() in ("", "DENIED"))
o = raw(J(f"touch {T}2", [{"name": "x", "size": 3, "sha256": W.sha(b"abc")}]), data=b"abd")[2]; check("Beschaedigte Datei: Skript laeuft nicht", "beschaedigt" in o, o)
o = raw(J(f"touch {T}3", [{"name": "x", "size": 9, "sha256": W.sha(b"abc")}]), data=b"abc", cut=True)[2]; check("Abgebrochene Uebertragung: Skript laeuft nicht", "END 97" in o, o)
o = raw(J("true", [{"name": "x", "size": 1 << 40, "sha256": ""}]))[2]; check("Zu grosse Datei wird abgelehnt", "zu gross" in o, o)
check("Nichts davon wurde ausgefuehrt", T not in sh(f"ls {T}*"))
with socket.create_connection((H, W.PORT), 5) as s:
    s.settimeout(30); s.sendall(b"\0\0"); t = time.time(); s.makefile("rb").read(); check("Stummer Besucher fliegt nach 15 s raus", time.time() - t < 20, time.time() - t)
with socket.create_connection((H, W.PORT), 5) as s:
    r = s.makefile("rb"); n = bytes.fromhex(r.readline().split()[2].decode()); h = J(f"echo a; sleep 3; echo b; touch {T}4", log=True); g = W.sign(W.PROTO + n + h)
    s.sendall(struct.pack(">I", len(h)) + h + struct.pack(">I", len(g)) + g); r.readline()
time.sleep(5); check("WLAN reisst beim Einspielen ab: laeuft zu Ende, Protokoll vorhanden", T + "4" in sh(f"ls {T}4") and W.job(H, "cat last.log", show=None)[1] == ["a", "b", "END 0"])
F = "/data/user_de/0/de.dmc.tvos.launcher/files"; sh(f"mkdir -p {F}; touch {F}/wlan_update_off"); check("Ausgeschaltet: keine Antwort", not W.banner(H)); sh(f"rm {F}/wlan_update_off"); check("Wieder eingeschaltet", W.banner(H))
check("Kaputte App: Fehler wird gemeldet", W.job(H, W.apk_script("de.dmc.stream", 0, 5, False), [("x", b"kaputt"[:5])], show=None)[0] == 1)

pref = lambda: sh("cat /data/data/de.dmc.tvos.launcher/shared_prefs/*.xml | sha256sum")
adb("install", "-r", "-d", os.path.join(R, "Build", "Restore-1.1", "DMC-TV-Launcher.apk")); time.sleep(3); before = pref(); assert len(sh("cat /data/data/de.dmc.tvos.launcher/shared_prefs/*.xml")) > 100; st = W.state(H); check("Alte App wird als abweichend erkannt", [p for p, _ in W.plan(st, ["launcher"])[1]] == [W.LAUNCHER], st["apk"])
def cli(*a): return subprocess.run([sys.executable, os.path.join(R, "Scripts", "wlan_update.py"), *a, "--host", H], capture_output=True, text=True, encoding="utf-8")
p = cli("update", "--only", "launcher"); check("Update der App ueber WLAN", p.returncode == 0 and "Fertig" in p.stdout, p.stdout + p.stderr)
check("Einstellungen der App blieben erhalten", pref() == before); check("DMC-Systemdienst weiter eingeschaltet", "PowerService" in sh("settings get secure enabled_accessibility_services"))
p = cli("update", "--only", "launcher"); check("Zweites Update: alles aktuell", "Alles aktuell" in p.stdout, p.stdout)
if "reboot" in sys.argv:
    W.job(H, "mount -o remount,rw /product; echo x >> /product/usr/idc/DMC_GameMapper_Touch.idc", show=None); up = float(sh("cat /proc/uptime").split()[0])
    p = cli("update"); check("Systemdateien ueber WLAN mit Neustart", p.returncode == 0 and "Fertig" in p.stdout and float((sh("cat /proc/uptime") or "0").split()[0]) < up, p.stdout + p.stderr)
print(f"{sum(res)} von {len(res)} bestanden"); sys.exit(not all(res))
