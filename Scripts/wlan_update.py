"""DMC WLAN-Update: spielt Updates vom PC ueber das Heimnetz auf die Switch, ohne Kabel und ohne USB-Debugging.

  python Scripts/wlan_update.py status              zeigt Versionen, Akku und was sich aendern wuerde
  python Scripts/wlan_update.py update              ueberspielt alles aus Build, was auf der Switch anders ist
  python Scripts/wlan_update.py log                 Ergebnis des letzten Updates, falls das WLAN mittendrin abriss
  python Scripts/wlan_update.py run "Befehl"        fuehrt einen Befehl auf der Switch aus (Fehlersuche, mit Root-Rechten)
  python Scripts/wlan_update.py setup               einmalige Einrichtung per USB-Kabel

Optionen: --host IP   --only launcher,stream,retro,system   --downgrade (aeltere App-Version erlauben)
Ohne --host gilt die zuletzt benutzte Adresse, dann dmctv.local, dann eine Suche im eigenen Netz.
Jeder Auftrag wird mit System/Configuration/dmc-update.key signiert. Ohne diesen Schluessel nimmt die Switch nichts an."""
import argparse, concurrent.futures, hashlib, json, os, re, socket, struct, subprocess, sys, time
R = os.path.dirname(os.path.dirname(os.path.abspath(__file__))); PORT = 8099; PROTO = b"DMC-UPDATE 1"
CONF = os.path.join(R, "System", "Configuration"); KEY = os.path.join(CONF, "dmc-update.key"); ADDR = os.path.join(CONF, "switch_address.txt")
TOOLS = os.environ.get("DMC_TOOLS", os.path.join(os.path.dirname(os.path.dirname(os.path.abspath(__file__))), "Tools")); ADB = os.path.join(TOOLS, "android-sdk", "platform-tools", "adb.exe" if os.name == "nt" else "adb")
LAUNCHER = "de.dmc.tvos.launcher"; RETRO = "de.dmc.retro"
APKS = {"launcher": (LAUNCHER, "Build/APK/DMC-TV-Launcher.apk"), "stream": ("de.dmc.stream", "Build/APK/DMC-Stream.apk"), "retro": ("de.dmc.retro", "Build/APK/RetroDMC.apk")}

class Error(Exception): pass
class NoHello(Error): pass
sha = lambda d: hashlib.sha256(d).hexdigest()
def rd(p):
    with open(os.path.join(R, *p.split("/")), "rb") as f: return f.read()

def product(abi="arm64-v8a"):
    """DMC-Dateien in der Android-Partition product: Ziel -> (Inhalt, Rechte). Muss zu build_addon.py passen."""
    A = "Source/SystemIntegration/addon/product/"; txt = lambda p: rd(A + p).replace(b"\r\n", b"\n")
    return {
        "etc/permissions/privapp-permissions-dmc.xml": (txt("etc/permissions/privapp-permissions-dmc.xml"), 644),
        "bin/dmc_touchd": (rd(f"Build/TouchService/{abi}/dmc_touchd"), 755),
        "etc/init/dmc_gamemapper.rc": (txt("etc/init/dmc_gamemapper.rc"), 644),
        "usr/idc/DMC_GameMapper_Touch.idc": (txt("usr/idc/DMC_GameMapper_Touch.idc"), 644),
        "bin/dmc_updated": (rd(f"Build/UpdateService/{abi}/dmc_updated"), 755),
        "etc/dmc/dmc_update.jar": (rd("Build/UpdateService/dmc_update.jar"), 644),
        "etc/dmc/update_key.pub": (rd("Build/UpdateService/update_key.pub"), 644),
        "etc/init/dmc_update.rc": (txt("etc/init/dmc_update.rc"), 644),
        # RetroDMC: Port 445 fuer die Netzwerkfreigabe
        "etc/init/dmc_retro.rc": (txt("etc/init/dmc_retro.rc"), 644),
        "etc/dmc/retro_smb.sh": (txt("etc/dmc/retro_smb.sh"), 644),
    }

# ---- Skripte fuer die Switch -------------------------------------------------------------------------------

def product_script(files, first=0):
    """Ersetzt Dateien in /product. Erst liegt alles geprueft daneben, dann wird umbenannt. files: [(Ziel, Inhalt, Rechte)]"""
    need = sum(len(d) for _, d, _ in files) // 1024 + 128
    s = ['fail() { echo "FEHLER: $1"; rm -f $NEU; sync; mount -o remount,ro /product 2>/dev/null; exit 1; }', 'NEU=""',
         '[ "$(id -u)" = 0 ] || fail "Kein Root-Zugriff"', '[ -d /product/priv-app/DMCLauncher ] || fail "DMC TV OS ist nicht als System installiert"',
         '''D="$(mount | grep ' on /product type ext4' | cut -d' ' -f1 | tail -n 1)"; [ -n "$D" ] && blockdev --setrw "$D"''',
         'mount -o remount,rw /product || fail "Die Partition product ist nicht beschreibbar"',
         f'''[ "$(df -k /product | tail -n 1 | tr -s ' ' | cut -d' ' -f4)" -gt {need} ] || fail "Zu wenig Platz auf der Partition product"''']
    dirs = []
    for t, _, _ in files:
        p = "/product"
        for part in t.split("/")[:-1]:
            p += "/" + part
            if p not in dirs: dirs.append(p)
    # Vorhandene Systemordner behalten ihre Rechte, nur fehlende werden angelegt.
    for d in dirs: s.append(f'[ -d {d} ] || {{ mkdir {d} && chmod 755 {d} && chcon u:object_r:system_file:s0 {d}; }} || fail "Ordner {d}"')
    for i, (t, d, m) in enumerate(files, first):
        n = f"/product/{t}.neu"
        s.append(f'NEU="$NEU {n}"; cp f{i} {n} && chown 0:0 {n} && chmod {m} {n} && chcon u:object_r:system_file:s0 {n} && echo "{sha(d)}  {n}" | sha256sum -c >/dev/null 2>&1 || fail "Kopieren von {t}"')
    s.append("sync")
    for t, _, _ in files: s.append(f'mv /product/{t}.neu /product/{t} || fail "Ersetzen von {t}"; echo "System: {t}"')
    return "\n".join(s + ["sync", "mount -o remount,ro /product 2>/dev/null", "true"])

def apk_script(pkg, i, size, downgrade):
    s = [f'V="$(cat f{i} | pm install -r {"-d " if downgrade else ""}-S {size} 2>&1)" || {{ echo "FEHLER: {pkg}: $V"; exit 1; }}', f'echo "App: {pkg}"']
    if pkg == LAUNCHER:
        s += [f"pm grant {pkg} android.permission.WRITE_SECURE_SETTINGS",
              f'case "$(settings get secure enabled_accessibility_services)" in *{pkg}/*PowerService*) ;; *) am start -a de.dmc.action.ENABLE_REMOTE -n {pkg}/de.dmc.tvos.MainActivity >/dev/null ;; esac']
    # Speicherzugriff fuer den RetroDMC-Ordner und Nutzungsstatistik fuer Spielzeiten, sonst muesste man beides von Hand erlauben.
    if pkg == RETRO: s += [f"appops set {pkg} MANAGE_EXTERNAL_STORAGE allow", f"appops set {pkg} GET_USAGE_STATS allow", f"pm grant {pkg} android.permission.POST_NOTIFICATIONS 2>/dev/null || true"]
    return "\n".join(s)

def status_script():
    s = ['echo "boot $(getprop sys.boot_completed)"', 'echo "abi $(getprop ro.product.cpu.abi)"', 'echo "model $(getprop ro.product.model)"',
         'dumpsys battery | grep -E "^ *(level|AC powered|USB powered|Wireless powered):" | sed "s/^ */battery /"',
         '''echo "front $(dumpsys window | grep -m 1 mCurrentFocus)"''']
    for p, _ in APKS.values():
        s.append(f'''P="$(pm path {p} | head -n 1 | cut -d: -f2)"; [ -n "$P" ] && echo "apk {p} $(dumpsys package {p} | grep -m 1 versionName= | cut -d= -f2) $(sha256sum "$P" | cut -d' ' -f1)"''')
    for t in product(): s.append(f'''[ -f /product/{t} ] && echo "file {t} $(sha256sum /product/{t} | cut -d' ' -f1)"''')
    return "\n".join(s + ["true"])

# ---- Verbindung ----------------------------------------------------------------------------------------------

def sign(data):
    from cryptography.hazmat.primitives import hashes, serialization
    from cryptography.hazmat.primitives.asymmetric import ec
    if not os.path.exists(KEY): raise Error(f"Update-Schluessel fehlt: {KEY}")
    return serialization.load_pem_private_key(rd("System/Configuration/dmc-update.key"), None).sign(data, ec.ECDSA(hashes.SHA256()))

def alive(host, timeout=2.0):
    """Nur Verbindungsaufbau, ohne Anmeldung."""
    try:
        with socket.create_connection((host, PORT), timeout): return True
    except OSError: return False

def banner(host, timeout=12):
    try:
        with socket.create_connection((host, PORT), 3) as s:
            s.settimeout(timeout); return s.makefile("rb").readline().startswith(PROTO)
    except OSError: return False

def own_net():
    with socket.socket(socket.AF_INET, socket.SOCK_DGRAM) as s:
        try: s.connect(("192.168.0.1", 9)); return s.getsockname()[0].rsplit(".", 1)[0]
        except OSError: return None

def scan():
    """Sucht den Dienst im eigenen Netz, etwa wenn der Router eine neue Adresse vergeben hat."""
    net = own_net()
    if not net: return None
    ips = [f"{net}.{i}" for i in range(1, 255)]
    with concurrent.futures.ThreadPoolExecutor(64) as x: hits = [ip for ip, ok in zip(ips, x.map(lambda i: alive(i, 1.0), ips)) if ok]
    return next((ip for ip in hits if banner(ip)), None)

def find(host=None):
    if host:
        if not alive(host, 4): raise Error(f"{host} antwortet nicht auf Port {PORT}. Ist die Switch an, im WLAN und der WLAN-Update-Dienst eingeschaltet?")
        return host
    saved = open(ADDR).read().strip() if os.path.exists(ADDR) else None
    for h in filter(None, (saved, "dmctv.local")):
        try: ip = socket.gethostbyname(h)
        except OSError: continue
        if alive(ip): return ip
    ip = scan()
    if ip: return ip
    raise Error("Switch nicht gefunden. Sie muss an und im selben WLAN sein. Die Adresse steht auf der Switch unter Einstellungen, Smartphone-Fernbedienung. Dann: --host ADRESSE")

def job(host, *a, **k):
    """Wie _job, versucht es aber bis zu dreimal, solange die Switch sich noch nicht gemeldet hat und nichts gesendet wurde."""
    for i in range(3):
        try: return _job(host, *a, **k)
        except NoHello as e:
            if i == 2: raise Error(str(e))
            time.sleep(3)

def _job(host, script, files=(), reboot=False, log=False, show=print):
    """Fuehrt einen signierten Auftrag aus. files: [(Name, Inhalt)]. Gibt (Exitcode, Zeilen) zurueck."""
    head = json.dumps({"files": [{"name": n, "size": len(d), "sha256": sha(d)} for n, d in files], "script": script, "reboot": reboot, "log": log}).encode()
    lines, sent = [], False
    try:
        with socket.create_connection((host, PORT), 8) as s:
            s.settimeout(20); r = s.makefile("rb"); hello = r.readline().split()
            if b" ".join(hello[:2]) != PROTO or len(hello) != 3: raise NoHello("Die Gegenstelle ist kein DMC-Update-Dienst, oder der Dienst ist gerade beschaeftigt.")
            sig = sign(PROTO + bytes.fromhex(hello[2].decode()) + head)
            s.sendall(struct.pack(">I", len(head)) + head + struct.pack(">I", len(sig)) + sig)
            a = r.readline().decode("utf-8", "replace").strip()
            if a == "DENIED": raise Error("Die Switch lehnt den Update-Schluessel dieses PCs ab. Einrichtung per Kabel wiederholen: SETUP_WLAN_UPDATE.bat")
            if a != "OK": raise Error("Die Switch meldet: " + (a.removeprefix("END 97 ") or "Verbindung getrennt"))
            # In Stuecken, damit die Zeitgrenze je Stueck gilt und nicht fuer die ganze Datei (RetroDMC hat ueber 200 MB).
            total, done, mark = sum(len(d) for _, d in files), 0, 10
            for n, d in files:
                m = memoryview(d)
                for i in range(0, len(m), 1 << 18):
                    s.sendall(m[i:i + (1 << 18)]); done += min(1 << 18, len(m) - i)
                    if show and total > 20e6 and done * 100 >= mark * total: show(f"  {mark} % uebertragen"); mark += 10
            sent = True; s.settimeout(600)
            for l in r:
                l = l.decode("utf-8", "replace").rstrip("\n")
                if l.startswith("| "): lines.append(l[2:]); show and show("  " + l[2:])
                elif l.startswith("END "):
                    c = l.split(" ", 2)
                    if len(c) > 2: raise Error("Die Switch meldet: " + c[2])
                    return int(c[1]), lines
        raise Error("Die Verbindung brach ab." + (" Das Update kann trotzdem durchgelaufen sein: wlan_update.py log" if sent and log else ""))
    except OSError as e:
        raise Error(f"Verbindung zu {host} gestoert: {e}." + (" Das Update kann trotzdem durchgelaufen sein: wlan_update.py log" if sent and log else ""))

def remember(host):
    if host.startswith("127."): return  # Emulator
    with open(ADDR, "w") as f: f.write(host + "\n")

# ---- Befehle -------------------------------------------------------------------------------------------------------

def state(host):
    c, l = job(host, status_script(), show=None)
    if c: raise Error("Status nicht lesbar: " + " ".join(l))
    o = {"apk": {}, "file": {}, "battery": {}}
    for x in l:
        k, _, v = x.partition(" ")
        if k == "apk": p = v.split(); o["apk"][p[0]] = (p[1], p[-1])
        elif k == "file": t, h = v.split(); o["file"][t] = h
        elif k == "battery": a, _, b = v.partition(":"); o["battery"][a.strip()] = b.strip()
        else: o[k] = v
    return o

def plan(st, only):
    abi = "x86_64" if st.get("abi") == "x86_64" else "arm64-v8a"
    sysf = [(t, d, m) for t, (d, m) in product(abi).items() if st["file"].get(t) != sha(d)] if "system" in only else []
    apks = [(p, rd(f)) for n, (p, f) in APKS.items() if n in only and os.path.exists(os.path.join(R, *f.split("/")))]
    return sysf, [(p, d) for p, d in apks if st["apk"].get(p, ("", ""))[1] != sha(d)]

def show_state(host, st):
    b = st["battery"]; power = any(v == "true" for k, v in b.items() if "powered" in k); front = re.search(r"(\S+)/", st.get("front", ""))
    print(f"Switch: {host}, {st.get('model', '?')}, Akku {b.get('level', '?')} %{', am Strom' if power else ''}, im Vordergrund: {front[1] if front else '-'}")
    for p, (v, _) in st["apk"].items(): print(f"  {p}: {v}")
    return power

def update(a):
    host = find(a.host); st = state(host); remember(host); power = show_state(host, st); sysf, apks = plan(st, a.only)
    if not sysf and not apks: print("Alles aktuell."); return
    print("Zu aktualisieren:", ", ".join([p for p, _ in apks] + [t for t, _, _ in sysf]))
    if a.cmd == "status": return
    if not power and int(st["battery"].get("level", 100)) < 20: raise Error("Akku unter 20 %. Bitte erst ans Ladegeraet oder ins Dock.")
    files = [(t, d) for t, d, _ in sysf] + apks
    # Systemdateien zuerst: neue Rechte muessen vor der App da sein, die sie braucht.
    script = ([product_script(sysf)] if sysf else []) + [apk_script(p, len(sysf) + i, len(d), a.downgrade) for i, (p, d) in enumerate(apks)] + ["sync"]
    print(f"Uebertrage {sum(len(d) for _, d in files) / 1e6:.1f} MB ..."); t = time.time()
    c, _ = job(host, "\n".join(script), files, reboot=bool(sysf), log=True)
    if c: raise Error("Update fehlgeschlagen, siehe Meldung oben.")
    print(f"Aufgespielt in {time.time() - t:.0f} s.")
    if sysf: host = wait_boot(host)
    st = state(host); left = plan(st, a.only)
    if left[0] or left[1]: raise Error("Nach dem Update weichen noch Dateien ab: " + ", ".join([x[0] for x in left[0] + left[1]]))
    show_state(host, st); print("Fertig. Alle Pruefsummen auf der Switch stimmen.")

def wait_boot(host):
    print("Die Switch startet neu. Erscheint Hekate, dort wie gewohnt DMC TV OS waehlen. Warte ...", flush=True)
    end = time.time() + 600; t = time.time()
    while alive(host, 1) and time.time() - t < 60: time.sleep(2)
    # dmctv.local gibt es erst nach dem Entsperren, und der Router kann eine neue Adresse vergeben. Deshalb auch suchen.
    n = 0
    while time.time() < end:
        time.sleep(4); n += 1
        for h in (host, "dmctv.local") if n % 2 else (host, scan()):
            try:
                if not h: continue
                ip = socket.gethostbyname(h)
                if alive(ip) and state(ip).get("boot") == "1": remember(ip); return ip
            except (Error, OSError): pass
    raise Error("Die Switch meldet sich nach dem Neustart nicht. Ist sie an und DMC TV OS gestartet? Danach: wlan_update.py status")

def setup(a):
    dev = ["-s", a.serial] if a.serial else ["-d"]
    def adb(*c, ok=True):
        r = subprocess.run([ADB, *dev, *c], capture_output=True, text=True, encoding="utf-8", errors="replace")
        if ok and r.returncode: raise Error("adb " + " ".join(c)[:80] + ": " + (r.stderr or r.stdout).strip())
        return r.stdout.strip()
    print("Warte auf die Switch am USB-Kabel. Fragt sie nach USB-Debugging: Haken bei „Immer zulassen“ setzen und zulassen.", flush=True)
    adb("wait-for-device")
    if "package:" not in adb("shell", f"pm path {LAUNCHER}", ok=False): raise Error("Auf dem Geraet ist kein DMC TV OS installiert.")
    adb("root", ok=False); time.sleep(4); print("Warte auf Root-Zugriff. Fragt die Switch noch einmal, bitte wieder zulassen.", flush=True); adb("wait-for-device")
    if "uid=0(" not in adb("shell", "id"): raise Error("Kein Root-Zugriff. In den Entwickleroptionen „Rooted debugging“ einschalten und neu starten.")
    files = [(t, d, m) for t, (d, m) in product("x86_64" if adb("shell", "getprop ro.product.cpu.abi") == "x86_64" else "arm64-v8a").items() if "dmc_updated" in t or "/dmc" in t and "update" in t]
    T = "/data/local/tmp/dmc_setup"; tmp = os.path.join(R, "Build", "UpdateService", "push"); os.makedirs(tmp, exist_ok=True)
    for i, (_, d, _) in enumerate(files): open(os.path.join(tmp, f"f{i}"), "wb").write(d)
    open(os.path.join(tmp, "setup.sh"), "wb").write((f"cd {T} || exit 1\n" + product_script(files) + "\necho DMC_OK\n").encode())
    adb("shell", f"rm -rf {T}; mkdir -p {T}"); adb("push", os.path.join(tmp, "."), T)
    o = adb("shell", f"sh {T}/setup.sh; rm -rf {T}", ok=False); print(o)
    if "DMC_OK" not in o: raise Error("Einrichtung fehlgeschlagen.")
    ips = re.findall(r"inet (\d+\.\d+\.\d+\.\d+)/\d+ .*scope global", adb("shell", "ip -4 addr")); host = a.host or (ips[0] if ips else None)
    adb("reboot", ok=False)
    if not host: raise Error("Eingerichtet, aber die Switch hat kein WLAN. Nach dem Neustart: wlan_update.py status")
    host = wait_boot(host); show_state(host, state(host))
    print("Fertig: Updates laufen ab jetzt ueber WLAN. Kabel abziehen, Rooted debugging und USB-Debugging ausschalten.")

def main():
    sys.stdout.reconfigure(encoding="utf-8", errors="replace")
    p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    p.add_argument("cmd", choices=["status", "update", "log", "run", "setup"]); p.add_argument("command", nargs="?", default=""); p.add_argument("--host"); p.add_argument("--serial"); p.add_argument("--downgrade", action="store_true")
    p.add_argument("--only", default="launcher,stream,retro,system", type=lambda s: s.split(","))
    a = p.parse_args()
    try:
        if a.cmd in ("status", "update"): update(a)
        elif a.cmd == "setup": setup(a)
        else:
            host = find(a.host); c, _ = job(host, "cat last.log" if a.cmd == "log" else a.command); remember(host); sys.exit(c)
    except Error as e: print("FEHLER:", e); sys.exit(1)
if __name__ == "__main__": main()
